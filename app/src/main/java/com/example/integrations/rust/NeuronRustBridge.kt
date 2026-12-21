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
}
