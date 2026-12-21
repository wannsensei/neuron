package com.example.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.core.common.newId
import com.example.core.common.nowMillis

@Entity(tableName = "knowledge_bases")
data class KnowledgeBaseEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val description: String = "",
    val embeddingModelId: String = "local-hash-v1",
    val embeddingVersion: String = "1",
    val embeddingDimensions: Int = 0, // 0 = unset until first indexed vector or lexical mode
    val indexMode: String = "HYBRID_LEXICAL", // HYBRID_LEXICAL, DENSE_EMBEDDING
    val chunkSizeChars: Int = 800,
    val chunkOverlapChars: Int = 120,
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = nowMillis(),
    val deletedAt: Long? = null,
    val version: Int = 1,
)

@Entity(
    tableName = "documents",
    foreignKeys = [
        ForeignKey(
            entity = KnowledgeBaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["knowledgeBaseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("knowledgeBaseId")],
)
data class DocumentEntity(
    @PrimaryKey val id: String = newId(),
    val knowledgeBaseId: String,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val contentHash: String,
    val storagePath: String,
    val status: String = "PENDING", // PENDING, EXTRACTING, INDEXING, READY, FAILED
    val progressPercent: Int = 0,
    val chunkCount: Int = 0,
    val pageCount: Int? = null,
    val parserVersion: String = "1.0",
    val errorMessage: String? = null,
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = nowMillis(),
)

@Entity(
    tableName = "document_chunks",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("documentId"), Index("knowledgeBaseId")],
)
data class DocumentChunkEntity(
    @PrimaryKey val id: String = newId(),
    val knowledgeBaseId: String,
    val documentId: String,
    val chunkIndex: Int,
    val pageNumber: Int? = null,
    val content: String,
    val tokenEstimate: Int = 0,
    val chunkerVersion: String = "1.0",
    val createdAt: Long = nowMillis(),
)

@Entity(
    tableName = "embedding_indices",
    foreignKeys = [
        ForeignKey(
            entity = KnowledgeBaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["knowledgeBaseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("knowledgeBaseId")],
)
data class EmbeddingIndexEntity(
    @PrimaryKey val id: String = newId(),
    val knowledgeBaseId: String,
    val embeddingProvider: String,
    val embeddingModelId: String,
    val embeddingVersion: String,
    val dimensions: Int,
    val vectorCount: Int = 0,
    val updatedAt: Long = nowMillis(),
)

@Entity(
    tableName = "retrieval_records",
    indices = [Index("knowledgeBaseId"), Index("createdAt")],
)
data class RetrievalRecordEntity(
    @PrimaryKey val id: String = newId(),
    val knowledgeBaseId: String,
    val conversationId: String? = null,
    val query: String,
    val mode: String, // VECTOR, LEXICAL, HYBRID
    val matchedChunkIdsJson: String,
    val topScore: Float = 0f,
    val latencyMs: Long = 0L,
    val createdAt: Long = nowMillis(),
)

@Entity(tableName = "memories", indices = [Index("scope"), Index("isEnabled")])
data class MemoryEntity(
    @PrimaryKey val id: String = newId(),
    val content: String,
    val scope: String = "GLOBAL", // GLOBAL, WORKSPACE, AGENT, CONVERSATION
    val scopeTargetId: String? = null,
    val category: String = "PREFERENCE", // PREFERENCE, FACT, INSTRUCTION, PROJECT
    val isEnabled: Boolean = true,
    val containsWarning: Boolean = false,
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = nowMillis(),
    val version: Int = 1,
)

@Entity(tableName = "agents")
data class AgentEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val description: String = "",
    val iconKey: String = "smart_toy",
    val systemInstructions: String,
    val modelId: String? = null,
    val temperature: Double = 0.7,
    val maxTokens: Int = 2048,
    val memoryScope: String = "GLOBAL",
    val useMemory: Boolean = true,
    val isArchived: Boolean = false,
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = nowMillis(),
    val version: Int = 1,
)

@Entity(
    tableName = "agent_knowledge_links",
    primaryKeys = ["agentId", "knowledgeBaseId"],
    foreignKeys = [
        ForeignKey(
            entity = AgentEntity::class,
            parentColumns = ["id"],
            childColumns = ["agentId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = KnowledgeBaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["knowledgeBaseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("knowledgeBaseId")],
)
data class AgentKnowledgeLinkEntity(
    val agentId: String,
    val knowledgeBaseId: String,
)

@Entity(
    tableName = "agent_tool_permissions",
    primaryKeys = ["agentId", "toolId"],
    foreignKeys = [
        ForeignKey(
            entity = AgentEntity::class,
            parentColumns = ["id"],
            childColumns = ["agentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class AgentToolPermissionEntity(
    val agentId: String,
    val toolId: String,
    val isAllowed: Boolean = false,
    val requireConfirmation: Boolean = true,
    val updatedAt: Long = nowMillis(),
)

@Entity(tableName = "tool_definitions")
data class ToolDefinitionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val source: String = "BUILT_IN", // BUILT_IN, MCP
    val mcpServerId: String? = null,
    val inputSchemaJson: String = "{}",
    val riskLevel: String = "LOW", // LOW, MEDIUM, HIGH
    val isEnabled: Boolean = true,
    val requiresConfirmation: Boolean = false,
    val updatedAt: Long = nowMillis(),
)

@Entity(tableName = "mcp_servers")
data class MCPServerEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val endpointUrl: String,
    val transport: String = "HTTP_JSON_RPC", // HTTP_JSON_RPC, SSE
    val isEnabled: Boolean = true,
    val status: String = "DISCONNECTED", // DISCONNECTED, CONNECTED, ERROR
    val credentialRefId: String? = null,
    val lastError: String? = null,
    val discoveredToolCount: Int = 0,
    val lastConnectedAt: Long? = null,
    val createdAt: Long = nowMillis(),
)

@Entity(tableName = "tool_executions", indices = [Index("executedAt")])
data class ToolExecutionEntity(
    @PrimaryKey val id: String = newId(),
    val toolId: String,
    val toolName: String,
    val agentId: String? = null,
    val inputSummary: String,
    val outputSummary: String,
    val status: String, // SUCCEEDED, FAILED, DENIED, CANCELLED, WAITING_FOR_CONFIRMATION
    val durationMs: Long = 0L,
    val executedAt: Long = nowMillis(),
)

@Entity(tableName = "workflows")
data class WorkflowEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val description: String = "",
    val triggerType: String = "MANUAL", // MANUAL, SCHEDULED
    val scheduleIntervalMinutes: Int? = null,
    val isEnabled: Boolean = true,
    val maxSteps: Int = 10,
    val timeoutSeconds: Int = 120,
    val maxRetries: Int = 1,
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = nowMillis(),
    val version: Int = 1,
)

@Entity(
    tableName = "workflow_steps",
    foreignKeys = [
        ForeignKey(
            entity = WorkflowEntity::class,
            parentColumns = ["id"],
            childColumns = ["workflowId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["workflowId", "orderIndex"])],
)
data class WorkflowStepEntity(
    @PrimaryKey val id: String = newId(),
    val workflowId: String,
    val orderIndex: Int,
    val name: String,
    val stepType: String, // MODEL, AGENT, RAG_RETRIEVE, TOOL, CONDITION
    val configJson: String = "{}",
    val conditionExpression: String? = null,
    val requireConfirmation: Boolean = false,
)

@Entity(
    tableName = "workflow_runs",
    foreignKeys = [
        ForeignKey(
            entity = WorkflowEntity::class,
            parentColumns = ["id"],
            childColumns = ["workflowId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("workflowId"), Index("startedAt")],
)
data class WorkflowRunEntity(
    @PrimaryKey val id: String = newId(),
    val workflowId: String,
    val workflowName: String,
    val status: String = "QUEUED", // QUEUED, RUNNING, WAITING_FOR_CONFIRMATION, SUCCEEDED, FAILED, CANCELLED
    val inputText: String = "",
    val finalOutput: String? = null,
    val errorMessage: String? = null,
    val startedAt: Long = nowMillis(),
    val finishedAt: Long? = null,
)

@Entity(
    tableName = "workflow_step_runs",
    foreignKeys = [
        ForeignKey(
            entity = WorkflowRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("runId")],
)
data class WorkflowStepRunEntity(
    @PrimaryKey val id: String = newId(),
    val runId: String,
    val stepId: String,
    val stepName: String,
    val status: String,
    val inputPreview: String = "",
    val outputPreview: String = "",
    val errorMessage: String? = null,
    val durationMs: Long = 0L,
    val executedAt: Long = nowMillis(),
)
