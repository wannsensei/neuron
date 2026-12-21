package com.example.core.common

import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

fun nowMillis(): Long = System.currentTimeMillis()

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data object Empty : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(
        val message: String,
        val category: String = "GENERAL",
        val recoverable: Boolean = true,
    ) : UiState<Nothing>
}

object TokenEstimator {
    /**
     * Conservative heuristic estimate (~4 chars/token for English/code, slightly denser for other scripts).
     * Always labeled as estimated in UI and observability records.
     * Uses Rust `neuron_core` when bundled, falling back seamlessly to Kotlin.
     */
    fun estimateTokens(text: String): Int =
        com.example.integrations.rust.NeuronRustBridge.estimateTokens(text, ::estimateTokensKotlin)

    internal fun estimateTokensKotlin(text: String): Int {
        if (text.isBlank()) return 0
        val words = text.trim().split(Regex("\\s+")).size
        val byChars = (text.length + 3) / 4
        return maxOf(byChars, (words * 1.3).toInt()).coerceAtLeast(1)
    }
}

object DurationFormatter {
    /** Formats milliseconds into concise human-readable text: `0.5s`, `51.3s`, `1m 14s`. */
    fun formatLatency(ms: Long?): String {
        val safeMs = (ms ?: 0L).coerceAtLeast(0L)
        if (safeMs < 60_000L) {
            val tenths = (safeMs + 50L) / 100L
            return String.format(java.util.Locale.US, "%.1fs", tenths / 10.0)
        }
        val totalSeconds = safeMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return if (seconds == 0L) "${minutes}m" else "${minutes}m ${seconds}s"
    }
}

object PricingCatalog {
    data class PricePerMillion(
        val inputUsd: Double,
        val outputUsd: Double,
        val asOfDate: String,
    )

    private val table = mapOf(
        "gpt-4o" to PricePerMillion(2.50, 10.00, "2026-01"),
        "gpt-4o-mini" to PricePerMillion(0.15, 0.60, "2026-01"),
        "claude-3-5-sonnet" to PricePerMillion(3.00, 15.00, "2026-01"),
        "claude-3-5-haiku" to PricePerMillion(0.80, 4.00, "2026-01"),
        "gemini-2.0-flash" to PricePerMillion(0.10, 0.40, "2026-01"),
        "gemini-2.5-flash" to PricePerMillion(0.15, 0.60, "2026-01"),
        "gemini-2.5-pro" to PricePerMillion(1.25, 10.00, "2026-01"),
    )

    fun estimateCostUsd(modelKey: String, inputTokens: Int, outputTokens: Int): Pair<Double, String>? {
        val normalized = modelKey.lowercase()
        val entry = table.entries.firstOrNull { normalized.contains(it.key) }?.value ?: return null
        val cost = (inputTokens / 1_000_000.0) * entry.inputUsd + (outputTokens / 1_000_000.0) * entry.outputUsd
        return cost to entry.asOfDate
    }
}
