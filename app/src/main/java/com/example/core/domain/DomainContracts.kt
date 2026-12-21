package com.example.core.domain

import kotlinx.coroutines.flow.Flow

enum class CapabilityState { SUPPORTED, UNSUPPORTED, UNKNOWN }

enum class ProviderType {
    GEMINI,
    OPENAI,
    ANTHROPIC,
    OPENAI_COMPATIBLE,
    CUSTOM,
    LOCAL_LLAMA_CPP,
}

enum class ModelVerificationStatus {
    CATALOG_KNOWN,
    DISCOVERED,
    ACCESSIBLE,
    VERIFIED,
    UNAVAILABLE,
}

enum class RuntimeKind {
    CLOUD_API,
    LOCAL_GGUF,
}

enum class PrivacyMode {
    STANDARD,
    LOCAL_ONLY,
}

enum class MessageRole {
    SYSTEM,
    USER,
    ASSISTANT,
    TOOL,
}

enum class MessageStatus {
    PENDING,
    STREAMING,
    COMPLETED,
    FAILED,
    CANCELLED,
    PARTIAL,
}

enum class MemoryScope {
    GLOBAL,
    WORKSPACE,
    AGENT,
    CONVERSATION,
}

enum class ExecutionStatus {
    QUEUED,
    RUNNING,
    WAITING_FOR_CONFIRMATION,
    SUCCEEDED,
    FAILED,
    CANCELLED,
}

enum class SyncAdapterType {
    WEBDAV,
    S3_COMPATIBLE,
    GOOGLE_DRIVE,
    SELF_HOSTED,
}

data class ModelCapabilities(
    val textGeneration: CapabilityState = CapabilityState.SUPPORTED,
    val streaming: CapabilityState = CapabilityState.UNKNOWN,
    val vision: CapabilityState = CapabilityState.UNKNOWN,
    val toolCalling: CapabilityState = CapabilityState.UNKNOWN,
    val structuredOutput: CapabilityState = CapabilityState.UNKNOWN,
    val embeddings: CapabilityState = CapabilityState.UNKNOWN,
    val audioInput: CapabilityState = CapabilityState.UNKNOWN,
    val audioOutput: CapabilityState = CapabilityState.UNKNOWN,
    val contextWindowTokens: Int? = null,
)

data class RuntimeCapabilities(
    val runtimeId: String,
    val runtimeKind: RuntimeKind,
    val available: Boolean,
    val supportsStreaming: Boolean,
    val supportsCancellation: Boolean,
    val supportsEmbeddings: Boolean,
    val unavailableReason: String? = null,
)

data class ChatAttachmentPayload(
    val name: String,
    val mimeType: String,
    val textContent: String? = null,
    val base64Data: String? = null,
)

data class ChatTurn(
    val role: MessageRole,
    val content: String,
    val attachments: List<ChatAttachmentPayload> = emptyList(),
)

data class ToolSpec(
    val name: String,
    val description: String,
    val inputSchemaJson: String,
)

data class ChatRequest(
    val requestId: String,
    val modelId: String,
    val systemInstruction: String? = null,
    val messages: List<ChatTurn>,
    val temperature: Double = 0.7,
    val maxTokens: Int = 2048,
    val stream: Boolean = true,
    val tools: List<ToolSpec> = emptyList(),
    val thinkEnabled: Boolean = true,
)

data class UsageMetadata(
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    val isEstimated: Boolean = false,
)

sealed interface ChatStreamEvent {
    data class TextDelta(val delta: String) : ChatStreamEvent
    data class ReasoningDelta(val delta: String) : ChatStreamEvent
    data class ToolCallRequest(
        val callId: String,
        val toolName: String,
        val argumentsJson: String,
    ) : ChatStreamEvent
    data class ToolResult(
        val callId: String,
        val toolName: String,
        val output: String,
        val isError: Boolean = false,
    ) : ChatStreamEvent
    data class Usage(val metadata: UsageMetadata) : ChatStreamEvent
    data class Completed(val finishReason: String = "stop") : ChatStreamEvent
    data object Cancelled : ChatStreamEvent
    data class Failure(
        val message: String,
        val category: String = "PROVIDER_ERROR",
        val httpCode: Int? = null,
        val retryable: Boolean = true,
    ) : ChatStreamEvent
}

data class InferenceRequest(
    val requestId: String,
    val modelPathOrId: String,
    val prompt: String,
    val systemPrompt: String? = null,
    val contextLength: Int = 2048,
    val maxTokens: Int = 512,
    val temperature: Float = 0.7f,
)

sealed interface InferenceEvent {
    data class TokenDelta(val text: String) : InferenceEvent
    data class Completed(val generatedTokens: Int, val elapsedMs: Long) : InferenceEvent
    data object Cancelled : InferenceEvent
    data class Failure(val message: String, val category: String = "RUNTIME_ERROR") : InferenceEvent
}

interface InferenceRuntime {
    val runtimeId: String
    suspend fun getCapabilities(): RuntimeCapabilities
    fun generate(request: InferenceRequest): Flow<InferenceEvent>
    suspend fun cancel(requestId: String)
    suspend fun release()
}

data class ConnectionResult(
    val success: Boolean,
    val latencyMs: Long,
    val message: String,
    val httpCode: Int? = null,
    val redactedDiagnostics: String? = null,
)

data class DiscoveredModel(
    val externalId: String,
    val displayName: String,
    val capabilities: ModelCapabilities,
    val verificationStatus: ModelVerificationStatus,
)

sealed interface ModelDiscoveryResult {
    data class Success(val models: List<DiscoveredModel>) : ModelDiscoveryResult
    data class Unsupported(val reason: String) : ModelDiscoveryResult
    data class Failure(val message: String, val httpCode: Int? = null) : ModelDiscoveryResult
}

sealed interface EmbeddingResult {
    data class Success(
        val vectors: List<FloatArray>,
        val modelId: String,
        val dimensions: Int,
    ) : EmbeddingResult
    data class Unsupported(val reason: String) : EmbeddingResult
    data class Failure(val message: String) : EmbeddingResult
}

interface AIProvider {
    suspend fun testConnection(): ConnectionResult
    suspend fun listModels(): ModelDiscoveryResult
    fun streamChat(request: ChatRequest): Flow<ChatStreamEvent>
    suspend fun generateEmbedding(input: List<String>, modelId: String? = null): EmbeddingResult
    fun cancel(requestId: String) {}
}

data class VectorRecord(
    val id: String,
    val documentId: String,
    val chunkId: String,
    val embedding: FloatArray,
    val modelId: String,
    val dimensions: Int,
)

data class VectorMatch(
    val id: String,
    val documentId: String,
    val chunkId: String,
    val score: Float,
)

interface VectorStore {
    suspend fun upsert(collectionId: String, vectors: List<VectorRecord>)
    suspend fun search(collectionId: String, query: FloatArray, limit: Int): List<VectorMatch>
    suspend fun delete(collectionId: String, ids: List<String>)
    suspend fun deleteByDocument(collectionId: String, documentId: String)
    suspend fun clearCollection(collectionId: String)
}

data class SyncItem(
    val id: String,
    val type: String,
    val version: Int,
    val updatedAt: Long,
    val contentHash: String,
    val payloadBytes: ByteArray,
    val encrypted: Boolean = false,
)

sealed interface SyncConnectionResult {
    data class Connected(val message: String, val cursor: String? = null) : SyncConnectionResult
    data class Unsupported(val reason: String) : SyncConnectionResult
    data class Failure(val message: String) : SyncConnectionResult
}

sealed interface SyncResult {
    data class Success(val remoteVersion: String? = null, val cursor: String? = null) : SyncResult
    data class Conflict(val remoteItem: SyncItem) : SyncResult
    data class Failure(val message: String, val retryable: Boolean = true) : SyncResult
}

data class SyncChanges(
    val items: List<SyncItem>,
    val nextCursor: String? = null,
    val error: String? = null,
)

interface SyncProvider {
    suspend fun connect(): SyncConnectionResult
    suspend fun upload(item: SyncItem): SyncResult
    suspend fun download(itemId: String): SyncItem?
    suspend fun getChanges(cursor: String?): SyncChanges
    suspend fun disconnect()
}
