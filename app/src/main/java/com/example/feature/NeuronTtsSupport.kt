package com.example.feature

import com.example.core.security.SecretRedactor
import com.example.core.security.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

enum class TtsEngineMode {
    LOCAL,
    CLOUD_OPENAI,
}

data class TtsPrefs(
    val engineMode: TtsEngineMode = TtsEngineMode.LOCAL,
    val speechRate: Float = 1.0f,
    val autoReadReplies: Boolean = false,
    val cloudVoice: String = "alloy",
    val cloudProviderId: String? = null,
)

object NeuronTtsCodec {
    const val SETTINGS_KEY = "neuron_tts_prefs_v1"
    val supportedRates = listOf(0.8f, 1.0f, 1.25f, 1.5f)
    val supportedVoices = listOf("alloy", "ash", "coral", "echo", "nova", "onyx", "sage", "shimmer")

    fun encode(prefs: TtsPrefs): String {
        return JSONObject()
            .put("engineMode", prefs.engineMode.name)
            .put("speechRate", prefs.speechRate.toDouble())
            .put("autoReadReplies", prefs.autoReadReplies)
            .put("cloudVoice", prefs.cloudVoice)
            .put("cloudProviderId", prefs.cloudProviderId ?: "")
            .toString()
    }

    fun decode(raw: String?): TtsPrefs {
        if (raw.isNullOrBlank()) return TtsPrefs()
        return runCatching {
            val o = JSONObject(raw)
            val mode = runCatching { TtsEngineMode.valueOf(o.optString("engineMode")) }
                .getOrDefault(TtsEngineMode.LOCAL)
            val rate = o.optDouble("speechRate", 1.0).toFloat().coerceIn(0.6f, 2.0f)
            val voice = o.optString("cloudVoice").takeIf { it in supportedVoices } ?: "alloy"
            val provId = o.optString("cloudProviderId").takeIf { it.isNotBlank() }
            TtsPrefs(
                engineMode = mode,
                speechRate = rate,
                autoReadReplies = o.optBoolean("autoReadReplies", false),
                cloudVoice = voice,
                cloudProviderId = provId,
            )
        }.getOrDefault(TtsPrefs())
    }

    fun nextSpeed(current: Float): Float {
        val idx = supportedRates.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
        return if (idx < 0) 1.0f else supportedRates[(idx + 1) % supportedRates.size]
    }

    fun cleanMarkdownForSpeech(markdown: String): String {
        return markdown
            .replace(Regex("```[a-zA-Z0-9_-]*\\n([\\s\\S]*?)```"), " Code snippet omitted. ")
            .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            .replace(Regex("`([^`]*)`"), "$1")
            .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("^>\\s?", RegexOption.MULTILINE), "")
            .replace(Regex("^[-*_]{3,}$", RegexOption.MULTILINE), "")
            .replace(Regex("\\*{1,3}|_{1,3}|~~"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun splitIntoSpeakableChunks(cleanText: String, maxChunkChars: Int = 650): List<String> {
        if (cleanText.isBlank()) return emptyList()
        if (cleanText.length <= maxChunkChars) return listOf(cleanText)
        val sentences = cleanText.split(Regex("(?<=[.!?])\\s+"))
        val chunks = mutableListOf<String>()
        val buf = StringBuilder()
        for (sentence in sentences) {
            if (sentence.length > maxChunkChars) {
                if (buf.isNotEmpty()) {
                    chunks.add(buf.toString().trim())
                    buf.clear()
                }
                sentence.chunked(maxChunkChars).forEach { chunks.add(it.trim()) }
            } else if (buf.length + sentence.length + 1 > maxChunkChars) {
                if (buf.isNotEmpty()) chunks.add(buf.toString().trim())
                buf.clear()
                buf.append(sentence)
            } else {
                if (buf.isNotEmpty()) buf.append(' ')
                buf.append(sentence)
            }
        }
        if (buf.isNotEmpty()) chunks.add(buf.toString().trim())
        return chunks.filter { it.isNotBlank() }
    }
}

object CloudTtsClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun synthesizeOpenAiSpeech(
        baseUrl: String,
        apiKey: String?,
        allowLocalHttp: Boolean,
        voice: String,
        input: String,
        speed: Float,
        outputFile: File,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val valid = UrlValidator.validateEndpoint(baseUrl, allowHttpLocalhost = allowLocalHttp).getOrThrow()
            val cleanInput = input.trim().take(3800)
            require(cleanInput.isNotEmpty()) { "Nothing to speak." }
            val endpoint = "${valid.trimEnd('/')}/audio/speech"
            val payload = JSONObject()
                .put("model", "tts-1")
                .put("voice", voice.ifBlank { "alloy" })
                .put("input", cleanInput)
                .put("response_format", "mp3")
                .put("speed", speed.coerceIn(0.5f, 2.0f).toDouble())
                .toString()

            val reqBuilder = Request.Builder()
                .url(endpoint)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Accept", "audio/mpeg")
            if (!apiKey.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string()?.take(240).orEmpty()
                    error("HTTP ${resp.code}: ${SecretRedactor.redact(errBody)}")
                }
                val bytes = resp.body?.bytes() ?: error("Empty audio response")
                if (bytes.isEmpty()) error("Empty audio payload")
                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(bytes)
                outputFile
            }
        }
    }
}
