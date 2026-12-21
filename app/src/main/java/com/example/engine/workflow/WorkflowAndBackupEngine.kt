package com.example.engine.workflow

import com.example.core.common.newId
import com.example.core.common.nowMillis
import com.example.core.database.AgentDao
import com.example.core.database.BackupRecordEntity
import com.example.core.database.ChatDao
import com.example.core.database.KnowledgeDao
import com.example.core.database.MemoryDao
import com.example.core.database.ProviderDao
import com.example.core.database.SystemDao
import com.example.core.database.ToolWorkflowDao
import com.example.core.database.WorkflowEntity
import com.example.core.database.WorkflowRunEntity
import com.example.core.database.WorkflowStepEntity
import com.example.core.database.WorkflowStepRunEntity
import com.example.core.domain.ChatRequest
import com.example.core.domain.ChatStreamEvent
import com.example.core.domain.ChatTurn
import com.example.core.domain.MessageRole
import com.example.core.domain.ProviderType
import com.example.core.security.CredentialVault
import com.example.core.security.CryptoBackupHelper
import com.example.engine.rag.RagRetriever
import com.example.engine.tool.ToolExecutor
import com.example.engine.tool.ToolRunResult
import com.example.integrations.providers.ProviderFactory
import com.example.integrations.sync.sha256Hex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Bounded workflow executor supporting sequential steps, conditional branches,
 * RAG retrieval, built-in tools, agent/model invocations, and step audit history.
 */
class WorkflowExecutor(
    private val toolWorkflowDao: ToolWorkflowDao,
    private val agentDao: AgentDao,
    private val providerDao: ProviderDao,
    private val credentialVault: CredentialVault,
    private val ragRetriever: RagRetriever,
    private val toolExecutor: ToolExecutor,
) {
    suspend fun execute(
        workflow: WorkflowEntity,
        inputText: String,
    ): WorkflowRunEntity {
        val runId = newId()
        val initialRun = WorkflowRunEntity(
            id = runId,
            workflowId = workflow.id,
            workflowName = workflow.name,
            status = "RUNNING",
            inputText = inputText,
            startedAt = nowMillis(),
        )
        toolWorkflowDao.upsertWorkflowRun(initialRun)

        val steps = toolWorkflowDao.getWorkflowSteps(workflow.id).take(workflow.maxSteps)
        if (steps.isEmpty()) {
            val done = initialRun.copy(
                status = "SUCCEEDED",
                finalOutput = inputText,
                finishedAt = nowMillis(),
            )
            toolWorkflowDao.upsertWorkflowRun(done)
            return done
        }

        var currentPayload = inputText
        return try {
            withTimeout(workflow.timeoutSeconds * 1000L) {
                for (step in steps) {
                    if (step.requireConfirmation) {
                        val paused = initialRun.copy(
                            status = "WAITING_FOR_CONFIRMATION",
                            finalOutput = "Paused before '${step.name}': explicit confirmation required.",
                        )
                        toolWorkflowDao.upsertWorkflowRun(paused)
                        toolWorkflowDao.insertStepRun(
                            WorkflowStepRunEntity(
                                runId = runId,
                                stepId = step.id,
                                stepName = step.name,
                                status = "WAITING_FOR_CONFIRMATION",
                                inputPreview = currentPayload.take(200),
                            ),
                        )
                        return@withTimeout paused
                    }

                    val stepStart = System.currentTimeMillis()
                    val stepResult = runStep(step, currentPayload)
                    val duration = System.currentTimeMillis() - stepStart
                    if (stepResult.isFailure) {
                        val errMsg = stepResult.exceptionOrNull()?.message ?: "Step failed"
                        toolWorkflowDao.insertStepRun(
                            WorkflowStepRunEntity(
                                runId = runId,
                                stepId = step.id,
                                stepName = step.name,
                                status = "FAILED",
                                inputPreview = currentPayload.take(200),
                                errorMessage = errMsg,
                                durationMs = duration,
                            ),
                        )
                        val failed = initialRun.copy(
                            status = "FAILED",
                            errorMessage = "${step.name}: $errMsg",
                            finishedAt = nowMillis(),
                        )
                        toolWorkflowDao.upsertWorkflowRun(failed)
                        return@withTimeout failed
                    }

                    val output = stepResult.getOrThrow()
                    toolWorkflowDao.insertStepRun(
                        WorkflowStepRunEntity(
                            runId = runId,
                            stepId = step.id,
                            stepName = step.name,
                            status = "SUCCEEDED",
                            inputPreview = currentPayload.take(200),
                            outputPreview = output.take(400),
                            durationMs = duration,
                        ),
                    )
                    if (step.stepType == "CONDITION" && output == "BRANCH_STOP") {
                        val stopped = initialRun.copy(
                            status = "SUCCEEDED",
                            finalOutput = "Condition not met at '${step.name}'. Workflow halted cleanly.",
                            finishedAt = nowMillis(),
                        )
                        toolWorkflowDao.upsertWorkflowRun(stopped)
                        return@withTimeout stopped
                    }
                    currentPayload = output
                }
                val done = initialRun.copy(
                    status = "SUCCEEDED",
                    finalOutput = currentPayload,
                    finishedAt = nowMillis(),
                )
                toolWorkflowDao.upsertWorkflowRun(done)
                done
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            val failed = initialRun.copy(
                status = "FAILED",
                errorMessage = "Workflow timed out after ${workflow.timeoutSeconds}s",
                finishedAt = nowMillis(),
            )
            toolWorkflowDao.upsertWorkflowRun(failed)
            failed
        } catch (e: kotlinx.coroutines.CancellationException) {
            val cancelled = initialRun.copy(
                status = "CANCELLED",
                errorMessage = "Workflow cancelled",
                finishedAt = nowMillis(),
            )
            toolWorkflowDao.upsertWorkflowRun(cancelled)
            throw e
        } catch (e: Exception) {
            val failed = initialRun.copy(
                status = "FAILED",
                errorMessage = e.message ?: "Workflow error",
                finishedAt = nowMillis(),
            )
            toolWorkflowDao.upsertWorkflowRun(failed)
            failed
        }
    }

    private suspend fun runStep(step: WorkflowStepEntity, input: String): Result<String> {
        val cfg = runCatching { JSONObject(step.configJson) }.getOrDefault(JSONObject())
        return when (step.stepType) {
            "CONDITION" -> {
                val needle = step.conditionExpression.orEmpty().ifBlank { cfg.optString("contains") }
                if (needle.isBlank() || input.contains(needle, ignoreCase = true)) {
                    Result.success(input)
                } else {
                    Result.success("BRANCH_STOP")
                }
            }
            "RAG_RETRIEVE" -> {
                val kbId = cfg.optString("knowledgeBaseId")
                if (kbId.isBlank()) return Result.failure(IllegalArgumentException("No knowledgeBaseId configured"))
                val hits = ragRetriever.retrieve(kbId, input, topK = cfg.optInt("topK", 3))
                Result.success(ragRetriever.formatContextBlock(hits).ifBlank { "No matching chunks found." })
            }
            "TOOL" -> {
                val toolId = cfg.optString("toolId", "builtin_text_stats")
                val tool = toolWorkflowDao.getAllTools().firstOrNull { it.id == toolId }
                    ?: return Result.failure(IllegalArgumentException("Tool '$toolId' not found"))
                val toolInput = cfg.optString("inputJson").takeIf { it.isNotBlank() }
                    ?: """{"text":${JSONObject.quote(input)}}"""
                when (val r = toolExecutor.execute(tool, toolInput)) {
                    is ToolRunResult.Success -> Result.success(r.output)
                    is ToolRunResult.Denied -> Result.failure(IllegalStateException(r.reason))
                    is ToolRunResult.Failure -> Result.failure(IllegalStateException(r.message))
                    is ToolRunResult.NeedsConfirmation -> Result.failure(IllegalStateException("Confirmation required: ${r.actionSummary}"))
                }
            }
            "MODEL", "AGENT" -> {
                val agent = cfg.optString("agentId").takeIf { it.isNotBlank() }?.let { agentDao.getAgentById(it) }
                val modelId = agent?.modelId ?: cfg.optString("modelId").takeIf { it.isNotBlank() }
                val model = providerDao.getAllModels().firstOrNull { it.id == modelId }
                    ?: return Result.failure(IllegalStateException("No model assigned to step '${step.name}'."))
                val provider = providerDao.getProviderById(model.providerId)
                    ?: return Result.failure(IllegalStateException("Provider missing for step '${step.name}'."))
                if (!provider.isEnabled) {
                    return Result.failure(IllegalStateException("Provider '${provider.name}' is disabled."))
                }
                val type = runCatching { ProviderType.valueOf(provider.type) }.getOrNull()
                    ?: return Result.failure(IllegalStateException("Unsupported provider type"))
                if (type == ProviderType.LOCAL_LLAMA_CPP) {
                    return Result.failure(IllegalStateException("Native llama.cpp library unavailable in this build."))
                }
                val credId = provider.credentialRefId
                val secret = if (credId != null) {
                    credentialVault.retrieve(credId)?.toString(Charsets.UTF_8)
                        ?: return Result.failure(IllegalStateException("Missing or unreadable credential for '${provider.name}'."))
                } else null
                val adapter = ProviderFactory.create(type, provider.baseUrl, secret)
                val promptPrefix = cfg.optString("promptPrefix")
                val fullPrompt = if (promptPrefix.isBlank()) input else "$promptPrefix\n\n$input"
                val builder = StringBuilder()
                var error: String? = null
                adapter.streamChat(
                    ChatRequest(
                        requestId = newId(),
                        modelId = model.externalId,
                        systemInstruction = agent?.systemInstructions,
                        messages = listOf(ChatTurn(MessageRole.USER, fullPrompt)),
                        temperature = agent?.temperature ?: 0.5,
                        maxTokens = agent?.maxTokens ?: 1024,
                        stream = false,
                    ),
                ).collect { ev ->
                    when (ev) {
                        is ChatStreamEvent.TextDelta -> builder.append(ev.delta)
                        is ChatStreamEvent.Failure -> error = ev.message
                        else -> Unit
                    }
                }
                if (error != null) Result.failure(IllegalStateException(error))
                else Result.success(builder.toString())
            }
            else -> Result.success(input)
        }
    }
}

data class BackupPreview(
    val conversationCount: Int,
    val messageCount: Int,
    val knowledgeBaseCount: Int,
    val memoryCount: Int,
    val agentCount: Int,
    val workflowCount: Int,
    val createdAt: Long,
    val sha256: String,
    val isEncrypted: Boolean,
)

/**
 * Standard (unencrypted JSON with explicit warning) and PBKDF2+AES-256-GCM encrypted backup engine.
 * Credentials are strictly excluded by default.
 */
class BackupEngine(
    private val backupsDir: File,
    private val chatDao: ChatDao,
    private val knowledgeDao: KnowledgeDao,
    private val memoryDao: MemoryDao,
    private val agentDao: AgentDao,
    private val toolWorkflowDao: ToolWorkflowDao,
    private val systemDao: SystemDao,
) {
    init {
        if (!backupsDir.exists()) backupsDir.mkdirs()
    }

    suspend fun exportBackup(password: CharArray? = null): Result<BackupRecordEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val conversations = chatDao.getAllConversations()
            val messages = chatDao.getAllMessages()
            val kbs = knowledgeDao.getAllKnowledgeBases()
            val memories = memoryDao.getAllMemories()
            val agents = agentDao.getAllAgents()
            val workflows = toolWorkflowDao.getAllWorkflows()

            val root = JSONObject().apply {
                put("format", "NEURON_BACKUP_V1")
                put("createdAt", nowMillis())
                put("credentialsIncluded", false)
                put("conversations", JSONArray(conversations.map { c ->
                    JSONObject()
                        .put("id", c.id).put("title", c.title)
                        .put("privacyMode", c.privacyMode)
                        .put("createdAt", c.createdAt).put("updatedAt", c.updatedAt)
                }))
                put("messages", JSONArray(messages.map { m ->
                    JSONObject()
                        .put("id", m.id).put("conversationId", m.conversationId)
                        .put("role", m.role).put("content", m.content)
                        .put("status", m.status).put("createdAt", m.createdAt)
                }))
                put("knowledgeBases", JSONArray(kbs.map { k ->
                    JSONObject().put("id", k.id).put("name", k.name).put("description", k.description)
                }))
                put("memories", JSONArray(memories.map { mem ->
                    JSONObject().put("id", mem.id).put("content", mem.content).put("scope", mem.scope).put("category", mem.category)
                }))
                put("agents", JSONArray(agents.map { a ->
                    JSONObject().put("id", a.id).put("name", a.name).put("description", a.description).put("systemInstructions", a.systemInstructions)
                }))
                put("workflows", JSONArray(workflows.map { w ->
                    JSONObject().put("id", w.id).put("name", w.name).put("description", w.description)
                }))
            }
            val plainBytes = root.toString(2).toByteArray(Charsets.UTF_8)
            val isEncrypted = password != null && password.isNotEmpty()
            val outBytes = if (password != null && password.isNotEmpty()) {
                CryptoBackupHelper.encryptArchive(plainBytes, password)
            } else {
                plainBytes
            }
            val ext = if (isEncrypted) "nbak.enc" else "nbak.json"
            val fileName = "neuron_backup_${nowMillis()}.$ext"
            val file = File(backupsDir, fileName)
            file.writeBytes(outBytes)
            val hash = sha256Hex(outBytes)
            val summary = "${conversations.size} chats, ${messages.size} msgs, ${kbs.size} KBs, ${memories.size} memories, ${agents.size} agents, ${workflows.size} workflows"
            val record = BackupRecordEntity(
                fileName = fileName,
                filePath = file.absolutePath,
                isEncrypted = isEncrypted,
                sha256Checksum = hash,
                sizeBytes = outBytes.size.toLong(),
                itemSummary = summary,
                includedCredentials = false,
            )
            systemDao.insertBackupRecord(record)
            record
        }
    }

    fun inspectArchive(bytes: ByteArray, password: CharArray? = null): Result<Pair<BackupPreview, JSONObject>> {
        return runCatching {
            val isEnc = bytes.size >= 6 && String(bytes.copyOfRange(0, 6), Charsets.UTF_8) == "NRNBK1"
            val plain = if (isEnc) {
                require(password != null && password.isNotEmpty()) { "Password required to decrypt backup archive." }
                CryptoBackupHelper.decryptArchive(bytes, password)
            } else {
                bytes
            }
            val root = JSONObject(String(plain, Charsets.UTF_8))
            require(root.optString("format") == "NEURON_BACKUP_V1") { "Unrecognized backup manifest format." }
            val preview = BackupPreview(
                conversationCount = root.optJSONArray("conversations")?.length() ?: 0,
                messageCount = root.optJSONArray("messages")?.length() ?: 0,
                knowledgeBaseCount = root.optJSONArray("knowledgeBases")?.length() ?: 0,
                memoryCount = root.optJSONArray("memories")?.length() ?: 0,
                agentCount = root.optJSONArray("agents")?.length() ?: 0,
                workflowCount = root.optJSONArray("workflows")?.length() ?: 0,
                createdAt = root.optLong("createdAt"),
                sha256 = sha256Hex(bytes),
                isEncrypted = isEnc,
            )
            preview to root
        }
    }

    suspend fun restoreFromJson(root: JSONObject): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            root.optJSONArray("memories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    memoryDao.upsertMemory(
                        com.example.core.database.MemoryEntity(
                            id = o.optString("id", newId()),
                            content = o.getString("content"),
                            scope = o.optString("scope", "GLOBAL"),
                            category = o.optString("category", "FACT"),
                        ),
                    )
                    count++
                }
            }
            root.optJSONArray("agents")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    agentDao.upsertAgent(
                        com.example.core.database.AgentEntity(
                            id = o.optString("id", newId()),
                            name = o.getString("name"),
                            description = o.optString("description"),
                            systemInstructions = o.optString("systemInstructions"),
                        ),
                    )
                    count++
                }
            }
            root.optJSONArray("knowledgeBases")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    knowledgeDao.upsertKnowledgeBase(
                        com.example.core.database.KnowledgeBaseEntity(
                            id = o.optString("id", newId()),
                            name = o.getString("name"),
                            description = o.optString("description"),
                        ),
                    )
                    count++
                }
            }
            root.optJSONArray("conversations")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    chatDao.upsertConversation(
                        com.example.core.database.ConversationEntity(
                            id = o.optString("id", newId()),
                            title = o.getString("title"),
                            privacyMode = o.optString("privacyMode", "STANDARD"),
                            createdAt = o.optLong("createdAt", nowMillis()),
                            updatedAt = o.optLong("updatedAt", nowMillis()),
                        ),
                    )
                    count++
                }
            }
            root.optJSONArray("messages")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    chatDao.upsertMessage(
                        com.example.core.database.MessageEntity(
                            id = o.optString("id", newId()),
                            conversationId = o.getString("conversationId"),
                            role = o.getString("role"),
                            content = o.getString("content"),
                            status = o.optString("status", "COMPLETED"),
                            createdAt = o.optLong("createdAt", nowMillis()),
                        ),
                    )
                    count++
                }
            }
            root.optJSONArray("workflows")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    toolWorkflowDao.upsertWorkflow(
                        WorkflowEntity(
                            id = o.optString("id", newId()),
                            name = o.getString("name"),
                            description = o.optString("description"),
                        ),
                    )
                    count++
                }
            }
            "Restored $count records (non-destructive upsert)."
        }
    }
}
