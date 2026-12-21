package com.example.integrations.providers

import com.example.core.domain.AIProvider
import com.example.core.domain.CapabilityState
import com.example.core.domain.ChatRequest
import com.example.core.domain.ChatStreamEvent
import com.example.core.domain.ConnectionResult
import com.example.core.domain.DiscoveredModel
import com.example.core.domain.EmbeddingResult
import com.example.core.domain.MessageRole
import com.example.core.domain.ModelCapabilities
import com.example.core.domain.ModelDiscoveryResult
import com.example.core.domain.ModelVerificationStatus
import com.example.core.domain.ProviderType
import com.example.core.domain.UsageMetadata
import com.example.core.security.SecretRedactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ProviderPreset(
    val id: String,
    val name: String,
    val type: ProviderType,
    val defaultBaseUrl: String,
    val supportsDiscovery: Boolean,
    val supportsEmbeddings: Boolean,
    val allowLocalHttp: Boolean = false,
    val note: String,
)

object ProviderPresetCatalog {
    val presets = listOf(
        ProviderPreset(
            id = "openai",
            name = "OpenAI",
            type = ProviderType.OPENAI,
            defaultBaseUrl = "https://api.openai.com/v1",
            supportsDiscovery = true,
            supportsEmbeddings = true,
            note = "Official OpenAI API (GPT-4o, o3, embeddings).",
        ),
        ProviderPreset(
            id = "gemini",
            name = "Google Gemini",
            type = ProviderType.GEMINI,
            defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
            supportsDiscovery = true,
            supportsEmbeddings = true,
            note = "Gemini REST API with SSE streaming and embeddings.",
        ),
        ProviderPreset(
            id = "anthropic",
            name = "Anthropic",
            type = ProviderType.ANTHROPIC,
            defaultBaseUrl = "https://api.anthropic.com/v1",
            supportsDiscovery = true,
            supportsEmbeddings = false,
            note = "Claude Messages API (x-api-key auth). Embeddings unsupported natively.",
        ),
        ProviderPreset(
            id = "openrouter",
            name = "OpenRouter",
            type = ProviderType.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://openrouter.ai/api/v1",
            supportsDiscovery = true,
            supportsEmbeddings = false,
            note = "OpenAI-compatible multi-vendor gateway.",
        ),
        ProviderPreset(
            id = "groq",
            name = "Groq",
            type = ProviderType.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.groq.com/openai/v1",
            supportsDiscovery = true,
            supportsEmbeddings = false,
            note = "High-speed OpenAI-compatible inference endpoint.",
        ),
        ProviderPreset(
            id = "mistral",
            name = "Mistral AI",
            type = ProviderType.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.mistral.ai/v1",
            supportsDiscovery = true,
            supportsEmbeddings = true,
            note = "Mistral OpenAI-compatible chat & embeddings.",
        ),
        ProviderPreset(
            id = "100milionseek",
            name = "100milionseek",
            type = ProviderType.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.100milionseek.com/v1",
            supportsDiscovery = true,
            supportsEmbeddings = false,
            note = "1-tap OpenAI-compatible preset (edit base URL if your relay differs).",
        ),
        ProviderPreset(
            id = "deepseek",
            name = "DeepSeek",
            type = ProviderType.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.deepseek.com/v1",
            supportsDiscovery = true,
            supportsEmbeddings = false,
            note = "DeepSeek Chat & Reasoner (OpenAI-compatible HTTPS API).",
        ),
        ProviderPreset(
            id = "qwen",
            name = "Qwen (DashScope)",
            type = ProviderType.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1",
            supportsDiscovery = true,
            supportsEmbeddings = true,
            note = "Alibaba Qwen international OpenAI-compatible endpoint.",
        ),
        ProviderPreset(
            id = "together",
            name = "Together AI",
            type = ProviderType.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.together.xyz/v1",
            supportsDiscovery = true,
            supportsEmbeddings = true,
            note = "Hosted open-weights models via OpenAI-compatible API.",
        ),
        ProviderPreset(
            id = "fireworks",
            name = "Fireworks AI",
            type = ProviderType.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.fireworks.ai/inference/v1",
            supportsDiscovery = true,
            supportsEmbeddings = true,
            note = "Fast OpenAI-compatible serverless inference endpoint.",
        ),
        ProviderPreset(
            id = "ollama_local",
            name = "Ollama (Localhost)",
            type = ProviderType.OPENAI_COMPATIBLE,
            defaultBaseUrl = "http://127.0.0.1:11434/v1",
            supportsDiscovery = true,
            supportsEmbeddings = true,
            allowLocalHttp = true,
            note = "Localhost OpenAI-compatible endpoint (loopback only).",
        ),
        ProviderPreset(
            id = "custom",
            name = "Custom Endpoint",
            type = ProviderType.CUSTOM,
            defaultBaseUrl = "https://",
            supportsDiscovery = true,
            supportsEmbeddings = true,
            note = "User-supplied HTTPS OpenAI-compatible API.",
        ),
    )
}

object NeuronHttpClient {
    val shared: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/**
 * Adapter for OpenAI, OpenAI-compatible gateways, and custom compatible endpoints.
 */
class OpenAICompatibleProvider(
    private val baseUrl: String,
    private val apiKey: String?,
    private val extraHeaders: Map<String, String> = emptyMap(),
    private val client: OkHttpClient = NeuronHttpClient.shared,
) : AIProvider {

    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val cleanBase = baseUrl.trim().trimEnd('/')
    private val knownSecrets = listOfNotNull(apiKey)

    private fun Request.Builder.applyAuth(): Request.Builder {
        if (!apiKey.isNullOrBlank()) header("Authorization", "Bearer $apiKey")
        extraHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) header(k, v)
        }
        return this
    }

    override suspend fun testConnection(): ConnectionResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val req = Request.Builder()
                .url("$cleanBase/models")
                .applyAuth()
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    ConnectionResult(
                        success = true,
                        latencyMs = latency,
                        message = "Connected (HTTP ${resp.code})",
                        httpCode = resp.code,
                    )
                } else {
                    ConnectionResult(
                        success = false,
                        latencyMs = latency,
                        message = "HTTP ${resp.code}: ${extractErrorMessage(body)}",
                        httpCode = resp.code,
                        redactedDiagnostics = SecretRedactor.redact(body.take(400), knownSecrets),
                    )
                }
            }
        } catch (e: Exception) {
            val latency = System.currentTimeMillis() - start
            ConnectionResult(
                success = false,
                latencyMs = latency,
                message = SecretRedactor.redact(e.message ?: "Connection failed", knownSecrets),
            )
        }
    }

    override suspend fun listModels(): ModelDiscoveryResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$cleanBase/models")
                .applyAuth()
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ModelDiscoveryResult.Failure(
                        message = "HTTP ${resp.code}: ${extractErrorMessage(body)}",
                        httpCode = resp.code,
                    )
                }
                val trimmedBody = body.trim()
                val data = if (trimmedBody.startsWith("[")) {
                    JSONArray(trimmedBody)
                } else {
                    val root = JSONObject(trimmedBody)
                    root.optJSONArray("data") ?: root.optJSONArray("models") ?: JSONArray()
                }
                val models = buildList {
                    for (i in 0 until data.length()) {
                        val obj = data.optJSONObject(i) ?: continue
                        val id = obj.optString("id").takeIf { it.isNotBlank() }
                            ?: obj.optString("name").takeIf { it.isNotBlank() }
                            ?: continue
                        val lower = id.lowercase()
                        val isEmbed = lower.contains("embed")
                        val isVision = lower.contains("4o") || lower.contains("vision") || lower.contains("gemini") || lower.contains("claude-3")
                        add(
                            DiscoveredModel(
                                externalId = id,
                                displayName = id,
                                capabilities = ModelCapabilities(
                                    textGeneration = if (isEmbed) CapabilityState.UNSUPPORTED else CapabilityState.SUPPORTED,
                                    streaming = if (isEmbed) CapabilityState.UNSUPPORTED else CapabilityState.SUPPORTED,
                                    vision = if (isVision) CapabilityState.SUPPORTED else CapabilityState.UNKNOWN,
                                    toolCalling = if (!isEmbed && (lower.contains("gpt-4") || lower.contains("claude") || lower.contains("llama-3"))) CapabilityState.SUPPORTED else CapabilityState.UNKNOWN,
                                    structuredOutput = if (lower.contains("gpt-4o")) CapabilityState.SUPPORTED else CapabilityState.UNKNOWN,
                                    embeddings = if (isEmbed) CapabilityState.SUPPORTED else CapabilityState.UNKNOWN,
                                    contextWindowTokens = obj.optInt("context_length").takeIf { it > 0 },
                                ),
                                verificationStatus = ModelVerificationStatus.DISCOVERED,
                            ),
                        )
                    }
                }
                ModelDiscoveryResult.Success(models.sortedBy { it.externalId })
            }
        } catch (e: Exception) {
            ModelDiscoveryResult.Failure(SecretRedactor.redact(e.message ?: "Discovery failed", knownSecrets))
        }
    }

    override fun streamChat(request: ChatRequest): Flow<ChatStreamEvent> = flow {
        val payload = JSONObject().apply {
            put("model", request.modelId)
            put("stream", request.stream)
            put("temperature", request.temperature)
            put("max_tokens", request.maxTokens)
            val msgs = JSONArray()
            if (!request.systemInstruction.isNullOrBlank()) {
                msgs.put(JSONObject().put("role", "system").put("content", request.systemInstruction))
            }
            request.messages.forEach { turn ->
                val role = when (turn.role) {
                    MessageRole.SYSTEM -> "system"
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "assistant"
                    MessageRole.TOOL -> "tool"
                }
                val hasImage = turn.attachments.any { !it.base64Data.isNullOrBlank() && it.mimeType.startsWith("image/") }
                val contentText = buildString {
                    append(turn.content)
                    turn.attachments.forEach { att ->
                        if (!att.textContent.isNullOrBlank()) {
                            append("\n\n[Attached file: ${att.name}]\n")
                            append(att.textContent)
                        }
                    }
                }
                if (hasImage) {
                    val parts = JSONArray().put(JSONObject().put("type", "text").put("text", contentText))
                    turn.attachments.forEach { att ->
                        if (!att.base64Data.isNullOrBlank() && att.mimeType.startsWith("image/")) {
                            parts.put(
                                JSONObject()
                                    .put("type", "image_url")
                                    .put("image_url", JSONObject().put("url", "data:${att.mimeType};base64,${att.base64Data}")),
                            )
                        }
                    }
                    msgs.put(JSONObject().put("role", role).put("content", parts))
                } else {
                    msgs.put(JSONObject().put("role", role).put("content", contentText))
                }
            }
            put("messages", msgs)
            if (request.stream) {
                put("stream_options", JSONObject().put("include_usage", true))
            }
        }

        val httpReq = Request.Builder()
            .url("$cleanBase/chat/completions")
            .applyAuth()
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = client.newCall(httpReq)
        activeCalls[request.requestId] = call
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    emit(
                        ChatStreamEvent.Failure(
                            message = SecretRedactor.redact("HTTP ${resp.code}: ${extractErrorMessage(errBody)}", knownSecrets),
                            category = classifyHttpError(resp.code),
                            httpCode = resp.code,
                            retryable = resp.code == 429 || resp.code >= 500,
                        ),
                    )
                    return@flow
                }

                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val treatAsNonStream = !request.stream || (contentType.contains("application/json") && !contentType.contains("event-stream"))
                if (treatAsNonStream) {
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val firstChoice = root.optJSONArray("choices")?.optJSONObject(0)
                    val msgObj = firstChoice?.optJSONObject("message")
                    val finishReason = JsonTextExtractor.optNonNullString(firstChoice, "finish_reason").ifBlank { "stop" }
                    val rawReasoning = JsonTextExtractor.extractOpenAiReasoning(msgObj)
                    if (rawReasoning.isNotEmpty()) emit(ChatStreamEvent.ReasoningDelta(rawReasoning))
                    val rawText = JsonTextExtractor.extractOpenAiContent(msgObj)
                    if (rawText.isNotEmpty()) {
                        val splitter = ThinkTagStreamSplitter()
                        val part = splitter.feed(rawText)
                        val tail = splitter.flush()
                        val combinedReasoning = part.reasoning + tail.reasoning
                        val combinedText = part.text + tail.text
                        if (combinedReasoning.isNotEmpty()) emit(ChatStreamEvent.ReasoningDelta(combinedReasoning))
                        if (combinedText.isNotEmpty()) emit(ChatStreamEvent.TextDelta(combinedText))
                    }
                    root.optJSONObject("usage")?.let { u ->
                        emit(
                            ChatStreamEvent.Usage(
                                UsageMetadata(
                                    promptTokens = u.optInt("prompt_tokens"),
                                    completionTokens = u.optInt("completion_tokens"),
                                    totalTokens = u.optInt("total_tokens"),
                                    isEstimated = false,
                                ),
                            ),
                        )
                    }
                    emit(ChatStreamEvent.Completed(finishReason))
                    return@flow
                }

                val body = resp.body ?: run {
                    emit(ChatStreamEvent.Failure("Empty response body", "NETWORK_ERROR"))
                    return@flow
                }
                var finishReason = "stop"
                val thinkSplitter = ThinkTagStreamSplitter()
                BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        currentCoroutineContext().ensureActive()
                        val raw = line?.trim().orEmpty()
                        if (!raw.startsWith("data:")) continue
                        val data = raw.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        if (data.isEmpty()) continue
                        val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        val firstChoice = obj.optJSONArray("choices")?.optJSONObject(0)
                        val fr = JsonTextExtractor.optNonNullString(firstChoice, "finish_reason")
                        if (fr.isNotEmpty()) finishReason = fr
                        val deltaObj = firstChoice?.optJSONObject("delta") ?: firstChoice?.optJSONObject("message")
                        val reasoning = JsonTextExtractor.extractOpenAiReasoning(deltaObj)
                        if (reasoning.isNotEmpty()) {
                            emit(ChatStreamEvent.ReasoningDelta(reasoning))
                        }
                        val deltaText = JsonTextExtractor.extractOpenAiContent(deltaObj)
                        if (deltaText.isNotEmpty()) {
                            val split = thinkSplitter.feed(deltaText)
                            if (split.reasoning.isNotEmpty()) emit(ChatStreamEvent.ReasoningDelta(split.reasoning))
                            if (split.text.isNotEmpty()) emit(ChatStreamEvent.TextDelta(split.text))
                        }
                        obj.optJSONObject("usage")?.let { u ->
                            emit(
                                ChatStreamEvent.Usage(
                                    UsageMetadata(
                                        promptTokens = u.optInt("prompt_tokens").takeIf { it > 0 },
                                        completionTokens = u.optInt("completion_tokens").takeIf { it > 0 },
                                        totalTokens = u.optInt("total_tokens").takeIf { it > 0 },
                                        isEstimated = false,
                                    ),
                                ),
                            )
                        }
                    }
                }
                val flushed = thinkSplitter.flush()
                if (flushed.reasoning.isNotEmpty()) emit(ChatStreamEvent.ReasoningDelta(flushed.reasoning))
                if (flushed.text.isNotEmpty()) emit(ChatStreamEvent.TextDelta(flushed.text))
                emit(ChatStreamEvent.Completed(finishReason))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            call.cancel()
            emit(ChatStreamEvent.Cancelled)
        } catch (e: Exception) {
            if (call.isCanceled()) {
                emit(ChatStreamEvent.Cancelled)
            } else {
                emit(
                    ChatStreamEvent.Failure(
                        message = SecretRedactor.redact(e.message ?: "Streaming request failed", knownSecrets),
                        category = "NETWORK_ERROR",
                        retryable = true,
                    ),
                )
            }
        } finally {
            activeCalls.remove(request.requestId)
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun generateEmbedding(input: List<String>, modelId: String?): EmbeddingResult = withContext(Dispatchers.IO) {
        if (input.isEmpty()) return@withContext EmbeddingResult.Failure("Empty embedding input")
        val targetModel = modelId ?: "text-embedding-3-small"
        try {
            val payload = JSONObject()
                .put("model", targetModel)
                .put("input", JSONArray(input))
            val req = Request.Builder()
                .url("$cleanBase/embeddings")
                .applyAuth()
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext if (resp.code == 404 || resp.code == 405) {
                        EmbeddingResult.Unsupported("Endpoint does not expose /embeddings (HTTP ${resp.code})")
                    } else {
                        EmbeddingResult.Failure(SecretRedactor.redact("HTTP ${resp.code}: ${extractErrorMessage(body)}", knownSecrets))
                    }
                }
                val arr = JSONObject(body).optJSONArray("data") ?: return@withContext EmbeddingResult.Failure("Malformed embedding payload")
                val vectors = mutableListOf<FloatArray>()
                for (i in 0 until arr.length()) {
                    val vecJson = arr.getJSONObject(i).getJSONArray("embedding")
                    val fa = FloatArray(vecJson.length()) { idx -> vecJson.getDouble(idx).toFloat() }
                    vectors.add(fa)
                }
                EmbeddingResult.Success(
                    vectors = vectors,
                    modelId = targetModel,
                    dimensions = vectors.firstOrNull()?.size ?: 0,
                )
            }
        } catch (e: Exception) {
            EmbeddingResult.Failure(SecretRedactor.redact(e.message ?: "Embedding failed", knownSecrets))
        }
    }

    fun cancel(requestId: String) {
        activeCalls[requestId]?.cancel()
    }
}

/**
 * Native Google Gemini REST adapter using x-goog-api-key header (never query string secrets in logs).
 */
class GeminiProvider(
    private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    private val apiKey: String?,
    private val client: OkHttpClient = NeuronHttpClient.shared,
) : AIProvider {

    private val cleanBase = baseUrl.trim().trimEnd('/')
    private val knownSecrets = listOfNotNull(apiKey)

    private fun Request.Builder.applyGeminiAuth(): Request.Builder {
        if (!apiKey.isNullOrBlank()) header("x-goog-api-key", apiKey)
        return this
    }

    override suspend fun testConnection(): ConnectionResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (apiKey.isNullOrBlank()) {
            return@withContext ConnectionResult(false, 0, "Missing Gemini API key")
        }
        try {
            val req = Request.Builder().url("$cleanBase/models").applyGeminiAuth().get().build()
            client.newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    ConnectionResult(true, latency, "Connected to Gemini API (HTTP ${resp.code})", resp.code)
                } else {
                    ConnectionResult(
                        success = false,
                        latencyMs = latency,
                        message = "HTTP ${resp.code}: ${extractErrorMessage(body)}",
                        httpCode = resp.code,
                        redactedDiagnostics = SecretRedactor.redact(body.take(400), knownSecrets),
                    )
                }
            }
        } catch (e: Exception) {
            ConnectionResult(false, System.currentTimeMillis() - start, SecretRedactor.redact(e.message ?: "Connection failed", knownSecrets))
        }
    }

    override suspend fun listModels(): ModelDiscoveryResult = withContext(Dispatchers.IO) {
        if (apiKey.isNullOrBlank()) return@withContext ModelDiscoveryResult.Failure("Missing Gemini API key")
        try {
            val req = Request.Builder().url("$cleanBase/models").applyGeminiAuth().get().build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ModelDiscoveryResult.Failure("HTTP ${resp.code}: ${extractErrorMessage(body)}", resp.code)
                }
                val modelsJson = JSONObject(body).optJSONArray("models") ?: JSONArray()
                val out = buildList {
                    for (i in 0 until modelsJson.length()) {
                        val obj = modelsJson.optJSONObject(i) ?: continue
                        val fullName = obj.optString("name").removePrefix("models/")
                        if (fullName.isBlank()) continue
                        val methods = obj.optJSONArray("supportedGenerationMethods")?.let { arr ->
                            (0 until arr.length()).map { arr.getString(it) }.toSet()
                        } ?: emptySet()
                        val supportsGen = methods.contains("generateContent")
                        val supportsEmbed = methods.contains("embedContent")
                        add(
                            DiscoveredModel(
                                externalId = fullName,
                                displayName = obj.optString("displayName").ifBlank { fullName },
                                capabilities = ModelCapabilities(
                                    textGeneration = if (supportsGen) CapabilityState.SUPPORTED else CapabilityState.UNSUPPORTED,
                                    streaming = if (supportsGen) CapabilityState.SUPPORTED else CapabilityState.UNSUPPORTED,
                                    vision = if (fullName.contains("gemini") && supportsGen) CapabilityState.SUPPORTED else CapabilityState.UNKNOWN,
                                    toolCalling = if (supportsGen) CapabilityState.SUPPORTED else CapabilityState.UNKNOWN,
                                    structuredOutput = if (supportsGen) CapabilityState.SUPPORTED else CapabilityState.UNKNOWN,
                                    embeddings = if (supportsEmbed) CapabilityState.SUPPORTED else CapabilityState.UNSUPPORTED,
                                    audioInput = if (fullName.contains("2.0") || fullName.contains("2.5") || fullName.contains("1.5")) CapabilityState.SUPPORTED else CapabilityState.UNKNOWN,
                                    contextWindowTokens = obj.optInt("inputTokenLimit").takeIf { it > 0 },
                                ),
                                verificationStatus = ModelVerificationStatus.DISCOVERED,
                            ),
                        )
                    }
                }
                ModelDiscoveryResult.Success(out.sortedBy { it.externalId })
            }
        } catch (e: Exception) {
            ModelDiscoveryResult.Failure(SecretRedactor.redact(e.message ?: "Model discovery failed", knownSecrets))
        }
    }

    override fun streamChat(request: ChatRequest): Flow<ChatStreamEvent> = flow {
        if (apiKey.isNullOrBlank()) {
            emit(ChatStreamEvent.Failure("Missing Gemini API key", "AUTH_ERROR", 401, retryable = false))
            return@flow
        }
        val contents = JSONArray()
        request.messages.forEach { turn ->
            val role = if (turn.role == MessageRole.ASSISTANT) "model" else "user"
            val parts = JSONArray()
            val textBuilder = StringBuilder(turn.content)
            turn.attachments.forEach { att ->
                if (!att.textContent.isNullOrBlank()) {
                    textBuilder.append("\n\n[Attached: ${att.name}]\n").append(att.textContent)
                }
                if (!att.base64Data.isNullOrBlank() && att.mimeType.startsWith("image/")) {
                    parts.put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject().put("mime_type", att.mimeType).put("data", att.base64Data),
                        ),
                    )
                }
            }
            parts.put(JSONObject().put("text", textBuilder.toString()))
            contents.put(JSONObject().put("role", role).put("parts", parts))
        }
        val payload = JSONObject().apply {
            put("contents", contents)
            if (!request.systemInstruction.isNullOrBlank()) {
                put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", request.systemInstruction))))
            }
            put("generationConfig", JSONObject().put("temperature", request.temperature).put("maxOutputTokens", request.maxTokens))
        }

        val action = if (request.stream) "streamGenerateContent?alt=sse" else "generateContent"
        val url = "$cleanBase/models/${request.modelId}:$action"
        val httpReq = Request.Builder()
            .url(url)
            .applyGeminiAuth()
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = client.newCall(httpReq)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    emit(ChatStreamEvent.Failure(SecretRedactor.redact("HTTP ${resp.code}: ${extractErrorMessage(err)}", knownSecrets), classifyHttpError(resp.code), resp.code, resp.code == 429 || resp.code >= 500))
                    return@flow
                }
                val body = resp.body ?: run {
                    emit(ChatStreamEvent.Failure("Empty Gemini response", "NETWORK_ERROR"))
                    return@flow
                }
                if (!request.stream) {
                    val root = JSONObject(body.string())
                    val firstCand = root.optJSONArray("candidates")?.optJSONObject(0)
                    val finishReason = JsonTextExtractor.optNonNullString(firstCand, "finishReason").ifBlank { "stop" }
                    val parts = firstCand?.optJSONObject("content")?.optJSONArray("parts")
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val p = parts.optJSONObject(i) ?: continue
                            val t = JsonTextExtractor.optNonNullString(p, "text")
                            if (t.isEmpty()) continue
                            if (p.optBoolean("thought", false)) {
                                emit(ChatStreamEvent.ReasoningDelta(t))
                            } else {
                                emit(ChatStreamEvent.TextDelta(t))
                            }
                        }
                    }
                    root.optJSONObject("usageMetadata")?.let { u ->
                        emit(
                            ChatStreamEvent.Usage(
                                UsageMetadata(
                                    promptTokens = u.optInt("promptTokenCount").takeIf { it > 0 },
                                    completionTokens = u.optInt("candidatesTokenCount").takeIf { it > 0 },
                                    totalTokens = u.optInt("totalTokenCount").takeIf { it > 0 },
                                    isEstimated = false,
                                ),
                            ),
                        )
                    }
                    emit(ChatStreamEvent.Completed(finishReason))
                    return@flow
                }
                var finishReason = "stop"
                BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        currentCoroutineContext().ensureActive()
                        val raw = line?.trim().orEmpty()
                        if (!raw.startsWith("data:")) continue
                        val data = raw.removePrefix("data:").trim()
                        val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        val firstCand = obj.optJSONArray("candidates")?.optJSONObject(0)
                        val fr = JsonTextExtractor.optNonNullString(firstCand, "finishReason")
                        if (fr.isNotEmpty()) finishReason = fr
                        val parts = firstCand?.optJSONObject("content")?.optJSONArray("parts")
                        if (parts != null) {
                            for (i in 0 until parts.length()) {
                                val p = parts.optJSONObject(i) ?: continue
                                val t = JsonTextExtractor.optNonNullString(p, "text")
                                if (t.isEmpty()) continue
                                if (p.optBoolean("thought", false)) {
                                    emit(ChatStreamEvent.ReasoningDelta(t))
                                } else {
                                    emit(ChatStreamEvent.TextDelta(t))
                                }
                            }
                        }
                        obj.optJSONObject("usageMetadata")?.let { u ->
                            emit(
                                ChatStreamEvent.Usage(
                                    UsageMetadata(
                                        promptTokens = u.optInt("promptTokenCount").takeIf { it > 0 },
                                        completionTokens = u.optInt("candidatesTokenCount").takeIf { it > 0 },
                                        totalTokens = u.optInt("totalTokenCount").takeIf { it > 0 },
                                        isEstimated = false,
                                    ),
                                ),
                            )
                        }
                    }
                }
                emit(ChatStreamEvent.Completed(finishReason))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            call.cancel()
            emit(ChatStreamEvent.Cancelled)
        } catch (e: Exception) {
            emit(ChatStreamEvent.Failure(SecretRedactor.redact(e.message ?: "Gemini request failed", knownSecrets), "NETWORK_ERROR"))
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun generateEmbedding(input: List<String>, modelId: String?): EmbeddingResult = withContext(Dispatchers.IO) {
        if (apiKey.isNullOrBlank()) return@withContext EmbeddingResult.Failure("Missing Gemini API key")
        val targetModel = modelId ?: "text-embedding-004"
        try {
            val vectors = mutableListOf<FloatArray>()
            for (text in input) {
                val payload = JSONObject()
                    .put("model", "models/$targetModel")
                    .put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
                val req = Request.Builder()
                    .url("$cleanBase/models/$targetModel:embedContent")
                    .applyGeminiAuth()
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext EmbeddingResult.Failure(SecretRedactor.redact("HTTP ${resp.code}: ${extractErrorMessage(body)}", knownSecrets))
                    }
                    val vals = JSONObject(body).getJSONObject("embedding").getJSONArray("values")
                    vectors.add(FloatArray(vals.length()) { idx -> vals.getDouble(idx).toFloat() })
                }
            }
            EmbeddingResult.Success(vectors, targetModel, vectors.firstOrNull()?.size ?: 0)
        } catch (e: Exception) {
            EmbeddingResult.Failure(SecretRedactor.redact(e.message ?: "Gemini embedding failed", knownSecrets))
        }
    }
}

/**
 * Native Anthropic Claude Messages API adapter.
 */
class AnthropicProvider(
    private val baseUrl: String = "https://api.anthropic.com/v1",
    private val apiKey: String?,
    private val client: OkHttpClient = NeuronHttpClient.shared,
) : AIProvider {

    private val cleanBase = baseUrl.trim().trimEnd('/')
    private val knownSecrets = listOfNotNull(apiKey)

    private fun Request.Builder.applyAnthropicAuth(): Request.Builder {
        if (!apiKey.isNullOrBlank()) header("x-api-key", apiKey)
        header("anthropic-version", "2023-06-01")
        return this
    }

    override suspend fun testConnection(): ConnectionResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (apiKey.isNullOrBlank()) return@withContext ConnectionResult(false, 0, "Missing Anthropic API key")
        try {
            val req = Request.Builder().url("$cleanBase/models").applyAnthropicAuth().get().build()
            client.newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    ConnectionResult(true, latency, "Connected to Anthropic (HTTP ${resp.code})", resp.code)
                } else {
                    ConnectionResult(false, latency, "HTTP ${resp.code}: ${extractErrorMessage(body)}", resp.code, SecretRedactor.redact(body.take(400), knownSecrets))
                }
            }
        } catch (e: Exception) {
            ConnectionResult(false, System.currentTimeMillis() - start, SecretRedactor.redact(e.message ?: "Connection failed", knownSecrets))
        }
    }

    override suspend fun listModels(): ModelDiscoveryResult = withContext(Dispatchers.IO) {
        if (apiKey.isNullOrBlank()) return@withContext ModelDiscoveryResult.Failure("Missing Anthropic API key")
        try {
            val req = Request.Builder().url("$cleanBase/models").applyAnthropicAuth().get().build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ModelDiscoveryResult.Failure("HTTP ${resp.code}: ${extractErrorMessage(body)}", resp.code)
                }
                val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
                val out = buildList {
                    for (i in 0 until data.length()) {
                        val obj = data.optJSONObject(i) ?: continue
                        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                        add(
                            DiscoveredModel(
                                externalId = id,
                                displayName = obj.optString("display_name").ifBlank { id },
                                capabilities = ModelCapabilities(
                                    textGeneration = CapabilityState.SUPPORTED,
                                    streaming = CapabilityState.SUPPORTED,
                                    vision = CapabilityState.SUPPORTED,
                                    toolCalling = CapabilityState.SUPPORTED,
                                    embeddings = CapabilityState.UNSUPPORTED,
                                ),
                                verificationStatus = ModelVerificationStatus.DISCOVERED,
                            ),
                        )
                    }
                }
                ModelDiscoveryResult.Success(out)
            }
        } catch (e: Exception) {
            ModelDiscoveryResult.Failure(SecretRedactor.redact(e.message ?: "Discovery failed", knownSecrets))
        }
    }

    override fun streamChat(request: ChatRequest): Flow<ChatStreamEvent> = flow {
        if (apiKey.isNullOrBlank()) {
            emit(ChatStreamEvent.Failure("Missing Anthropic API key", "AUTH_ERROR", 401, retryable = false))
            return@flow
        }
        val messages = JSONArray()
        request.messages.filter { it.role != MessageRole.SYSTEM }.forEach { turn ->
            val role = if (turn.role == MessageRole.ASSISTANT) "assistant" else "user"
            val text = buildString {
                append(turn.content)
                turn.attachments.forEach { att ->
                    if (!att.textContent.isNullOrBlank()) {
                        append("\n\n[Attached: ${att.name}]\n").append(att.textContent)
                    }
                }
            }
            messages.put(JSONObject().put("role", role).put("content", text))
        }
        val payload = JSONObject().apply {
            put("model", request.modelId)
            put("max_tokens", request.maxTokens)
            put("stream", request.stream)
            put("temperature", request.temperature)
            if (!request.systemInstruction.isNullOrBlank()) put("system", request.systemInstruction)
            put("messages", messages)
        }
        val httpReq = Request.Builder()
            .url("$cleanBase/messages")
            .applyAnthropicAuth()
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val call = client.newCall(httpReq)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    emit(ChatStreamEvent.Failure(SecretRedactor.redact("HTTP ${resp.code}: ${extractErrorMessage(err)}", knownSecrets), classifyHttpError(resp.code), resp.code, resp.code == 429 || resp.code >= 500))
                    return@flow
                }
                val body = resp.body ?: run {
                    emit(ChatStreamEvent.Failure("Empty Anthropic response", "NETWORK_ERROR"))
                    return@flow
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (!request.stream || (contentType.contains("application/json") && !contentType.contains("event-stream"))) {
                    val root = JSONObject(body.string())
                    val finishReason = JsonTextExtractor.optNonNullString(root, "stop_reason").ifBlank { "stop" }
                    val blocks = root.optJSONArray("content")
                    if (blocks != null) {
                        for (i in 0 until blocks.length()) {
                            val b = blocks.optJSONObject(i) ?: continue
                            when (JsonTextExtractor.optNonNullString(b, "type")) {
                                "thinking" -> {
                                    val t = JsonTextExtractor.optNonNullString(b, "thinking")
                                    if (t.isNotEmpty()) emit(ChatStreamEvent.ReasoningDelta(t))
                                }
                                "text" -> {
                                    val t = JsonTextExtractor.optNonNullString(b, "text")
                                    if (t.isNotEmpty()) emit(ChatStreamEvent.TextDelta(t))
                                }
                            }
                        }
                    }
                    root.optJSONObject("usage")?.let { u ->
                        val inTok = u.optInt("input_tokens").takeIf { it > 0 }
                        val outTok = u.optInt("output_tokens").takeIf { it > 0 }
                        emit(
                            ChatStreamEvent.Usage(
                                UsageMetadata(
                                    promptTokens = inTok,
                                    completionTokens = outTok,
                                    totalTokens = (inTok ?: 0) + (outTok ?: 0),
                                    isEstimated = false,
                                ),
                            ),
                        )
                    }
                    emit(ChatStreamEvent.Completed(finishReason))
                    return@flow
                }
                var finishReason = "stop"
                BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                    var line: String?
                    var inTokens: Int? = null
                    var outTokens: Int? = null
                    while (reader.readLine().also { line = it } != null) {
                        currentCoroutineContext().ensureActive()
                        val raw = line?.trim().orEmpty()
                        if (!raw.startsWith("data:")) continue
                        val data = raw.removePrefix("data:").trim()
                        val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        when (obj.optString("type")) {
                            "content_block_delta" -> {
                                val deltaObj = obj.optJSONObject("delta")
                                val deltaType = JsonTextExtractor.optNonNullString(deltaObj, "type")
                                if (deltaType == "thinking_delta") {
                                    val thinking = JsonTextExtractor.optNonNullString(deltaObj, "thinking")
                                    if (thinking.isNotEmpty()) emit(ChatStreamEvent.ReasoningDelta(thinking))
                                } else {
                                    val text = JsonTextExtractor.optNonNullString(deltaObj, "text")
                                    if (text.isNotEmpty()) emit(ChatStreamEvent.TextDelta(text))
                                }
                            }
                            "message_start" -> {
                                inTokens = obj.optJSONObject("message")?.optJSONObject("usage")?.optInt("input_tokens")
                            }
                            "message_delta" -> {
                                val sr = JsonTextExtractor.optNonNullString(obj.optJSONObject("delta"), "stop_reason")
                                if (sr.isNotEmpty()) finishReason = sr
                                outTokens = obj.optJSONObject("usage")?.optInt("output_tokens")
                            }
                        }
                    }
                    if (inTokens != null || outTokens != null) {
                        emit(
                            ChatStreamEvent.Usage(
                                UsageMetadata(
                                    promptTokens = inTokens,
                                    completionTokens = outTokens,
                                    totalTokens = (inTokens ?: 0) + (outTokens ?: 0),
                                    isEstimated = false,
                                ),
                            ),
                        )
                    }
                }
                emit(ChatStreamEvent.Completed(finishReason))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            call.cancel()
            emit(ChatStreamEvent.Cancelled)
        } catch (e: Exception) {
            emit(ChatStreamEvent.Failure(SecretRedactor.redact(e.message ?: "Anthropic request failed", knownSecrets), "NETWORK_ERROR"))
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun generateEmbedding(input: List<String>, modelId: String?): EmbeddingResult {
        return EmbeddingResult.Unsupported("Anthropic does not provide a native embeddings endpoint. Configure an OpenAI, Gemini, or local embedding index instead.")
    }
}

object ProviderFactory {
    fun create(
        type: ProviderType,
        baseUrl: String,
        apiKey: String?,
        client: OkHttpClient = NeuronHttpClient.shared,
    ): AIProvider = when (type) {
        ProviderType.GEMINI -> GeminiProvider(baseUrl = baseUrl, apiKey = apiKey, client = client)
        ProviderType.ANTHROPIC -> AnthropicProvider(baseUrl = baseUrl, apiKey = apiKey, client = client)
        ProviderType.OPENAI,
        ProviderType.OPENAI_COMPATIBLE,
        ProviderType.CUSTOM,
        -> OpenAICompatibleProvider(baseUrl = baseUrl, apiKey = apiKey, client = client)
        ProviderType.LOCAL_LLAMA_CPP -> error("Use LocalLlamaRuntime for LOCAL_LLAMA_CPP models")
    }
}

private fun extractErrorMessage(raw: String): String {
    if (raw.isBlank()) return "Unknown error"
    return runCatching {
        val obj = JSONObject(raw)
        obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
            ?: obj.optString("message").takeIf { it.isNotBlank() }
            ?: raw.take(200)
    }.getOrDefault(raw.take(200))
}

private fun classifyHttpError(code: Int): String = when (code) {
    401, 403 -> "AUTH_ERROR"
    404 -> "MODEL_NOT_FOUND"
    429 -> "RATE_LIMIT"
    in 400..499 -> "INVALID_REQUEST"
    in 500..599 -> "SERVER_ERROR"
    else -> "HTTP_ERROR"
}
