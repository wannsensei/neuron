package com.example.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.core.common.newId
import com.example.core.common.nowMillis

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val type: String, // ProviderType name
    val baseUrl: String,
    val isEnabled: Boolean = true,
    val isCustom: Boolean = false,
    val allowLocalHttp: Boolean = false,
    val status: String = "UNVERIFIED", // UNVERIFIED, CONNECTED, FAILED, DISABLED
    val lastStatusMessage: String? = null,
    val lastCheckedAt: Long? = null,
    val credentialRefId: String? = null,
    val defaultHeadersJson: String = "{}",
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = nowMillis(),
    val deletedAt: Long? = null,
    val version: Int = 1,
)

@Entity(
    tableName = "credential_references",
    foreignKeys = [
        ForeignKey(
            entity = ProviderEntity::class,
            parentColumns = ["id"],
            childColumns = ["providerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("providerId")],
)
data class CredentialReferenceEntity(
    @PrimaryKey val id: String = newId(),
    val providerId: String,
    val label: String,
    val maskedHint: String, // e.g., "sk-...abcd" (never raw key)
    val rotatedAt: Long = nowMillis(),
    val createdAt: Long = nowMillis(),
)

@Entity(
    tableName = "ai_models",
    foreignKeys = [
        ForeignKey(
            entity = ProviderEntity::class,
            parentColumns = ["id"],
            childColumns = ["providerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("providerId"), Index(value = ["providerId", "externalId"], unique = true)],
)
data class AIModelEntity(
    @PrimaryKey val id: String = newId(),
    val providerId: String,
    val externalId: String,
    val displayName: String,
    val runtimeKind: String = "CLOUD_API", // CLOUD_API, LOCAL_GGUF
    val verificationStatus: String = "CATALOG_KNOWN",
    val isDefaultChat: Boolean = false,
    val isDefaultEmbedding: Boolean = false,
    val contextWindowTokens: Int? = null,
    val defaultTemperature: Double = 0.7,
    val defaultMaxTokens: Int = 2048,
    val localFilePath: String? = null,
    val localFileSizeBytes: Long? = null,
    val localQuantization: String? = null,
    val localArchitecture: String? = null,
    val supportsText: String = "SUPPORTED",
    val supportsStreaming: String = "UNKNOWN",
    val supportsVision: String = "UNKNOWN",
    val supportsTools: String = "UNKNOWN",
    val supportsStructuredOutput: String = "UNKNOWN",
    val supportsEmbeddings: String = "UNKNOWN",
    val supportsAudioInput: String = "UNKNOWN",
    val supportsAudioOutput: String = "UNKNOWN",
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = nowMillis(),
    val version: Int = 1,
)

@Entity(tableName = "model_capabilities")
data class ModelCapabilityEntity(
    @PrimaryKey val id: String = newId(),
    val modelId: String,
    val capabilityKey: String,
    val state: String, // SUPPORTED, UNSUPPORTED, UNKNOWN
    val notes: String? = null,
    val updatedAt: Long = nowMillis(),
)

@Entity(tableName = "runtime_sessions")
data class RuntimeSessionEntity(
    @PrimaryKey val id: String = newId(),
    val runtimeKind: String,
    val modelId: String?,
    val state: String, // IDLE, LOADING, LOADED, ERROR, UNLOADED
    val contextLength: Int = 2048,
    val threadsUsed: Int = 4,
    val memoryEstimateMb: Long? = null,
    val startedAt: Long = nowMillis(),
    val endedAt: Long? = null,
    val lastError: String? = null,
)

@Entity(tableName = "routing_policies")
data class RoutingPolicyEntity(
    @PrimaryKey val id: String = "default",
    val defaultChatModelId: String? = null,
    val defaultEmbeddingModelId: String? = null,
    val privacyMode: String = "STANDARD", // STANDARD, LOCAL_ONLY
    val allowCloudFallback: Boolean = false,
    val askBeforePaidFallback: Boolean = true,
    val maxRetries: Int = 2,
    val updatedAt: Long = nowMillis(),
)

@Entity(
    tableName = "conversations",
    indices = [Index("updatedAt"), Index("workspaceId")],
)
data class ConversationEntity(
    @PrimaryKey val id: String = newId(),
    val title: String,
    val modelId: String? = null,
    val agentId: String? = null,
    val workspaceId: String = "default",
    val knowledgeBaseId: String? = null,
    val privacyMode: String = "STANDARD", // STANDARD, LOCAL_ONLY
    val useMemory: Boolean = true,
    val useRag: Boolean = false,
    val useTools: Boolean = false,
    val isPinned: Boolean = false,
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = nowMillis(),
    val deletedAt: Long? = null,
    val version: Int = 1,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["conversationId", "createdAt"])],
)
data class MessageEntity(
    @PrimaryKey val id: String = newId(),
    val conversationId: String,
    val parentMessageId: String? = null,
    val branchIndex: Int = 0,
    val role: String, // USER, ASSISTANT, SYSTEM, TOOL
    val content: String,
    val status: String = "COMPLETED", // PENDING, STREAMING, COMPLETED, FAILED, CANCELLED, PARTIAL
    val modelId: String? = null,
    val providerName: String? = null,
    val runtimeKind: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val isTokensEstimated: Boolean = false,
    val latencyMs: Long? = null,
    val errorMessage: String? = null,
    val citationsJson: String? = null,
    val usedMemoryIdsJson: String? = null,
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = nowMillis(),
)

@Entity(
    tableName = "message_parts",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("messageId")],
)
data class MessagePartEntity(
    @PrimaryKey val id: String = newId(),
    val messageId: String,
    val partType: String, // TEXT, CODE, CITATION, TOOL_CALL, TOOL_RESULT
    val content: String,
    val metadataJson: String = "{}",
    val orderIndex: Int = 0,
)

@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("messageId")],
)
data class AttachmentEntity(
    @PrimaryKey val id: String = newId(),
    val messageId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val storagePath: String,
    val extractedTextPreview: String? = null,
    val createdAt: Long = nowMillis(),
)

@Entity(
    tableName = "message_branches",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class MessageBranchEntity(
    @PrimaryKey val id: String = newId(),
    val conversationId: String,
    val parentMessageId: String,
    val activeChildMessageId: String,
    val createdAt: Long = nowMillis(),
)
