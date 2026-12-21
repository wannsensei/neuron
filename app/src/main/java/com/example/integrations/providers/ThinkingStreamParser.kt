package com.example.integrations.providers

import org.json.JSONArray
import org.json.JSONObject

/**
 * Splits inline `<think>...</think>` or `<reasoning>...</reasoning>` tags across
 * streaming chunk boundaries so gateways that embed thinking inside `content`
 * still render cleanly in NEURON's collapsible real-time Thinking card.
 */
class ThinkTagStreamSplitter {
    private var inThinkBlock = false
    private var carry = StringBuilder()

    data class SplitResult(
        val reasoning: String = "",
        val text: String = "",
    )

    fun feed(chunk: String): SplitResult {
        if (chunk.isEmpty()) return SplitResult()
        val nativeSplit = com.example.integrations.rust.NeuronRustBridge.splitThinkChunk(
            inThink = inThinkBlock,
            carry = carry.toString(),
            chunk = chunk,
        )
        if (nativeSplit != null) {
            inThinkBlock = nativeSplit.inThink
            carry.clear()
            carry.append(nativeSplit.carry)
            return SplitResult(reasoning = nativeSplit.reasoning, text = nativeSplit.text)
        }
        return feedKotlin(chunk)
    }

    internal fun feedKotlin(chunk: String): SplitResult {
        if (chunk.isEmpty()) return SplitResult()
        val combined = carry.toString() + chunk
        carry.clear()

        val outText = StringBuilder()
        val outReasoning = StringBuilder()
        var idx = 0

        while (idx < combined.length) {
            if (!inThinkBlock) {
                val openIdx = findEarliestTag(combined, idx, OPEN_TAGS)
                if (openIdx != null) {
                    outText.append(combined, idx, openIdx.first)
                    inThinkBlock = true
                    idx = openIdx.first + openIdx.second.length
                } else {
                    val hold = partialSuffixLength(combined, idx, OPEN_TAGS)
                    val end = combined.length - hold
                    if (end > idx) outText.append(combined, idx, end)
                    if (hold > 0) carry.append(combined, end, combined.length)
                    break
                }
            } else {
                val closeIdx = findEarliestTag(combined, idx, CLOSE_TAGS)
                if (closeIdx != null) {
                    outReasoning.append(combined, idx, closeIdx.first)
                    inThinkBlock = false
                    idx = closeIdx.first + closeIdx.second.length
                } else {
                    val hold = partialSuffixLength(combined, idx, CLOSE_TAGS)
                    val end = combined.length - hold
                    if (end > idx) outReasoning.append(combined, idx, end)
                    if (hold > 0) carry.append(combined, end, combined.length)
                    break
                }
            }
        }

        return SplitResult(
            reasoning = outReasoning.toString(),
            text = outText.toString(),
        )
    }

    fun flush(): SplitResult {
        if (carry.isEmpty()) return SplitResult()
        val rem = carry.toString()
        carry.clear()
        return if (inThinkBlock) SplitResult(reasoning = rem) else SplitResult(text = rem)
    }

    private fun findEarliestTag(source: String, start: Int, tags: List<String>): Pair<Int, String>? {
        var bestPos = -1
        var bestTag = ""
        for (tag in tags) {
            val pos = source.indexOf(tag, startIndex = start, ignoreCase = true)
            if (pos >= 0 && (bestPos == -1 || pos < bestPos)) {
                bestPos = pos
                bestTag = tag
            }
        }
        return if (bestPos >= 0) bestPos to bestTag else null
    }

    private fun partialSuffixLength(source: String, start: Int, tags: List<String>): Int {
        val tailLen = minOf(source.length - start, MAX_TAG_LEN - 1)
        for (len in tailLen downTo 1) {
            val suffix = source.substring(source.length - len)
            if (tags.any { it.startsWith(suffix, ignoreCase = true) }) {
                return len
            }
        }
        return 0
    }

    companion object {
        private val OPEN_TAGS = listOf("<think>", "<thinking>", "<reasoning>")
        private val CLOSE_TAGS = listOf("</think>", "</thinking>", "</reasoning>")
        private const val MAX_TAG_LEN = 12
    }
}

internal object JsonTextExtractor {
    /** Safely reads a JSON string without turning `JSONObject.NULL` into literal `"null"`. */
    fun optNonNullString(obj: JSONObject?, key: String): String {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return ""
        val raw = obj.opt(key)
        return when (raw) {
            null -> ""
            is String -> raw
            else -> ""
        }
    }

    /**
     * Extracts text content from OpenAI-compatible `message.content` or `delta.content`,
     * supporting both plain string values and array-of-parts payloads.
     */
    fun extractOpenAiContent(obj: JSONObject?): String {
        if (obj == null || !obj.has("content") || obj.isNull("content")) return ""
        val raw = obj.opt("content")
        return when (raw) {
            null -> ""
            is String -> raw
            is JSONArray -> buildString {
                for (i in 0 until raw.length()) {
                    val part = raw.optJSONObject(i) ?: continue
                    val type = optNonNullString(part, "type")
                    if (type.isEmpty() || type == "text" || type == "output_text") {
                        append(optNonNullString(part, "text"))
                    }
                }
            }
            else -> ""
        }
    }

    /** Extracts reasoning/thinking traces from OpenAI-compatible gateways (DeepSeek, OpenRouter, Qwen, vLLM, etc.). */
    fun extractOpenAiReasoning(obj: JSONObject?): String {
        if (obj == null) return ""
        for (key in listOf("reasoning_content", "reasoning", "thought", "thinking")) {
            val valStr = optNonNullString(obj, key)
            if (valStr.isNotEmpty()) return valStr
        }
        val details = obj.optJSONArray("reasoning_details")
        if (details != null && details.length() > 0) {
            return buildString {
                for (i in 0 until details.length()) {
                    val item = details.optJSONObject(i) ?: continue
                    append(optNonNullString(item, "text"))
                }
            }
        }
        return ""
    }
}

object StreamRecoveryHelper {
    const val STREAM_IDLE_TIMEOUT_MS: Long = 60_000L

    data class EmptyReplyOutcome(
        val status: String,
        val message: String,
        val isSoftNotice: Boolean,
    )

    fun isToolCallFinish(finishReason: String): Boolean {
        val norm = finishReason.trim().lowercase()
        return norm == "tool_calls" || norm == "function_call" || norm == "tool_use"
    }

    fun formatIdleTimeoutMessage(
        isIndonesian: Boolean,
        hasPartialContent: Boolean,
        timeoutSeconds: Long = STREAM_IDLE_TIMEOUT_MS / 1000L,
    ): String {
        return if (isIndonesian) {
            if (hasPartialContent) {
                "Respons terhenti selama ${timeoutSeconds} dtk dan dihentikan otomatis. Sebagian jawaban tetap disimpan."
            } else {
                "Model tidak mengirim respons baru selama ${timeoutSeconds} dtk sehingga dihentikan otomatis. Coba Ulangi atau Ulangi tanpa Thinking."
            }
        } else {
            if (hasPartialContent) {
                "Stream stalled for ${timeoutSeconds}s and was stopped automatically. Partial output was kept."
            } else {
                "No new output arrived for ${timeoutSeconds}s, so the stream was stopped automatically. Try Retry or Retry without Thinking."
            }
        }
    }

    fun resolveEmptyContentOutcome(
        finishReason: String,
        outTokens: Int,
        hasReasoning: Boolean,
        capturedToolName: String?,
        isIndonesian: Boolean,
    ): EmptyReplyOutcome {
        if (isToolCallFinish(finishReason)) {
            val toolHint = capturedToolName?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            val msg = if (isIndonesian) {
                "Relay berhenti saat model mencoba memanggil tool internal$toolHint sebelum mengirim jawaban akhir. Buka Thinking atau coba Ulangi tanpa Thinking."
            } else {
                "The relay stopped when the model requested an internal tool$toolHint before sending a final reply. Expand Thinking or try Retry without Thinking."
            }
            return EmptyReplyOutcome(status = "PARTIAL", message = msg, isSoftNotice = true)
        }
        if (hasReasoning) {
            val msg = if (isIndonesian) {
                "Model selesai berpikir ($outTokens tok) tanpa mengirim jawaban akhir. Buka kartu Thinking di atas atau coba Ulangi tanpa Thinking."
            } else {
                "Model finished thinking ($outTokens tok) without a final answer. Expand Thinking above or try Retry without Thinking."
            }
            return EmptyReplyOutcome(status = "PARTIAL", message = msg, isSoftNotice = true)
        }
        val msg = if (isIndonesian) {
            "Provider mengirim respons kosong ($outTokens tok, finish: $finishReason). Coba Ulangi atau ganti model."
        } else {
            "Provider returned an empty response ($outTokens tok, finish: $finishReason). Try Retry or switch model."
        }
        return EmptyReplyOutcome(status = "FAILED", message = msg, isSoftNotice = false)
    }

    fun shouldShowRecoveryActions(status: String, errorMessage: String?): Boolean {
        if (status == "TIMEOUT" || status == "PARTIAL" || status == "FAILED") return true
        return !errorMessage.isNullOrBlank()
    }
}
