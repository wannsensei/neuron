package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        ProviderEntity::class,
        CredentialReferenceEntity::class,
        AIModelEntity::class,
        ModelCapabilityEntity::class,
        RuntimeSessionEntity::class,
        RoutingPolicyEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        MessagePartEntity::class,
        AttachmentEntity::class,
        MessageBranchEntity::class,
        KnowledgeBaseEntity::class,
        DocumentEntity::class,
        DocumentChunkEntity::class,
        EmbeddingIndexEntity::class,
        RetrievalRecordEntity::class,
        MemoryEntity::class,
        AgentEntity::class,
        AgentKnowledgeLinkEntity::class,
        AgentToolPermissionEntity::class,
        ToolDefinitionEntity::class,
        MCPServerEntity::class,
        ToolExecutionEntity::class,
        WorkflowEntity::class,
        WorkflowStepEntity::class,
        WorkflowRunEntity::class,
        WorkflowStepRunEntity::class,
        UsageRecordEntity::class,
        RequestLogEntity::class,
        RuntimeDiagnosticEntity::class,
        WorkspaceEntity::class,
        WorkspaceModuleEntity::class,
        WorkspaceWidgetEntity::class,
        UserSettingEntity::class,
        SyncProfileEntity::class,
        SyncMetadataEntity::class,
        SyncConflictEntity::class,
        BackupRecordEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class NeuronDatabase : RoomDatabase() {
    abstract fun providerDao(): ProviderDao
    abstract fun chatDao(): ChatDao
    abstract fun knowledgeDao(): KnowledgeDao
    abstract fun memoryDao(): MemoryDao
    abstract fun agentDao(): AgentDao
    abstract fun toolWorkflowDao(): ToolWorkflowDao
    abstract fun systemDao(): SystemDao

    companion object {
        @Volatile
        private var INSTANCE: NeuronDatabase? = null

        fun getInstance(context: Context): NeuronDatabase {
            val current = INSTANCE
            if (current != null && current.isOpen) return current
            return synchronized(this) {
                val again = INSTANCE
                if (again != null && again.isOpen) {
                    again
                } else {
                    buildDatabase(context.applicationContext).also { INSTANCE = it }
                }
            }
        }

        @androidx.annotation.VisibleForTesting
        fun resetInstanceForTesting() {
            synchronized(this) {
                val current = INSTANCE
                INSTANCE = null
                if (current != null && current.isOpen) {
                    runCatching { current.close() }
                }
            }
        }

        private fun buildDatabase(context: Context): NeuronDatabase {
            return Room.databaseBuilder(
                context,
                NeuronDatabase::class.java,
                "neuron_workspace.db",
            )
                .addCallback(object : Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        db.execSQL("PRAGMA foreign_keys = ON;")
                    }
                })
                .build()
        }

        /**
         * Seeds structural defaults ONLY (modules, default workspace, routing policy, built-in safe tools).
         * Never seeds fake conversations, fake models, fake API keys, or fake provider responses.
         */
        suspend fun ensureDefaultsSeeded(db: NeuronDatabase) {
            val systemDao = db.systemDao()
            if (systemDao.getAllModules().isEmpty()) {
                val modules = listOf(
                    WorkspaceModuleEntity("chat", "Chat Workspace", isCore = true, isEnabled = true, navOrder = 0),
                    WorkspaceModuleEntity("providers", "Providers & Models", isCore = true, isEnabled = true, navOrder = 1),
                    WorkspaceModuleEntity("settings", "Security & Settings", isCore = true, isEnabled = true, navOrder = 2),
                    WorkspaceModuleEntity("knowledge", "Knowledge & RAG", isCore = false, isEnabled = true, navOrder = 3),
                    WorkspaceModuleEntity("memory", "Memory Engine", isCore = false, isEnabled = true, navOrder = 4),
                    WorkspaceModuleEntity("agents", "Agent Studio", isCore = false, isEnabled = true, navOrder = 5),
                    WorkspaceModuleEntity("tools", "Tools & MCP", isCore = false, isEnabled = true, navOrder = 6),
                    WorkspaceModuleEntity("workflows", "Workflows", isCore = false, isEnabled = true, dependsOnKey = "agents", navOrder = 7),
                    WorkspaceModuleEntity("local_ai", "Local AI (GGUF)", isCore = false, isEnabled = true, navOrder = 8),
                    WorkspaceModuleEntity("sync", "Cloud Sync", isCore = false, isEnabled = true, navOrder = 9),
                    WorkspaceModuleEntity("backup", "Backup & Restore", isCore = false, isEnabled = true, navOrder = 10),
                    WorkspaceModuleEntity("observability", "Observability", isCore = false, isEnabled = true, navOrder = 11),
                )
                modules.forEach { systemDao.upsertModule(it) }
            }

            if (systemDao.getSetting("workspace_seeded") == null) {
                systemDao.upsertWorkspace(
                    WorkspaceEntity(
                        id = "default",
                        name = "Personal Workspace",
                        description = "Local-first default NEURON workspace",
                        accentPreset = "TEAL",
                        themeMode = "SYSTEM",
                        density = "COMFORTABLE",
                        isActive = true,
                    ),
                )
                db.providerDao().upsertRoutingPolicy(RoutingPolicyEntity())
                systemDao.upsertSetting(UserSettingEntity("theme_mode", "SYSTEM"))
                systemDao.upsertSetting(UserSettingEntity("accent_preset", "TEAL"))
                systemDao.upsertSetting(UserSettingEntity("density", "COMFORTABLE"))
                systemDao.upsertSetting(UserSettingEntity("privacy_mode", "STANDARD"))
                systemDao.upsertSetting(UserSettingEntity("onboarding_completed", "false"))
                systemDao.upsertSetting(UserSettingEntity("workspace_seeded", "true"))
            }

            val toolDao = db.toolWorkflowDao()
            if (toolDao.getAllTools().none { it.source == "BUILT_IN" }) {
                val builtInTools = listOf(
                    ToolDefinitionEntity(
                        id = "builtin_calculator",
                        name = "Expression Calculator",
                        description = "Safely evaluates basic arithmetic expressions (+, -, *, /, parentheses) locally.",
                        source = "BUILT_IN",
                        inputSchemaJson = """{"type":"object","properties":{"expression":{"type":"string"}},"required":["expression"]}""",
                        riskLevel = "LOW",
                        isEnabled = true,
                        requiresConfirmation = false,
                    ),
                    ToolDefinitionEntity(
                        id = "builtin_clock",
                        name = "Device Date & Time",
                        description = "Returns the current local device date, time, and timezone.",
                        source = "BUILT_IN",
                        inputSchemaJson = """{"type":"object","properties":{}}""",
                        riskLevel = "LOW",
                        isEnabled = true,
                        requiresConfirmation = false,
                    ),
                    ToolDefinitionEntity(
                        id = "builtin_text_stats",
                        name = "Text Inspector",
                        description = "Counts characters, words, lines, and estimated tokens for provided text.",
                        source = "BUILT_IN",
                        inputSchemaJson = """{"type":"object","properties":{"text":{"type":"string"}},"required":["text"]}""",
                        riskLevel = "LOW",
                        isEnabled = true,
                        requiresConfirmation = false,
                    ),
                    ToolDefinitionEntity(
                        id = "builtin_http_get",
                        name = "HTTPS Fetch (Read-Only)",
                        description = "Performs a guarded HTTPS GET request to an explicit external URL after user approval.",
                        source = "BUILT_IN",
                        inputSchemaJson = """{"type":"object","properties":{"url":{"type":"string"}},"required":["url"]}""",
                        riskLevel = "HIGH",
                        isEnabled = true,
                        requiresConfirmation = true,
                    ),
                )
                builtInTools.forEach { toolDao.upsertTool(it) }
            }
        }
    }
}
