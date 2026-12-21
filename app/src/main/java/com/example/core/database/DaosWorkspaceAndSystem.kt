package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface KnowledgeDao {
    @Query("SELECT * FROM knowledge_bases WHERE deletedAt IS NULL ORDER BY updatedAt DESC")
    fun observeKnowledgeBases(): Flow<List<KnowledgeBaseEntity>>

    @Query("SELECT * FROM knowledge_bases WHERE deletedAt IS NULL")
    suspend fun getAllKnowledgeBases(): List<KnowledgeBaseEntity>

    @Query("SELECT * FROM knowledge_bases WHERE id = :id LIMIT 1")
    suspend fun getKnowledgeBaseById(id: String): KnowledgeBaseEntity?

    @Upsert
    suspend fun upsertKnowledgeBase(kb: KnowledgeBaseEntity)

    @Query("DELETE FROM knowledge_bases WHERE id = :id")
    suspend fun deleteKnowledgeBase(id: String)

    @Query("SELECT * FROM documents WHERE knowledgeBaseId = :kbId ORDER BY updatedAt DESC")
    fun observeDocuments(kbId: String): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    fun observeAllDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getDocumentById(id: String): DocumentEntity?

    @Upsert
    suspend fun upsertDocument(doc: DocumentEntity)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteDocument(id: String)

    @Query("SELECT * FROM document_chunks WHERE documentId = :docId ORDER BY chunkIndex ASC")
    suspend fun getChunksForDocument(docId: String): List<DocumentChunkEntity>

    @Query("SELECT * FROM document_chunks WHERE knowledgeBaseId = :kbId ORDER BY documentId, chunkIndex ASC")
    suspend fun getChunksForKnowledgeBase(kbId: String): List<DocumentChunkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<DocumentChunkEntity>)

    @Query("DELETE FROM document_chunks WHERE documentId = :docId")
    suspend fun deleteChunksForDocument(docId: String)

    @Query("SELECT * FROM retrieval_records ORDER BY createdAt DESC LIMIT 50")
    fun observeRetrievalRecords(): Flow<List<RetrievalRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRetrievalRecord(record: RetrievalRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmbeddingIndex(index: EmbeddingIndexEntity)

    @Query("SELECT * FROM embedding_indices WHERE knowledgeBaseId = :kbId LIMIT 1")
    suspend fun getEmbeddingIndex(kbId: String): EmbeddingIndexEntity?
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    fun observeMemories(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    suspend fun getAllMemories(): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE isEnabled = 1 ORDER BY updatedAt DESC")
    suspend fun getEnabledMemories(): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemory(memory: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteMemory(id: String)
}

@Dao
interface AgentDao {
    @Query("SELECT * FROM agents ORDER BY isArchived ASC, updatedAt DESC")
    fun observeAgents(): Flow<List<AgentEntity>>

    @Query("SELECT * FROM agents")
    suspend fun getAllAgents(): List<AgentEntity>

    @Query("SELECT * FROM agents WHERE id = :id LIMIT 1")
    suspend fun getAgentById(id: String): AgentEntity?

    @Upsert
    suspend fun upsertAgent(agent: AgentEntity)

    @Query("DELETE FROM agents WHERE id = :id")
    suspend fun deleteAgent(id: String)

    @Query("SELECT knowledgeBaseId FROM agent_knowledge_links WHERE agentId = :agentId")
    suspend fun getKnowledgeIdsForAgent(agentId: String): List<String>

    @Query("SELECT * FROM agent_knowledge_links")
    fun observeAllKnowledgeLinks(): Flow<List<AgentKnowledgeLinkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKnowledgeLink(link: AgentKnowledgeLinkEntity)

    @Query("DELETE FROM agent_knowledge_links WHERE agentId = :agentId")
    suspend fun clearKnowledgeLinks(agentId: String)

    @Query("SELECT * FROM agent_tool_permissions WHERE agentId = :agentId")
    suspend fun getToolPermissionsForAgent(agentId: String): List<AgentToolPermissionEntity>

    @Query("SELECT * FROM agent_tool_permissions")
    fun observeAllToolPermissions(): Flow<List<AgentToolPermissionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertToolPermission(permission: AgentToolPermissionEntity)

    @Query("DELETE FROM agent_tool_permissions WHERE agentId = :agentId")
    suspend fun clearToolPermissions(agentId: String)
}

@Dao
interface ToolWorkflowDao {
    @Query("SELECT * FROM tool_definitions ORDER BY source ASC, name ASC")
    fun observeTools(): Flow<List<ToolDefinitionEntity>>

    @Query("SELECT * FROM tool_definitions")
    suspend fun getAllTools(): List<ToolDefinitionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTool(tool: ToolDefinitionEntity)

    @Query("DELETE FROM tool_definitions WHERE mcpServerId = :serverId")
    suspend fun deleteToolsByMcpServer(serverId: String)

    @Query("SELECT * FROM mcp_servers ORDER BY createdAt DESC")
    fun observeMcpServers(): Flow<List<MCPServerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMcpServer(server: MCPServerEntity)

    @Query("DELETE FROM mcp_servers WHERE id = :id")
    suspend fun deleteMcpServer(id: String)

    @Query("SELECT * FROM tool_executions ORDER BY executedAt DESC LIMIT 100")
    fun observeToolExecutions(): Flow<List<ToolExecutionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertToolExecution(execution: ToolExecutionEntity)

    @Query("SELECT * FROM workflows ORDER BY updatedAt DESC")
    fun observeWorkflows(): Flow<List<WorkflowEntity>>

    @Query("SELECT * FROM workflows")
    suspend fun getAllWorkflows(): List<WorkflowEntity>

    @Query("SELECT * FROM workflows WHERE id = :id LIMIT 1")
    suspend fun getWorkflowById(id: String): WorkflowEntity?

    @Upsert
    suspend fun upsertWorkflow(workflow: WorkflowEntity)

    @Query("DELETE FROM workflows WHERE id = :id")
    suspend fun deleteWorkflow(id: String)

    @Query("SELECT * FROM workflow_steps WHERE workflowId = :workflowId ORDER BY orderIndex ASC")
    fun observeWorkflowSteps(workflowId: String): Flow<List<WorkflowStepEntity>>

    @Query("SELECT * FROM workflow_steps WHERE workflowId = :workflowId ORDER BY orderIndex ASC")
    suspend fun getWorkflowSteps(workflowId: String): List<WorkflowStepEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkflowStep(step: WorkflowStepEntity)

    @Query("DELETE FROM workflow_steps WHERE workflowId = :workflowId")
    suspend fun clearWorkflowSteps(workflowId: String)

    @Query("SELECT * FROM workflow_runs ORDER BY startedAt DESC LIMIT 100")
    fun observeWorkflowRuns(): Flow<List<WorkflowRunEntity>>

    @Query("SELECT * FROM workflow_runs WHERE id = :runId LIMIT 1")
    suspend fun getWorkflowRun(runId: String): WorkflowRunEntity?

    @Upsert
    suspend fun upsertWorkflowRun(run: WorkflowRunEntity)

    @Query("SELECT * FROM workflow_step_runs WHERE runId = :runId ORDER BY executedAt ASC")
    fun observeStepRuns(runId: String): Flow<List<WorkflowStepRunEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStepRun(stepRun: WorkflowStepRunEntity)
}

@Dao
interface SystemDao {
    @Query("SELECT * FROM usage_records ORDER BY timestamp DESC LIMIT 200")
    fun observeUsageRecords(): Flow<List<UsageRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsageRecord(record: UsageRecordEntity)

    @Query("SELECT * FROM request_logs ORDER BY timestamp DESC LIMIT 300")
    fun observeRequestLogs(): Flow<List<RequestLogEntity>>

    @Query("SELECT * FROM request_logs ORDER BY timestamp DESC LIMIT 300")
    suspend fun getRecentLogs(): List<RequestLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRequestLog(log: RequestLogEntity)

    @Query("DELETE FROM request_logs WHERE timestamp < :olderThan")
    suspend fun pruneLogsOlderThan(olderThan: Long)

    @Query("DELETE FROM request_logs")
    suspend fun clearAllLogs()

    @Query("SELECT * FROM runtime_diagnostics ORDER BY timestamp DESC LIMIT 200")
    fun observeDiagnostics(): Flow<List<RuntimeDiagnosticEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDiagnostic(diagnostic: RuntimeDiagnosticEntity)

    @Query("SELECT * FROM workspace_modules ORDER BY navOrder ASC")
    fun observeModules(): Flow<List<WorkspaceModuleEntity>>

    @Query("SELECT * FROM workspace_modules")
    suspend fun getAllModules(): List<WorkspaceModuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModule(module: WorkspaceModuleEntity)

    @Query("SELECT * FROM workspaces ORDER BY isActive DESC, name ASC")
    fun observeWorkspaces(): Flow<List<WorkspaceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkspace(workspace: WorkspaceEntity)

    @Query("SELECT * FROM user_settings")
    fun observeSettings(): Flow<List<UserSettingEntity>>

    @Query("SELECT value FROM user_settings WHERE key = :key LIMIT 1")
    suspend fun getSetting(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSetting(setting: UserSettingEntity)

    @Query("SELECT * FROM sync_profiles ORDER BY createdAt DESC")
    fun observeSyncProfiles(): Flow<List<SyncProfileEntity>>

    @Query("SELECT * FROM sync_profiles")
    suspend fun getAllSyncProfiles(): List<SyncProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncProfile(profile: SyncProfileEntity)

    @Query("DELETE FROM sync_profiles WHERE id = :id")
    suspend fun deleteSyncProfile(id: String)

    @Query("SELECT * FROM sync_conflicts ORDER BY createdAt DESC")
    fun observeSyncConflicts(): Flow<List<SyncConflictEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncConflict(conflict: SyncConflictEntity)

    @Query("SELECT * FROM backup_records ORDER BY createdAt DESC")
    fun observeBackupRecords(): Flow<List<BackupRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBackupRecord(record: BackupRecordEntity)

    @Query("DELETE FROM backup_records WHERE id = :id")
    suspend fun deleteBackupRecord(id: String)
}
