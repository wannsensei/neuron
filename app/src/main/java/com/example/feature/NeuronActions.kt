package com.example.feature

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.example.background.NeuronWorkScheduler
import com.example.core.common.newId
import com.example.core.common.nowMillis
import com.example.core.database.*
import com.example.core.domain.*
import com.example.core.security.SecretRedactor
import com.example.core.security.UrlValidator
import com.example.engine.rag.DocumentTextExtractor
import com.example.engine.rag.buildChunkEntities
import com.example.engine.tool.ToolRunResult
import com.example.integrations.llama.GgufInspector
import com.example.integrations.llama.LlamaNativeBridge
import com.example.integrations.mcp.McpHttpClient
import com.example.integrations.mcp.McpResult
import com.example.integrations.providers.ProviderFactory
import com.example.integrations.sync.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

// --- Provider Hub & Model Manager ---

fun NeuronViewModel.saveProvider(
    existingId: String? = null,
    name: String,
    type: ProviderType,
    baseUrl: String,
    apiKey: String?,
    allowLocalHttp: Boolean,
) = getDeps().let { d ->
    d.scope.launch {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            d.notify("Profile name cannot be empty.")
            return@launch
        }
        val validUrl = UrlValidator.validateEndpoint(baseUrl, allowHttpLocalhost = allowLocalHttp)
        if (validUrl.isFailure) {
            d.notify(validUrl.exceptionOrNull()?.message ?: "Invalid endpoint URL")
            return@launch
        }
        val cleanedKey = apiKey?.trim()?.takeIf { it.isNotEmpty() }
        runCatching {
            val providerId = existingId ?: newId()
            val existing = existingId?.let { d.providerDao.getProviderById(it) }
            val existingRefId = existing?.credentialRefId
            val newRefId = if (cleanedKey != null) existingRefId ?: "cred_${newId()}" else existingRefId

            // Store encrypted secret first so we never write a dangling credentialRefId.
            if (cleanedKey != null && newRefId != null) {
                d.container.credentialVault.store(newRefId, cleanedKey.toByteArray(Charsets.UTF_8))
            }

            d.container.database.withTransaction {
                // Upsert parent ProviderEntity BEFORE child CredentialReferenceEntity (FK constraint).
                d.providerDao.upsertProvider(
                    ProviderEntity(
                        id = providerId,
                        name = trimmedName,
                        type = type.name,
                        baseUrl = validUrl.getOrThrow(),
                        isEnabled = existing?.isEnabled ?: true,
                        isCustom = type == ProviderType.CUSTOM,
                        allowLocalHttp = allowLocalHttp,
                        status = existing?.status ?: "UNVERIFIED",
                        credentialRefId = newRefId,
                        createdAt = existing?.createdAt ?: nowMillis(),
                        updatedAt = nowMillis(),
                        version = (existing?.version ?: 0) + 1,
                    ),
                )

                if (cleanedKey != null && newRefId != null) {
                    val masked = if (cleanedKey.length >= 8) "${cleanedKey.take(3)}...${cleanedKey.takeLast(4)}" else "••••"
                    d.providerDao.upsertCredentialRef(
                        CredentialReferenceEntity(
                            id = newRefId,
                            providerId = providerId,
                            label = "$trimmedName Key",
                            maskedHint = masked,
                        ),
                    )
                }
            }
            d.notify("Provider '$trimmedName' saved securely.")
        }.onFailure { err ->
            d.notify("Failed to save provider: ${SecretRedactor.redact(err.message ?: err.javaClass.simpleName, listOfNotNull(cleanedKey))}")
        }
    }
}

fun NeuronViewModel.deleteProvider(provider: ProviderEntity) = getDeps().let { d ->
    d.scope.launch {
        provider.credentialRefId?.let { d.container.credentialVault.delete(it) }
        d.providerDao.deleteProvider(provider.id)
        d.notify("Removed provider '${provider.name}' and deleted encrypted credential.")
    }
}

fun NeuronViewModel.toggleProviderEnabled(provider: ProviderEntity) = getDeps().let { d ->
    d.scope.launch {
        d.providerDao.upsertProvider(
            provider.copy(
                isEnabled = !provider.isEnabled,
                status = if (provider.isEnabled) "DISABLED" else "UNVERIFIED",
                updatedAt = nowMillis(),
            ),
        )
    }
}

fun NeuronViewModel.testProviderConnection(provider: ProviderEntity) = getDeps().let { d ->
    d.scope.launch {
        val type = runCatching { ProviderType.valueOf(provider.type) }.getOrNull() ?: return@launch
        if (type == ProviderType.LOCAL_LLAMA_CPP) {
            d.notify(if (LlamaNativeBridge.isNativeLibraryLoaded) "Native llama.cpp bridge ready." else "Native library not compiled in this APK.")
            return@launch
        }
        d.busyOperation.value = "Testing ${provider.name}..."
        try {
            val secret = provider.credentialRefId?.let {
                runCatching { d.container.credentialVault.retrieve(it)?.toString(Charsets.UTF_8) }.getOrNull()
            }
            if (provider.credentialRefId != null && secret == null) {
                d.notify("Stored API key could not be decrypted. Edit '${provider.name}' to re-enter your key.")
                return@launch
            }
            val result = ProviderFactory.create(type, provider.baseUrl, secret).testConnection()
            d.providerDao.upsertProvider(
                provider.copy(
                    status = if (result.success) "CONNECTED" else "FAILED",
                    lastStatusMessage = result.message,
                    lastCheckedAt = nowMillis(),
                ),
            )
            d.logRequest("TEST_CONN", provider.name, null, "CLOUD_API", if (result.success) "SUCCESS" else "FAILED", result.httpCode, result.latencyMs, if (result.success) null else "CONNECTION_ERROR", SecretRedactor.redact(result.message, listOfNotNull(secret)))
            d.notify("${provider.name}: ${result.message} (${result.latencyMs}ms)")
        } catch (e: Exception) {
            d.notify("Test failed: ${SecretRedactor.redact(e.message ?: "Unexpected error")}")
        } finally {
            d.busyOperation.value = null
        }
    }
}

fun NeuronViewModel.discoverModels(provider: ProviderEntity) = getDeps().let { d ->
    d.scope.launch {
        val type = runCatching { ProviderType.valueOf(provider.type) }.getOrNull() ?: return@launch
        if (type == ProviderType.LOCAL_LLAMA_CPP) return@launch
        d.busyOperation.value = "Discovering models on ${provider.name}..."
        try {
            val secret = provider.credentialRefId?.let {
                runCatching { d.container.credentialVault.retrieve(it)?.toString(Charsets.UTF_8) }.getOrNull()
            }
            if (provider.credentialRefId != null && secret == null) {
                d.notify("Stored API key could not be decrypted. Edit '${provider.name}' to re-enter your key.")
                return@launch
            }
            when (val res = ProviderFactory.create(type, provider.baseUrl, secret).listModels()) {
            is ModelDiscoveryResult.Success -> {
                val entities = res.models.map { m ->
                    val existing = d.providerDao.getModelByExternalId(provider.id, m.externalId)
                    AIModelEntity(
                        id = existing?.id ?: newId(),
                        providerId = provider.id,
                        externalId = m.externalId,
                        displayName = m.displayName,
                        runtimeKind = "CLOUD_API",
                        verificationStatus = m.verificationStatus.name,
                        isDefaultChat = existing?.isDefaultChat ?: false,
                        contextWindowTokens = m.capabilities.contextWindowTokens,
                        supportsText = m.capabilities.textGeneration.name,
                        supportsStreaming = m.capabilities.streaming.name,
                        supportsVision = m.capabilities.vision.name,
                        supportsTools = m.capabilities.toolCalling.name,
                        supportsStructuredOutput = m.capabilities.structuredOutput.name,
                        supportsEmbeddings = m.capabilities.embeddings.name,
                        supportsAudioInput = m.capabilities.audioInput.name,
                        supportsAudioOutput = m.capabilities.audioOutput.name,
                    )
                }
                d.providerDao.upsertModels(entities)
                d.logRequest("DISCOVERY", provider.name, null, "CLOUD_API", "SUCCESS", 200, 0L, null, "Discovered ${entities.size} models.")
                d.notify("Discovered ${entities.size} models from ${provider.name}.")
            }
            is ModelDiscoveryResult.Unsupported -> d.notify(res.reason)
            is ModelDiscoveryResult.Failure -> {
                val safeMsg = SecretRedactor.redact(res.message, listOfNotNull(secret))
                d.logRequest("DISCOVERY", provider.name, null, "CLOUD_API", "FAILED", res.httpCode, 0L, "DISCOVERY_ERROR", safeMsg)
                d.notify("Discovery failed: $safeMsg")
            }
        }
        } catch (e: Exception) {
            d.notify("Discovery failed: ${SecretRedactor.redact(e.message ?: "Unexpected error")}")
        } finally {
            d.busyOperation.value = null
        }
    }
}

fun NeuronViewModel.registerManualModel(
    providerId: String,
    externalId: String,
    displayName: String,
    supportsVision: Boolean,
    supportsTools: Boolean,
    supportsEmbeddings: Boolean,
    contextTokens: Int?,
) = getDeps().let { d ->
    d.scope.launch {
        d.providerDao.upsertModel(
            AIModelEntity(
                providerId = providerId,
                externalId = externalId.trim(),
                displayName = displayName.trim().ifBlank { externalId.trim() },
                runtimeKind = "CLOUD_API",
                verificationStatus = ModelVerificationStatus.CATALOG_KNOWN.name,
                contextWindowTokens = contextTokens,
                supportsText = if (supportsEmbeddings) "UNKNOWN" else "SUPPORTED",
                supportsStreaming = "UNKNOWN",
                supportsVision = if (supportsVision) "SUPPORTED" else "UNKNOWN",
                supportsTools = if (supportsTools) "SUPPORTED" else "UNKNOWN",
                supportsEmbeddings = if (supportsEmbeddings) "SUPPORTED" else "UNKNOWN",
            ),
        )
        d.notify("Registered model '$externalId' (manual / unverified).")
    }
}

fun NeuronViewModel.setDefaultChatModel(model: AIModelEntity) = getDeps().let { d ->
    d.scope.launch {
        d.container.database.withTransaction {
            val currentPolicy = d.providerDao.getRoutingPolicy() ?: RoutingPolicyEntity()
            d.providerDao.upsertRoutingPolicy(currentPolicy.copy(defaultChatModelId = model.id, updatedAt = nowMillis()))
            d.providerDao.getAllModels().forEach {
                if (it.isDefaultChat != (it.id == model.id)) {
                    d.providerDao.upsertModel(it.copy(isDefaultChat = it.id == model.id))
                }
            }
        }
        d.notify("Default model set to ${model.displayName}.")
    }
}

fun NeuronViewModel.deleteModel(modelId: String) = getDeps().let { d ->
    d.scope.launch {
        d.providerDao.deleteModel(modelId)
        d.notify("Model removed.")
    }
}

// --- Local AI (GGUF) ---

fun NeuronViewModel.importGgufModel(context: Context, uri: Uri) = getDeps().let { d ->
    d.scope.launch(Dispatchers.IO) {
        d.busyOperation.value = "Inspecting GGUF header..."
        runCatching {
            val fileName = NeuronViewModel.queryFileName(context, uri) ?: "local_model.gguf"
            val dest = File(d.container.localModelsDir, fileName.replace(Regex("[^A-Za-z0-9._-]"), "_"))
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { out -> input.copyTo(out) }
            } ?: error("Cannot open selected file")

            val snap = com.example.integrations.llama.DeviceResourceInspector.capture(context)
            val meta = GgufInspector.inspect(dest, snap.availableRamMb)
            if (!meta.isValidGguf) {
                dest.delete()
                error(meta.error ?: "Not a valid GGUF file")
            }

            var localProvider = d.providerDao.getAllProviders().firstOrNull { it.type == ProviderType.LOCAL_LLAMA_CPP.name }
            if (localProvider == null) {
                localProvider = ProviderEntity(
                    id = "local_llama_cpp",
                    name = "Local AI (llama.cpp)",
                    type = ProviderType.LOCAL_LLAMA_CPP.name,
                    baseUrl = "local://llama.cpp",
                    status = if (LlamaNativeBridge.isNativeLibraryLoaded) "CONNECTED" else "UNVERIFIED",
                    lastStatusMessage = if (LlamaNativeBridge.isNativeLibraryLoaded) "Native bridge ready" else "Native libneuron_llama.so not compiled in this APK",
                )
                d.providerDao.upsertProvider(localProvider)
            }

            d.providerDao.upsertModel(
                AIModelEntity(
                    providerId = localProvider.id,
                    externalId = dest.name,
                    displayName = meta.modelName.ifBlank { dest.nameWithoutExtension },
                    runtimeKind = "LOCAL_GGUF",
                    verificationStatus = if (meta.warnings.isEmpty()) "ACCESSIBLE" else "CATALOG_KNOWN",
                    contextWindowTokens = meta.contextLength ?: 2048,
                    localFilePath = dest.absolutePath,
                    localFileSizeBytes = meta.fileSizeBytes,
                    localQuantization = meta.quantizationGuess,
                    localArchitecture = meta.architecture,
                    supportsStreaming = "SUPPORTED",
                    supportsVision = "UNSUPPORTED",
                    supportsAudioInput = "UNSUPPORTED",
                    supportsEmbeddings = "UNKNOWN",
                ),
            )
            d.systemDao.insertDiagnostic(
                RuntimeDiagnosticEntity(
                    runtimeKind = "LOCAL_GGUF",
                    level = if (meta.warnings.isEmpty()) "INFO" else "WARN",
                    tag = "GGUF_IMPORT",
                    message = "Imported ${meta.modelName} (v${meta.formatVersion}, arch=${meta.architecture}, quant=${meta.quantizationGuess}, warnings=${meta.warnings.joinToString("; ")})",
                ),
            )
            d.notify("Imported GGUF '${meta.modelName}' (${meta.architecture} / ${meta.quantizationGuess}).")
        }.onFailure {
            d.notify("GGUF import failed: ${SecretRedactor.redact(it.message ?: "Unexpected error")}")
        }
        d.busyOperation.value = null
    }
}

fun NeuronViewModel.loadLocalModel(model: AIModelEntity) = getDeps().let { d ->
    d.scope.launch {
        d.busyOperation.value = "Loading ${model.displayName}..."
        val res = d.container.localLlamaRuntime.loadModel(
            path = model.localFilePath.orEmpty(),
            contextLength = model.contextWindowTokens ?: 2048,
            threads = 4,
        )
        res.onSuccess {
            d.loadedLocalModelId.value = model.id
            d.notify("Loaded '${model.displayName}' into llama.cpp.")
        }.onFailure {
            d.systemDao.insertDiagnostic(
                RuntimeDiagnosticEntity(
                    runtimeKind = "LOCAL_GGUF",
                    level = "WARN",
                    tag = "LOCAL_LOAD",
                    message = it.message ?: "Load failed",
                ),
            )
            d.notify(it.message ?: "Unable to load local model.")
        }
        d.busyOperation.value = null
    }
}

fun NeuronViewModel.unloadLocalModel() = getDeps().let { d ->
    d.scope.launch {
        d.container.localLlamaRuntime.release()
        d.loadedLocalModelId.value = null
        d.notify("Local model unloaded from memory.")
    }
}

// --- Knowledge Base & RAG ---

fun NeuronViewModel.createKnowledgeBase(name: String, description: String, chunkSize: Int = 800, overlap: Int = 120) = getDeps().let { d ->
    d.scope.launch {
        val kb = KnowledgeBaseEntity(
            name = name.trim(),
            description = description.trim(),
            chunkSizeChars = chunkSize.coerceIn(200, 3000),
            chunkOverlapChars = overlap.coerceIn(0, 400),
        )
        d.knowledgeDao.upsertKnowledgeBase(kb)
        d.notify("Created knowledge base '${kb.name}'.")
    }
}

fun NeuronViewModel.deleteKnowledgeBase(kb: KnowledgeBaseEntity) = getDeps().let { d ->
    d.scope.launch {
        d.container.vectorStore.clearCollection(kb.id)
        d.knowledgeDao.deleteKnowledgeBase(kb.id)
        d.notify("Deleted '${kb.name}' and cleared vector index.")
    }
}

fun NeuronViewModel.importDocumentToKb(context: Context, kb: KnowledgeBaseEntity, uri: Uri) = getDeps().let { d ->
    d.scope.launch(Dispatchers.IO) {
        d.busyOperation.value = "Extracting & indexing document..."
        val docId = newId()
        runCatching {
            val fileName = NeuronViewModel.queryFileName(context, uri) ?: "document.txt"
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val bytes = NeuronViewModel.readUriBytesBounded(context, uri, maxBytes = 24L * 1024L * 1024L)
                ?: error("Cannot read file")
            val hash = sha256Hex(bytes)
            val savedFile = File(d.container.documentsDir, "${docId}_${fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
            savedFile.writeBytes(bytes)

            var doc = DocumentEntity(
                id = docId,
                knowledgeBaseId = kb.id,
                title = fileName.substringBeforeLast('.'),
                fileName = fileName,
                mimeType = mime,
                sizeBytes = bytes.size.toLong(),
                contentHash = hash,
                storagePath = savedFile.absolutePath,
                status = "EXTRACTING",
                progressPercent = 25,
            )
            d.knowledgeDao.upsertDocument(doc)

            val extracted = DocumentTextExtractor.extract(fileName, mime, bytes)
            if (extracted.text.isBlank()) {
                d.knowledgeDao.upsertDocument(doc.copy(status = "FAILED", progressPercent = 0, errorMessage = extracted.warning ?: "No readable text extracted"))
                d.notify(extracted.warning ?: "No readable text found.")
                return@launch
            }

            doc = doc.copy(status = "INDEXING", progressPercent = 60, pageCount = extracted.pageCount)
            d.knowledgeDao.upsertDocument(doc)

            val chunks = buildChunkEntities(kb.id, docId, extracted.text, kb.chunkSizeChars, kb.chunkOverlapChars)
            d.container.database.withTransaction {
                d.knowledgeDao.insertChunks(chunks)
                d.knowledgeDao.upsertDocument(doc.copy(status = "READY", progressPercent = 100, chunkCount = chunks.size, updatedAt = nowMillis()))
            }
            d.notify("Indexed '$fileName' (${chunks.size} chunks).")
        }.onFailure {
            d.notify("Document import failed: ${SecretRedactor.redact(it.message ?: "Unexpected error")}")
        }
        d.busyOperation.value = null
    }
}

fun NeuronViewModel.deleteDocument(doc: DocumentEntity) = getDeps().let { d ->
    d.scope.launch(Dispatchers.IO) {
        d.container.vectorStore.deleteByDocument(doc.knowledgeBaseId, doc.id)
        d.knowledgeDao.deleteChunksForDocument(doc.id)
        d.knowledgeDao.deleteDocument(doc.id)
        runCatching { File(doc.storagePath).delete() }
        d.notify("Removed '${doc.fileName}' and its indexed chunks.")
    }
}

fun NeuronViewModel.runRetrievalInspection(kbId: String, query: String) = getDeps().let { d ->
    d.scope.launch {
        if (query.isBlank()) return@launch
        val hits = d.container.ragRetriever.retrieve(kbId, query.trim(), topK = 6)
        d.retrievalResults.value = hits
        d.notify("Retrieved ${hits.size} matching chunk(s).")
    }
}

// --- Memory ---

fun NeuronViewModel.saveMemory(existingId: String? = null, content: String, scope: String, category: String) = getDeps().let { d ->
    d.scope.launch {
        val warn = SecretRedactor.containsPotentialSecret(content)
        d.memoryDao.upsertMemory(
            MemoryEntity(
                id = existingId ?: newId(),
                content = content.trim(),
                scope = scope,
                category = category,
                isEnabled = true,
                containsWarning = warn,
                updatedAt = nowMillis(),
            ),
        )
        d.notify(if (warn) "Saved with warning: text appears to contain a secret key/password." else "Memory saved.")
    }
}

fun NeuronViewModel.toggleMemory(mem: MemoryEntity) = getDeps().let { d ->
    d.scope.launch { d.memoryDao.upsertMemory(mem.copy(isEnabled = !mem.isEnabled, updatedAt = nowMillis())) }
}

fun NeuronViewModel.deleteMemory(id: String) = getDeps().let { d ->
    d.scope.launch { d.memoryDao.deleteMemory(id) }
}

// --- Agents ---

fun NeuronViewModel.saveAgent(
    existingId: String? = null,
    name: String,
    description: String,
    instructions: String,
    modelId: String?,
    knowledgeIds: Set<String>,
    allowedToolIds: Set<String>,
    memoryScope: String,
    useMemory: Boolean,
) = getDeps().let { d ->
    d.scope.launch {
        val id = existingId ?: newId()
        d.container.database.withTransaction {
            d.agentDao.upsertAgent(
                AgentEntity(
                    id = id,
                    name = name.trim(),
                    description = description.trim(),
                    systemInstructions = instructions.trim(),
                    modelId = modelId,
                    memoryScope = memoryScope,
                    useMemory = useMemory,
                    updatedAt = nowMillis(),
                ),
            )
            d.agentDao.clearKnowledgeLinks(id)
            knowledgeIds.forEach { d.agentDao.upsertKnowledgeLink(AgentKnowledgeLinkEntity(id, it)) }
            d.agentDao.clearToolPermissions(id)
            allowedToolIds.forEach {
                d.agentDao.upsertToolPermission(AgentToolPermissionEntity(id, it, isAllowed = true, requireConfirmation = true))
            }
        }
        d.notify("Agent '$name' saved.")
    }
}

fun NeuronViewModel.duplicateAgent(agent: AgentEntity) = getDeps().let { d ->
    d.scope.launch {
        val copyId = newId()
        d.agentDao.upsertAgent(agent.copy(id = copyId, name = "${agent.name} (Copy)", createdAt = nowMillis(), updatedAt = nowMillis()))
        d.notify("Duplicated '${agent.name}'.")
    }
}

fun NeuronViewModel.deleteAgent(id: String) = getDeps().let { d ->
    d.scope.launch { d.agentDao.deleteAgent(id); d.notify("Agent deleted.") }
}

// --- Tools & MCP ---

fun NeuronViewModel.toggleToolEnabled(tool: ToolDefinitionEntity) = getDeps().let { d ->
    d.scope.launch { d.toolDao.upsertTool(tool.copy(isEnabled = !tool.isEnabled)) }
}

fun NeuronViewModel.invokeTool(tool: ToolDefinitionEntity, inputJson: String, confirmed: Boolean = false) = getDeps().let { d ->
    d.scope.launch {
        val enabled = d.systemDao.getAllModules().firstOrNull { it.moduleKey == "tools" }?.isEnabled ?: true
        when (val r = d.container.toolExecutor.execute(tool, inputJson, toolsModuleEnabled = enabled, userConfirmed = confirmed)) {
            is ToolRunResult.Success -> d.notify("Tool succeeded (${r.durationMs}ms): ${r.output.lines().drop(1).dropLast(1).joinToString(" ").take(120)}")
            is ToolRunResult.NeedsConfirmation -> d.pendingToolConfirmation.value = PendingToolConfirmation(tool, inputJson, r.actionSummary)
            is ToolRunResult.Denied -> d.notify("Denied: ${r.reason}")
            is ToolRunResult.Failure -> d.notify("Failed: ${r.message}")
        }
    }
}

fun NeuronViewModel.dismissToolConfirmation() = getDeps().pendingToolConfirmation.let { it.value = null }

fun NeuronViewModel.addMcpServer(name: String, endpointUrl: String, bearerToken: String?) = getDeps().let { d ->
    d.scope.launch {
        val valid = UrlValidator.validateEndpoint(endpointUrl, allowHttpLocalhost = true)
        if (valid.isFailure) {
            d.notify(valid.exceptionOrNull()?.message ?: "Invalid MCP endpoint")
            return@launch
        }
        runCatching {
            val id = newId()
            var refId: String? = null
            if (!bearerToken.isNullOrBlank()) {
                refId = "mcp_${newId()}"
                d.container.credentialVault.store(refId, bearerToken.trim().toByteArray(Charsets.UTF_8))
            }
            d.toolDao.upsertMcpServer(MCPServerEntity(id = id, name = name.trim(), endpointUrl = valid.getOrThrow(), credentialRefId = refId))
            d.notify("MCP server '$name' added.")
        }.onFailure { err ->
            d.notify("Failed to add MCP server: ${SecretRedactor.redact(err.message ?: err.javaClass.simpleName)}")
        }
    }
}

fun NeuronViewModel.connectAndDiscoverMcp(server: MCPServerEntity) = getDeps().let { d ->
    d.scope.launch {
        d.busyOperation.value = "Connecting to ${server.name}..."
        try {
            val token = server.credentialRefId?.let {
                runCatching { d.container.credentialVault.retrieve(it)?.toString(Charsets.UTF_8) }.getOrNull()
            }
            val client = McpHttpClient(server.endpointUrl, token)
            when (val init = client.initialize()) {
                is McpResult.Success -> {
                    when (val toolsRes = client.listTools()) {
                        is McpResult.Success -> {
                            d.container.database.withTransaction {
                                d.toolDao.deleteToolsByMcpServer(server.id)
                                toolsRes.data.forEach { t ->
                                    d.toolDao.upsertTool(
                                        ToolDefinitionEntity(
                                            id = "mcp_${server.id}_${t.name}",
                                            name = t.name,
                                            description = t.description,
                                            source = "MCP",
                                            mcpServerId = server.id,
                                            inputSchemaJson = t.inputSchemaJson,
                                            riskLevel = "MEDIUM",
                                            requiresConfirmation = true,
                                        ),
                                    )
                                }
                                d.toolDao.upsertMcpServer(
                                    server.copy(status = "CONNECTED", discoveredToolCount = toolsRes.data.size, lastConnectedAt = nowMillis(), lastError = null),
                                )
                            }
                            d.notify("Connected to ${init.data}. Discovered ${toolsRes.data.size} tools.")
                        }
                        is McpResult.Failure -> {
                            d.toolDao.upsertMcpServer(server.copy(status = "ERROR", lastError = toolsRes.message))
                            d.notify("MCP tools/list failed: ${toolsRes.message}")
                        }
                    }
                }
                is McpResult.Failure -> {
                    d.toolDao.upsertMcpServer(server.copy(status = "ERROR", lastError = init.message))
                    d.notify("MCP connect failed: ${init.message}")
                }
            }
        } catch (e: Exception) {
            d.notify("MCP error: ${SecretRedactor.redact(e.message ?: "Unexpected error")}")
        } finally {
            d.busyOperation.value = null
        }
    }
}

fun NeuronViewModel.deleteMcpServer(server: MCPServerEntity) = getDeps().let { d ->
    d.scope.launch {
        server.credentialRefId?.let { d.container.credentialVault.delete(it) }
        d.toolDao.deleteToolsByMcpServer(server.id)
        d.toolDao.deleteMcpServer(server.id)
        d.notify("Removed MCP server '${server.name}'.")
    }
}

// --- Workflows ---

fun NeuronViewModel.createWorkflow(
    name: String,
    description: String,
    steps: List<WorkflowStepEntity>,
    scheduleMinutes: Int? = null,
) = getDeps().let { d ->
    d.scope.launch {
        val wfId = newId()
        val wf = WorkflowEntity(
            id = wfId,
            name = name.trim(),
            description = description.trim(),
            triggerType = if (scheduleMinutes != null) "SCHEDULED" else "MANUAL",
            scheduleIntervalMinutes = scheduleMinutes,
        )
        d.container.database.withTransaction {
            d.toolDao.upsertWorkflow(wf)
            steps.forEachIndexed { idx, s ->
                d.toolDao.upsertWorkflowStep(s.copy(id = newId(), workflowId = wfId, orderIndex = idx))
            }
        }
        if (scheduleMinutes != null) {
            NeuronWorkScheduler.scheduleWorkflow(d.container.context, wfId, scheduleMinutes)
        }
        d.notify("Workflow '${wf.name}' saved (${steps.size} steps).")
    }
}

fun NeuronViewModel.runWorkflowNow(wf: WorkflowEntity, inputText: String) = getDeps().let { d ->
    d.scope.launch {
        d.busyOperation.value = "Running workflow '${wf.name}'..."
        try {
            val run = d.container.workflowExecutor.execute(wf, inputText)
            d.notify("Workflow '${wf.name}' finished with status: ${run.status}")
        } catch (e: Exception) {
            d.notify("Workflow failed: ${SecretRedactor.redact(e.message ?: "Unexpected error")}")
        } finally {
            d.busyOperation.value = null
        }
    }
}

suspend fun NeuronViewModel.loadWorkflowSteps(workflowId: String): List<WorkflowStepEntity> {
    return getDeps().toolDao.getWorkflowSteps(workflowId)
}

fun NeuronViewModel.updateWorkflow(
    existing: WorkflowEntity,
    name: String,
    description: String,
    steps: List<WorkflowStepEntity>,
    scheduleMinutes: Int? = null,
) = getDeps().let { d ->
    d.scope.launch {
        val updated = existing.copy(
            name = name.trim(),
            description = description.trim(),
            triggerType = if (scheduleMinutes != null) "SCHEDULED" else "MANUAL",
            scheduleIntervalMinutes = scheduleMinutes,
            updatedAt = nowMillis(),
        )
        d.container.database.withTransaction {
            d.toolDao.upsertWorkflow(updated)
            d.toolDao.clearWorkflowSteps(existing.id)
            steps.forEachIndexed { idx, s ->
                d.toolDao.upsertWorkflowStep(s.copy(id = newId(), workflowId = existing.id, orderIndex = idx))
            }
        }
        if (scheduleMinutes != null) {
            NeuronWorkScheduler.scheduleWorkflow(d.container.context, existing.id, scheduleMinutes)
        } else {
            NeuronWorkScheduler.cancelWorkflow(d.container.context, existing.id)
        }
        d.notify("Workflow '${updated.name}' updated (${steps.size} steps).")
    }
}

fun NeuronViewModel.duplicateWorkflow(wf: WorkflowEntity) = getDeps().let { d ->
    d.scope.launch {
        val srcSteps = d.toolDao.getWorkflowSteps(wf.id)
        val newWfId = newId()
        val copy = wf.copy(
            id = newWfId,
            name = "${wf.name} (Copy)",
            triggerType = "MANUAL",
            scheduleIntervalMinutes = null,
            createdAt = nowMillis(),
            updatedAt = nowMillis(),
        )
        d.container.database.withTransaction {
            d.toolDao.upsertWorkflow(copy)
            srcSteps.forEachIndexed { idx, s ->
                d.toolDao.upsertWorkflowStep(s.copy(id = newId(), workflowId = newWfId, orderIndex = idx))
            }
        }
        d.notify("Duplicated '${wf.name}' (${srcSteps.size} steps).")
    }
}

fun NeuronViewModel.deleteWorkflow(wf: WorkflowEntity) = getDeps().let { d ->
    d.scope.launch {
        NeuronWorkScheduler.cancelWorkflow(d.container.context, wf.id)
        d.toolDao.deleteWorkflow(wf.id)
        d.notify("Workflow deleted.")
    }
}

// --- Sync ---

fun NeuronViewModel.saveSyncProfile(
    name: String,
    adapterType: SyncAdapterType,
    endpointUrl: String,
    usernameOrBucket: String,
    secretToken: String?,
    encryptClientSide: Boolean,
) = getDeps().let { d ->
    d.scope.launch {
        runCatching {
            val valid = UrlValidator.validateEndpoint(endpointUrl, allowHttpLocalhost = true)
            if (valid.isFailure) {
                d.notify(valid.exceptionOrNull()?.message ?: "Invalid sync endpoint URL")
                return@launch
            }
            var refId: String? = null
            if (!secretToken.isNullOrBlank()) {
                refId = "sync_${newId()}"
                d.container.credentialVault.store(refId, secretToken.trim().toByteArray(Charsets.UTF_8))
            }
            d.systemDao.upsertSyncProfile(
                SyncProfileEntity(
                    name = name.trim(),
                    adapterType = adapterType.name,
                    endpointUrl = valid.getOrThrow(),
                    usernameOrBucket = usernameOrBucket.trim(),
                    encryptClientSide = encryptClientSide,
                    includeCredentials = false,
                    credentialRefId = refId,
                ),
            )
            d.notify("Sync profile '$name' saved (credentials excluded from sync by default).")
        }.onFailure { err ->
            d.notify("Failed to save sync profile: ${SecretRedactor.redact(err.message ?: err.javaClass.simpleName)}")
        }
    }
}

fun NeuronViewModel.testSyncConnection(profile: SyncProfileEntity) = getDeps().let { d ->
    d.scope.launch {
        d.busyOperation.value = "Testing ${profile.name}..."
        try {
            val secret = profile.credentialRefId?.let {
                runCatching { d.container.credentialVault.retrieve(it)?.toString(Charsets.UTF_8) }.getOrNull()
            }
            val adapter = when (runCatching { SyncAdapterType.valueOf(profile.adapterType) }.getOrNull()) {
                SyncAdapterType.WEBDAV -> WebDavSyncProvider(profile.endpointUrl, profile.usernameOrBucket, secret)
                SyncAdapterType.SELF_HOSTED -> SelfHostedSyncProvider(profile.endpointUrl, secret)
                SyncAdapterType.S3_COMPATIBLE -> S3CompatibleSyncProvider(profile.endpointUrl, profile.usernameOrBucket, secret)
                SyncAdapterType.GOOGLE_DRIVE -> GoogleDriveSyncProvider()
                null -> GoogleDriveSyncProvider()
            }
            when (val res = adapter.connect()) {
                is SyncConnectionResult.Connected -> {
                    d.systemDao.upsertSyncProfile(profile.copy(status = "CONNECTED", lastError = null, lastSyncedAt = nowMillis()))
                    d.notify(res.message)
                }
                is SyncConnectionResult.Unsupported -> {
                    d.systemDao.upsertSyncProfile(profile.copy(status = "DISCONNECTED", lastError = res.reason))
                    d.notify(res.reason)
                }
                is SyncConnectionResult.Failure -> {
                    d.systemDao.upsertSyncProfile(profile.copy(status = "ERROR", lastError = res.message))
                    d.notify("Sync error: ${res.message}")
                }
            }
        } catch (e: Exception) {
            d.notify("Sync test failed: ${SecretRedactor.redact(e.message ?: "Unexpected error")}")
        } finally {
            d.busyOperation.value = null
        }
    }
}

fun NeuronViewModel.resolveSyncConflict(conflict: SyncConflictEntity, resolution: String) = getDeps().let { d ->
    d.scope.launch {
        d.systemDao.upsertSyncConflict(conflict.copy(status = resolution))
        d.notify("Conflict marked $resolution.")
    }
}

fun NeuronViewModel.deleteSyncProfile(profile: SyncProfileEntity) = getDeps().let { d ->
    d.scope.launch {
        profile.credentialRefId?.let { d.container.credentialVault.delete(it) }
        d.systemDao.deleteSyncProfile(profile.id)
        d.notify("Disconnected sync profile '${profile.name}'.")
    }
}

// --- Backup & Restore ---

fun NeuronViewModel.exportBackup(password: String?) = getDeps().let { d ->
    d.scope.launch {
        d.busyOperation.value = if (!password.isNullOrBlank()) "Encrypting backup..." else "Exporting backup..."
        try {
            val res = d.container.backupEngine.exportBackup(password?.takeIf { it.isNotEmpty() }?.toCharArray())
            res.onSuccess { rec ->
                d.notify("Backup created: ${rec.fileName} (${rec.itemSummary})")
            }.onFailure {
                d.notify("Backup failed: ${SecretRedactor.redact(it.message ?: "Unexpected error")}")
            }
        } finally {
            d.busyOperation.value = null
        }
    }
}

fun NeuronViewModel.previewBackupFromFile(record: BackupRecordEntity, password: String?) = getDeps().let { d ->
    d.scope.launch(Dispatchers.IO) {
        runCatching {
            val bytes = File(record.filePath).readBytes()
            d.container.backupEngine.inspectArchive(bytes, password?.takeIf { it.isNotEmpty() }?.toCharArray()).getOrThrow()
        }.onSuccess { pair ->
            d.backupPreview.value = pair
        }.onFailure {
            d.notify("Cannot inspect backup: ${SecretRedactor.redact(it.message ?: "Unexpected error")}")
        }
    }
}

fun NeuronViewModel.confirmRestoreBackup() = getDeps().let { d ->
    d.scope.launch {
        val pair = d.backupPreview.value ?: return@launch
        val res = d.container.backupEngine.restoreFromJson(pair.second)
        d.backupPreview.value = null
        d.notify(res.getOrElse { "Restore failed: ${SecretRedactor.redact(it.message ?: "Unexpected error")}" })
    }
}

fun NeuronViewModel.dismissBackupPreview() = getDeps().backupPreview.let { it.value = null }

fun NeuronViewModel.clearLogs() = getDeps().let { d ->
    d.scope.launch { d.systemDao.clearAllLogs(); d.notify("Request logs cleared.") }
}
