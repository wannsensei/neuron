package com.example.integrations.rust

import org.json.JSONArray

/**
 * Hybrid Kotlin + Rust JNI bridge for compute-intensive core operations (`libneuron_core.so`).
 * Built for Android ABIs via `cargo-ndk` in CI; seamlessly falls back to verified Kotlin
 * implementations in environments where native shared libraries are not bundled.
 */
object NeuronRustBridge {

    val isNativeLoaded: Boolean = try {
        System.loadLibrary("neuron_core")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    val nativeVersionString: String? by lazy {
        if (!isNativeLoaded) null
        else runCatching { nativeVersion().takeIf { it.isNotBlank() } }.getOrNull()
    }

    fun runtimeStatusLabel(isIndonesian: Boolean): String {
        val ver = nativeVersionString
        return if (isNativeLoaded && ver != null) {
            if (isIndonesian) "Rust Core Aktif ($ver)" else "Rust Core Active ($ver)"
        } else {
            if (isIndonesian) "Mesin Kotlin Fallback (Siap Rust CI)" else "Kotlin Fallback Engine (Rust CI Ready)"
        }
    }

    fun cosineSimilarity(
        a: FloatArray,
        b: FloatArray,
        kotlinFallback: (FloatArray, FloatArray) -> Float,
    ): Float {
        if (isNativeLoaded && a.size == b.size && a.isNotEmpty()) {
            val res = runCatching { nativeCosineSimilarity(a, b) }.getOrNull()
            if (res != null && res.isFinite()) return res
        }
        return kotlinFallback(a, b)
    }

    fun chunkText(
        text: String,
        chunkSizeChars: Int,
        overlapChars: Int,
        kotlinFallback: (String, Int, Int) -> List<String>,
    ): List<String> {
        if (isNativeLoaded && text.isNotEmpty()) {
            val nativeList = runCatching {
                val json = nativeChunkTextJson(text, chunkSizeChars, overlapChars)
                val arr = JSONArray(json)
                List(arr.length()) { idx -> arr.getString(idx) }
            }.getOrNull()
            if (nativeList != null) return nativeList
        }
        return kotlinFallback(text, chunkSizeChars, overlapChars)
    }

    fun redactSecrets(
        input: String,
        knownSecrets: Collection<String>,
        kotlinFallback: (String, Collection<String>) -> String,
    ): String {
        if (isNativeLoaded && input.isNotEmpty()) {
            val packed = knownSecrets.filter { it.length >= 6 }.joinToString("\u0000")
            val nativeOut = runCatching { nativeRedactSecrets(input, packed) }.getOrNull()
            if (nativeOut != null) return nativeOut
        }
        return kotlinFallback(input, knownSecrets)
    }

    fun evaluateArithmetic(
        expression: String,
        kotlinFallback: (String) -> Double,
    ): Double {
        if (isNativeLoaded) {
            val raw = runCatching { nativeEvaluateArithmetic(expression) }.getOrNull()
            if (raw != null) {
                if (raw.startsWith("OK:")) {
                    val value = raw.removePrefix("OK:").toDoubleOrNull()
                    if (value != null && value.isFinite()) return value
                } else if (raw.startsWith("ERR:")) {
                    throw IllegalArgumentException(raw.removePrefix("ERR:"))
                }
            }
        }
        return kotlinFallback(expression)
    }

    fun cleanDocxXml(
        xml: String,
        kotlinFallback: (String) -> String,
    ): String {
        if (isNativeLoaded && xml.isNotEmpty()) {
            val nativeOut = runCatching { nativeCleanDocxXml(xml) }.getOrNull()
            if (nativeOut != null) return nativeOut
        }
        return kotlinFallback(xml)
    }

    data class NativeSplitChunk(
        val inThink: Boolean,
        val carry: String,
        val reasoning: String,
        val text: String,
    )

    fun estimateTokens(
        text: String,
        kotlinFallback: (String) -> Int,
    ): Int {
        if (isNativeLoaded && text.isNotEmpty()) {
            val res = runCatching { nativeEstimateTokens(text) }.getOrNull()
            if (res != null && res >= 0) return res
        }
        return kotlinFallback(text)
    }

    fun splitThinkChunk(
        inThink: Boolean,
        carry: String,
        chunk: String,
    ): NativeSplitChunk? {
        if (!isNativeLoaded || chunk.isEmpty()) return null
        return runCatching {
            val raw = nativeSplitThinkChunk(inThink, carry, chunk)
            if (raw.isBlank()) return@runCatching null
            val obj = org.json.JSONObject(raw)
            NativeSplitChunk(
                inThink = obj.optBoolean("inThink", inThink),
                carry = obj.optString("carry", ""),
                reasoning = obj.optString("reasoning", ""),
                text = obj.optString("text", ""),
            )
        }.getOrNull()
    }

    @JvmStatic
    private external fun nativeVersion(): String

    @JvmStatic
    private external fun nativeCosineSimilarity(a: FloatArray, b: FloatArray): Float

    @JvmStatic
    private external fun nativeChunkTextJson(text: String, chunkSize: Int, overlap: Int): String

    @JvmStatic
    private external fun nativeRedactSecrets(input: String, packedKnownSecrets: String): String

    @JvmStatic
    private external fun nativeEvaluateArithmetic(expression: String): String

    @JvmStatic
    private external fun nativeCleanDocxXml(xml: String): String

    @JvmStatic
    private external fun nativeEstimateTokens(text: String): Int

    @JvmStatic
    private external fun nativeSplitThinkChunk(inThink: Boolean, carry: String, chunk: String): String
}
