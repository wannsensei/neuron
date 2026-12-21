package com.example.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.core.common.newId
import com.example.core.common.nowMillis

@Entity(tableName = "usage_records", indices = [Index("timestamp")])
data class UsageRecordEntity(
    @PrimaryKey val id: String = newId(),
    val providerId: String?,
    val providerName: String,
    val modelId: String?,
    val modelName: String,
    val runtimeKind: String,
    val inputTokens: Int,
    val outputTokens: Int,
    val isEstimatedTokens: Boolean,
    val estimatedCostUsd: Double?,
    val pricingAsOf: String?,
    val latencyMs: Long,
    val timestamp: Long = nowMillis(),
)

@Entity(tableName = "request_logs", indices = [Index("timestamp")])
data class RequestLogEntity(
    @PrimaryKey val id: String = newId(),
    val category: String, // CHAT, TEST_CONN, DISCOVERY, EMBEDDING, SYNC, MCP, WORKFLOW, LOCAL_AI
    val providerName: String,
    val modelName: String? = null,
    val runtimeKind: String = "CLOUD_API",
    val status: String, // SUCCESS, FAILED, CANCELLED, UNSUPPORTED
    val httpCode: Int? = null,
    val latencyMs: Long = 0L,
    val errorCategory: String? = null,
    val redactedMessage: String,
    val timestamp: Long = nowMillis(),
)

@Entity(tableName = "runtime_diagnostics", indices = [Index("timestamp")])
data class RuntimeDiagnosticEntity(
    @PrimaryKey val id: String = newId(),
    val runtimeKind: String,
    val level: String, // INFO, WARN, ERROR
    val tag: String,
    val message: String,
    val timestamp: Long = nowMillis(),
)

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey val id: String = "default",
    val name: String,
    val description: String = "",
    val accentPreset: String = "TEAL",
    val themeMode: String = "SYSTEM",
    val density: String = "COMFORTABLE",
    val isActive: Boolean = true,
    val updatedAt: Long = nowMillis(),
)

@Entity(tableName = "workspace_modules")
data class WorkspaceModuleEntity(
    @PrimaryKey val moduleKey: String,
    val displayName: String,
    val isCore: Boolean = false,
    val isEnabled: Boolean = true,
    val dependsOnKey: String? = null,
    val navOrder: Int = 0,
    val updatedAt: Long = nowMillis(),
)

@Entity(tableName = "workspace_widgets")
data class WorkspaceWidgetEntity(
    @PrimaryKey val widgetKey: String,
    val isVisible: Boolean = true,
    val orderIndex: Int = 0,
)

@Entity(tableName = "user_settings")
data class UserSettingEntity(
    @PrimaryKey val key: String,
    val value: String,
    val updatedAt: Long = nowMillis(),
)

@Entity(tableName = "sync_profiles")
data class SyncProfileEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val adapterType: String, // WEBDAV, S3_COMPATIBLE, GOOGLE_DRIVE, SELF_HOSTED
    val endpointUrl: String,
    val usernameOrBucket: String = "",
    val region: String = "",
    val encryptClientSide: Boolean = true,
    val includeAttachments: Boolean = false,
    val includeLocalModels: Boolean = false,
    val includeCredentials: Boolean = false, // Always false by default
    val credentialRefId: String? = null,
    val isActive: Boolean = false,
    val status: String = "DISCONNECTED", // DISCONNECTED, CONNECTED, SYNCING, PAUSED, ERROR
    val lastCursor: String? = null,
    val lastSyncedAt: Long? = null,
    val lastError: String? = null,
    val createdAt: Long = nowMillis(),
)

@Entity(tableName = "sync_metadata", primaryKeys = ["entityType", "entityId"])
data class SyncMetadataEntity(
    val entityType: String,
    val entityId: String,
    val localVersion: Int,
    val remoteVersion: String? = null,
    val contentHash: String,
    val lastSyncedAt: Long? = null,
    val dirty: Boolean = true,
)

@Entity(tableName = "sync_conflicts")
data class SyncConflictEntity(
    @PrimaryKey val id: String = newId(),
    val entityType: String,
    val entityId: String,
    val entityTitle: String,
    val localVersion: Int,
    val remoteVersion: Int,
    val localPreview: String,
    val remotePreview: String,
    val status: String = "OPEN", // OPEN, RESOLVED_LOCAL, RESOLVED_REMOTE, RESOLVED_BOTH
    val createdAt: Long = nowMillis(),
)

@Entity(tableName = "backup_records", indices = [Index("createdAt")])
data class BackupRecordEntity(
    @PrimaryKey val id: String = newId(),
    val fileName: String,
    val filePath: String,
    val isEncrypted: Boolean,
    val sha256Checksum: String,
    val sizeBytes: Long,
    val itemSummary: String,
    val includedCredentials: Boolean = false,
    val createdAt: Long = nowMillis(),
)
