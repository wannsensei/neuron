package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.*
import com.example.core.domain.*
import com.example.core.security.InMemoryCredentialVault
import com.example.core.security.UrlValidator
import com.example.engine.memory.MemoryContextEngine
import com.example.engine.rag.FileVectorStore
import com.example.engine.rag.RagRetriever
import com.example.engine.rag.buildChunkEntities
import com.example.engine.tool.ToolExecutor
import com.example.engine.tool.ToolRunResult
import com.example.engine.workflow.BackupEngine
import com.example.engine.workflow.WorkflowExecutor
import com.example.integrations.mcp.McpHttpClient
import com.example.integrations.mcp.McpResult
import com.example.integrations.providers.AnthropicProvider
import com.example.integrations.providers.GeminiProvider
import com.example.integrations.providers.OpenAICompatibleProvider
import com.example.integrations.sync.SelfHostedSyncProvider
import com.example.integrations.sync.WebDavSyncProvider
import com.example.integrations.sync.sha256Hex
import com.example.ui.screens.OnboardingScreen
import com.example.ui.theme.NeuronTheme
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuronEndToEndAuditTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private lateinit var db: NeuronDatabase
    private val lastRequestBody = AtomicReference("")
    private val lastRequestQuery = AtomicReference("")
    private val lastAuthHeader = AtomicReference("")
    private val modelsMode = AtomicReference("data")
    private val openAiStreamMode = AtomicReference("sse")

    private fun respond(ex: HttpExchange, code: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.set("Content-Type", contentType)
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        baseUrl = "http://127.0.0.1:${server.address.port}"

        // --- OpenAI-compatible mock (e.g. 100milionseek) ---
        server.createContext("/v1/models") { ex ->
            lastAuthHeader.set(ex.requestHeaders.getFirst("Authorization") ?: "")
            when {
                ex.requestHeaders.getFirst("x-api-key") != null -> {
                    respond(
                        ex, 200, "application/json",
                        """{"data":[{"id":"claude-sonnet-4","display_name":"Claude Sonnet 4"}]}""",
                    )
                }
                modelsMode.get() == "array" -> {
                    respond(
                        ex, 200, "application/json",
                        """[{"name":"deepseek-v3","context_length":64000},{"id":"100milionseek-pro"}]""",
                    )
                }
                else -> {
                    respond(
                        ex, 200, "application/json",
                        """{"data":[{"id":"deepseek-chat","context_length":32768},{"id":"gpt-4o-mini"}]}""",
                    )
                }
            }
        }

        server.createContext("/v1/chat/completions") { ex ->
            val body = ex.requestBody.bufferedReader().use { it.readText() }
            lastRequestBody.set(body)
            val auth = ex.requestHeaders.getFirst("Authorization") ?: ""
            lastAuthHeader.set(auth)
            if (auth.contains("bad-key")) {
                respond(ex, 401, "application/json", """{"error":{"message":"Invalid key sk-secret-bad-key-123456"}}""")
                return@createContext
            }
            val reqJson = JSONObject(body)
            val wantStream = reqJson.optBoolean("stream", false)
            if (!wantStream || openAiStreamMode.get() == "json_fallback") {
                respond(
                    ex, 200, "application/json",
                    """{"choices":[{"message":{"role":"assistant","content":"OK_NON_STREAM"}}],"usage":{"prompt_tokens":12,"completion_tokens":5,"total_tokens":17}}""",
                )
            } else {
                val sse = buildString {
                    appendLine("""data: {"choices":[{"delta":{"content":"Halo "}}]}""")
                    appendLine()
                    appendLine("""data: {"choices":[{"delta":{"content":"NEURON!"}}]}""")
                    appendLine()
                    appendLine("""data: {"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":4,"total_tokens":14}}""")
                    appendLine()
                    appendLine("data: [DONE]")
                    appendLine()
                }
                respond(ex, 200, "text/event-stream", sse)
            }
        }

        // --- Gemini mock ---
        server.createContext("/v1beta/models") { ex ->
            val path = ex.requestURI.path
            lastAuthHeader.set(ex.requestHeaders.getFirst("x-goog-api-key") ?: "")
            when {
                path.endsWith(":generateContent") -> {
                    respond(
                        ex, 200, "application/json",
                        """{"candidates":[{"content":{"parts":[{"text":"GEMINI_SYNC_OK"}]}}],"usageMetadata":{"promptTokenCount":8,"candidatesTokenCount":3,"totalTokenCount":11}}""",
                    )
                }
                path.endsWith(":streamGenerateContent") -> {
                    val sse = buildString {
                        appendLine("""data: {"candidates":[{"content":{"parts":[{"text":"Gem"}]}}]}""")
                        appendLine("""data: {"candidates":[{"content":{"parts":[{"text":"ini!"}]}}],"usageMetadata":{"promptTokenCount":9,"candidatesTokenCount":2,"totalTokenCount":11}}""")
                    }
                    respond(ex, 200, "text/event-stream", sse)
                }
                else -> {
                    respond(
                        ex, 200, "application/json",
                        """{"models":[{"name":"models/gemini-2.5-flash","displayName":"Gemini 2.5 Flash","supportedGenerationMethods":["generateContent"],"inputTokenLimit":1048576}]}""",
                    )
                }
            }
        }

        // --- Anthropic mock ---
        server.createContext("/v1/messages") { ex ->
            val body = ex.requestBody.bufferedReader().use { it.readText() }
            lastRequestBody.set(body)
            val reqJson = JSONObject(body)
            if (!reqJson.optBoolean("stream", false)) {
                respond(
                    ex, 200, "application/json",
                    """{"content":[{"type":"text","text":"CLAUDE_NON_STREAM_OK"}],"usage":{"input_tokens":15,"output_tokens":6}}""",
                )
            } else {
                val sse = buildString {
                    appendLine("""data: {"type":"message_start","message":{"usage":{"input_tokens":20}}}""")
                    appendLine("""data: {"type":"content_block_delta","delta":{"text":"Clau"}}""")
                    appendLine("""data: {"type":"content_block_delta","delta":{"text":"de!"}}""")
                    appendLine("""data: {"type":"message_delta","usage":{"output_tokens":5}}""")
                }
                respond(ex, 200, "text/event-stream", sse)
            }
        }

        // --- MCP JSON-RPC mock ---
        server.createContext("/mcp") { ex ->
            val req = JSONObject(ex.requestBody.bufferedReader().use { it.readText() })
            val id = req.getInt("id")
            val method = req.getString("method")
            val resultJson = when (method) {
                "initialize" -> """{"serverInfo":{"name":"AuditMCP"}}"""
                "tools/list" -> """{"tools":[{"name":"echo_tool","description":"Echoes text","inputSchema":{"type":"object"}}]}"""
                "tools/call" -> {
                    val txt = req.getJSONObject("params").getJSONObject("arguments").optString("msg")
                    """{"content":[{"type":"text","text":"ECHO:$txt"}]}"""
                }
                else -> """{}"""
            }
            respond(ex, 200, "application/json", """{"jsonrpc":"2.0","id":$id,"result":$resultJson}""")
        }

        // --- WebDAV mock ---
        server.createContext("/dav") { ex ->
            when (ex.requestMethod) {
                "PROPFIND" -> respond(ex, 207, "application/xml", "<multistatus/>")
                "PUT" -> respond(ex, 201, "text/plain", "created")
                else -> respond(ex, 200, "application/json", """{"items":[]}""")
            }
        }

        // --- Self-hosted Sync mock ---
        server.createContext("/sync/v1/health") { ex ->
            respond(ex, 200, "application/json", """{"ok":true}""")
        }
        server.createContext("/sync/v1/sync/changes") { ex ->
            lastRequestQuery.set(ex.requestURI.rawQuery ?: "")
            respond(
                ex, 200, "application/json",
                """{"items":[{"id":"i1","type":"chat","version":2,"updatedAt":1000,"payload":"hello"}],"nextCursor":"cur_2"}""",
            )
        }

        server.start()

        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NeuronDatabase::class.java,
        )
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    db.execSQL("PRAGMA foreign_keys = ON")
                }
            })
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        server.stop(0)
    }

    @Test
    fun `openai compatible provider handles discovery, sse, json fallback, multimodal, and secret redaction`() = runTest {
        val provider = OpenAICompatibleProvider(baseUrl = "$baseUrl/v1", apiKey = "sk-test-1234567890")

        // 1. Standard { data: [...] } discovery
        modelsMode.set("data")
        val d1 = provider.listModels() as ModelDiscoveryResult.Success
        assertEquals(2, d1.models.size)
        assertTrue(d1.models.any { it.externalId == "deepseek-chat" })
        assertEquals("Bearer sk-test-1234567890", lastAuthHeader.get())

        // 2. Bare JSON array [...] discovery with "name" fallback
        modelsMode.set("array")
        val d2 = provider.listModels() as ModelDiscoveryResult.Success
        assertTrue(d2.models.any { it.externalId == "deepseek-v3" })
        assertTrue(d2.models.any { it.externalId == "100milionseek-pro" })

        // 3. SSE streaming chat with usage + multimodal image attachment
        openAiStreamMode.set("sse")
        val sseEvents = provider.streamChat(
            ChatRequest(
                requestId = "r1",
                modelId = "deepseek-chat",
                systemInstruction = "Be concise",
                messages = listOf(
                    ChatTurn(
                        role = MessageRole.USER,
                        content = "Describe",
                        attachments = listOf(
                            ChatAttachmentPayload(
                                name = "pic.png",
                                mimeType = "image/png",
                                base64Data = "iVBORw0KGgo=",
                            ),
                        ),
                    ),
                ),
                stream = true,
            ),
        ).toList()
        val combinedText = sseEvents.filterIsInstance<ChatStreamEvent.TextDelta>().joinToString("") { it.delta }
        assertEquals("Halo NEURON!", combinedText)
        val usage = sseEvents.filterIsInstance<ChatStreamEvent.Usage>().single().metadata
        assertEquals(14, usage.totalTokens)
        assertTrue(sseEvents.last() is ChatStreamEvent.Completed)
        val sentJson = JSONObject(lastRequestBody.get())
        val sentUserContent = sentJson.getJSONArray("messages").getJSONObject(1).getJSONArray("content")
        val imageUrl = sentUserContent.getJSONObject(1).getJSONObject("image_url").getString("url")
        assertEquals("data:image/png;base64,iVBORw0KGgo=", imageUrl)

        // 4. Non-SSE JSON fallback even when stream=true
        openAiStreamMode.set("json_fallback")
        val fallbackEvents = provider.streamChat(
            ChatRequest(
                requestId = "r2",
                modelId = "deepseek-chat",
                messages = listOf(ChatTurn(MessageRole.USER, "Ping")),
                stream = true,
            ),
        ).toList()
        assertEquals("OK_NON_STREAM", fallbackEvents.filterIsInstance<ChatStreamEvent.TextDelta>().joinToString("") { it.delta })

        // 5. Error redaction
        val badProvider = OpenAICompatibleProvider(baseUrl = "$baseUrl/v1", apiKey = "bad-key")
        val failEvents = badProvider.streamChat(
            ChatRequest(requestId = "r3", modelId = "m", messages = listOf(ChatTurn(MessageRole.USER, "Hi"))),
        ).toList()
        val err = failEvents.single() as ChatStreamEvent.Failure
        assertEquals(401, err.httpCode)
        assertFalse(err.message.contains("sk-secret-bad-key-123456"))
    }

    @Test
    fun `gemini and anthropic adapters handle both stream and non-stream with usage`() = runTest {
        val gemini = GeminiProvider(baseUrl = "$baseUrl/v1beta", apiKey = "gem-key")
        val gm = gemini.listModels() as ModelDiscoveryResult.Success
        assertEquals("gemini-2.5-flash", gm.models.single().externalId)

        val gSync = gemini.streamChat(
            ChatRequest("g1", "gemini-2.5-flash", messages = listOf(ChatTurn(MessageRole.USER, "Hi")), stream = false),
        ).toList()
        assertEquals("GEMINI_SYNC_OK", gSync.filterIsInstance<ChatStreamEvent.TextDelta>().joinToString("") { it.delta })
        assertEquals(11, gSync.filterIsInstance<ChatStreamEvent.Usage>().single().metadata.totalTokens)

        val gSse = gemini.streamChat(
            ChatRequest("g2", "gemini-2.5-flash", messages = listOf(ChatTurn(MessageRole.USER, "Hi")), stream = true),
        ).toList()
        assertEquals("Gemini!", gSse.filterIsInstance<ChatStreamEvent.TextDelta>().joinToString("") { it.delta })
        assertEquals(11, gSse.filterIsInstance<ChatStreamEvent.Usage>().single().metadata.totalTokens)

        val anthropic = AnthropicProvider(baseUrl = "$baseUrl/v1", apiKey = "ant-key")
        val am = anthropic.listModels() as ModelDiscoveryResult.Success
        assertEquals("claude-sonnet-4", am.models.single().externalId)

        val aSync = anthropic.streamChat(
            ChatRequest("a1", "claude-sonnet-4", messages = listOf(ChatTurn(MessageRole.USER, "Hi")), stream = false),
        ).toList()
        assertEquals("CLAUDE_NON_STREAM_OK", aSync.filterIsInstance<ChatStreamEvent.TextDelta>().joinToString("") { it.delta })
        assertEquals(21, aSync.filterIsInstance<ChatStreamEvent.Usage>().single().metadata.totalTokens)

        val aSse = anthropic.streamChat(
            ChatRequest("a2", "claude-sonnet-4", messages = listOf(ChatTurn(MessageRole.USER, "Hi")), stream = true),
        ).toList()
        assertEquals("Claude!", aSse.filterIsInstance<ChatStreamEvent.TextDelta>().joinToString("") { it.delta })
        assertEquals(25, aSse.filterIsInstance<ChatStreamEvent.Usage>().single().metadata.totalTokens)
    }

    @Test
    fun `mcp http client and sync adapters work against loopback server`() = runTest {
        val mcp = McpHttpClient("$baseUrl/mcp", bearerToken = "mcp-tok", enforcePublicEndpoint = false)
        assertEquals("AuditMCP", (mcp.initialize() as McpResult.Success).data)
        val tools = (mcp.listTools() as McpResult.Success).data
        assertEquals("echo_tool", tools.single().name)
        val callOut = (mcp.callTool("echo_tool", """{"msg":"hi"}""") as McpResult.Success).data
        assertEquals("ECHO:hi", callOut)

        val webdav = WebDavSyncProvider("$baseUrl/dav", "user", "pass")
        assertTrue(webdav.connect() is com.example.core.domain.SyncConnectionResult.Connected)
        val payload = "sync-bytes".toByteArray()
        assertTrue(
            webdav.upload(
                SyncItem("id1", "backup", 1, 100L, sha256Hex(payload), payload),
            ) is com.example.core.domain.SyncResult.Success,
        )

        val selfHosted = SelfHostedSyncProvider("$baseUrl/sync", "tok")
        assertTrue(selfHosted.connect() is com.example.core.domain.SyncConnectionResult.Connected)
        val changes = selfHosted.getChanges("a+b/c=1")
        assertNull(changes.error)
        assertEquals(1, changes.items.size)
        assertEquals("cursor=a%2Bb%2Fc%3D1", lastRequestQuery.get())
    }

    @Test
    fun `end to end workflow, tools, rag, credential guard, and encrypted backup restore with workflows`() = kotlinx.coroutines.runBlocking {
        NeuronDatabase.ensureDefaultsSeeded(db)
        val vault = InMemoryCredentialVault()
        val vectorStore = FileVectorStore(tempDir.newFolder("vectors"))
        val ragRetriever = RagRetriever(db.knowledgeDao(), vectorStore)
        val toolExecutor = ToolExecutor(db.toolWorkflowDao(), db.agentDao())

        // 1. Seed provider, credential, model (parent-first order)
        val provider = ProviderEntity(
            id = "p_local_mock",
            name = "100milionseek",
            type = "OPENAI_COMPATIBLE",
            baseUrl = "$baseUrl/v1",
            credentialRefId = "cred_mock",
            isEnabled = true,
        )
        db.providerDao().upsertProvider(provider)
        db.providerDao().upsertCredentialRef(CredentialReferenceEntity("cred_mock", "p_local_mock", "Main", "sk-...mock"))
        vault.store("cred_mock", "sk-mock-valid".toByteArray(Charsets.UTF_8))
        db.providerDao().upsertModel(
            AIModelEntity(id = "m_mock", providerId = "p_local_mock", externalId = "deepseek-chat", displayName = "DeepSeek Chat"),
        )

        // 2. Knowledge Base + document chunks
        db.knowledgeDao().upsertKnowledgeBase(KnowledgeBaseEntity(id = "kb1", name = "Docs"))
        db.knowledgeDao().upsertDocument(
            DocumentEntity(
                id = "d1",
                knowledgeBaseId = "kb1",
                title = "Guide",
                fileName = "guide.txt",
                mimeType = "text/plain",
                sizeBytes = 64L,
                contentHash = "hash1",
                storagePath = "/tmp/guide.txt",
                status = "READY",
            ),
        )
        val chunks = buildChunkEntities("kb1", "d1", "NEURON supports encrypted local backups and scoped memory context.", 400, 50)
        db.knowledgeDao().insertChunks(chunks)

        // 3. ToolExecutor guards
        val httpTool = db.toolWorkflowDao().getAllTools().first { it.id == "builtin_http_get" }
        assertTrue(toolExecutor.execute(httpTool, """{"url":"https://127.0.0.1/admin"}""", userConfirmed = true) is ToolRunResult.Failure)
        val calcTool = db.toolWorkflowDao().getAllTools().first { it.id == "builtin_calculator" }
        val calcRes = toolExecutor.execute(calcTool, """{"expression":"(5+5)*4"}""")
        assertTrue("Expected Success with 40.0, got: $calcRes", calcRes is ToolRunResult.Success && calcRes.output.contains("40.0"))
        assertTrue(toolExecutor.execute(calcTool, """{"expression":"1+1"}""", toolsModuleEnabled = false) is ToolRunResult.Denied)

        // 4. Workflow: CONDITION -> RAG_RETRIEVE -> TOOL (blank inputJson) -> MODEL
        val wf = WorkflowEntity(id = "wf1", name = "Audit Flow", description = "End to end test")
        db.toolWorkflowDao().upsertWorkflow(wf)
        db.toolWorkflowDao().upsertWorkflowStep(
            WorkflowStepEntity(id = "s1", workflowId = "wf1", orderIndex = 0, name = "Check keyword", stepType = "CONDITION", conditionExpression = "backup"),
        )
        db.toolWorkflowDao().upsertWorkflowStep(
            WorkflowStepEntity(id = "s2", workflowId = "wf1", orderIndex = 1, name = "Retrieve", stepType = "RAG_RETRIEVE", configJson = """{"knowledgeBaseId":"kb1"}"""),
        )
        db.toolWorkflowDao().upsertWorkflowStep(
            WorkflowStepEntity(id = "s3", workflowId = "wf1", orderIndex = 2, name = "Stats", stepType = "TOOL", configJson = """{"toolId":"builtin_text_stats"}"""),
        )
        db.toolWorkflowDao().upsertWorkflowStep(
            WorkflowStepEntity(id = "s4", workflowId = "wf1", orderIndex = 3, name = "Summarize", stepType = "MODEL", configJson = """{"modelId":"m_mock"}"""),
        )

        val executor = WorkflowExecutor(
            db.toolWorkflowDao(), db.agentDao(), db.providerDao(), vault, ragRetriever, toolExecutor,
        )
        openAiStreamMode.set("json_fallback")
        val okRun = executor.execute(wf, "encrypted backup info")
        assertEquals("SUCCEEDED", okRun.status)
        assertEquals("OK_NON_STREAM", okRun.finalOutput)

        // Condition branch stop
        val stopRun = executor.execute(wf, "unrelated topic")
        assertEquals("SUCCEEDED", stopRun.status)
        assertTrue(stopRun.finalOutput.orEmpty().contains("halted cleanly"))

        // Disabled provider guard
        db.providerDao().upsertProvider(provider.copy(isEnabled = false))
        val disabledRun = executor.execute(wf, "encrypted backup info")
        assertEquals("FAILED", disabledRun.status)
        assertTrue(disabledRun.errorMessage.orEmpty().contains("disabled"))

        // Unreadable/missing credential guard
        db.providerDao().upsertProvider(provider.copy(isEnabled = true))
        vault.delete("cred_mock")
        val missingCredRun = executor.execute(wf, "encrypted backup info")
        assertEquals("FAILED", missingCredRun.status)
        assertTrue(missingCredRun.errorMessage.orEmpty().contains("Missing or unreadable credential"))

        // 5. Full BackupEngine round-trip including workflows
        db.chatDao().upsertConversation(ConversationEntity(id = "c1", title = "Chat 1"))
        db.chatDao().upsertMessage(MessageEntity(id = "msg1", conversationId = "c1", role = "USER", content = "Hello"))
        db.memoryDao().upsertMemory(MemoryEntity(id = "mem1", content = "Use Bahasa Indonesia"))
        db.agentDao().upsertAgent(AgentEntity(id = "ag1", name = "Helper", systemInstructions = "Be helpful"))

        val backupEngine = BackupEngine(
            tempDir.newFolder("backups"),
            db.chatDao(), db.knowledgeDao(), db.memoryDao(), db.agentDao(), db.toolWorkflowDao(), db.systemDao(),
        )
        val record = backupEngine.exportBackup("pw-audit-99".toCharArray()).getOrThrow()
        assertTrue(record.isEncrypted)

        val bytes = java.io.File(record.filePath).readBytes()
        assertTrue(backupEngine.inspectArchive(bytes, "wrong".toCharArray()).isFailure)
        val (preview, root) = backupEngine.inspectArchive(bytes, "pw-audit-99".toCharArray()).getOrThrow()
        assertEquals(1, preview.conversationCount)
        assertEquals(1, preview.messageCount)
        assertEquals(1, preview.knowledgeBaseCount)
        assertEquals(1, preview.memoryCount)
        assertEquals(1, preview.agentCount)
        assertEquals(1, preview.workflowCount)

        // Restore into a fresh database
        val db2 = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NeuronDatabase::class.java)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    db.execSQL("PRAGMA foreign_keys = ON")
                }
            })
            .allowMainThreadQueries()
            .build()
        try {
            val backupEngine2 = BackupEngine(
                tempDir.newFolder("backups2"),
                db2.chatDao(), db2.knowledgeDao(), db2.memoryDao(), db2.agentDao(), db2.toolWorkflowDao(), db2.systemDao(),
            )
            val msg = backupEngine2.restoreFromJson(root).getOrThrow()
            assertTrue(msg.contains("6 records"))
            assertEquals(1, db2.chatDao().getAllConversations().size)
            assertEquals(1, db2.chatDao().getAllMessages().size)
            assertEquals(1, db2.knowledgeDao().getAllKnowledgeBases().size)
            assertEquals(1, db2.memoryDao().getAllMemories().size)
            assertEquals(1, db2.agentDao().getAllAgents().size)
            assertEquals(1, db2.toolWorkflowDao().getAllWorkflows().size)
        } finally {
            db2.close()
        }
    }

    @Test
    fun `url validator blocks private and loopback addresses for public fetches`() {
        val blocked = listOf(
            "http://example.com",
            "https://localhost/secret",
            "https://127.0.0.1/status",
            "https://10.0.0.5/internal",
            "https://172.16.1.2/internal",
            "https://192.168.1.1/router",
            "https://169.254.169.254/latest/meta-data",
            "https://printer.local/info",
        )
        blocked.forEach { url ->
            assertTrue("Expected blocked: $url", UrlValidator.validatePublicHttpsEndpoint(url).isFailure)
        }
        assertTrue(UrlValidator.validatePublicHttpsEndpoint("https://example.com/data.json").isSuccess)
    }

    @Test
    fun `memory engine excludes blank failed or cancelled assistant messages`() {
        val history = listOf(
            MessageEntity(id = "m1", conversationId = "c1", role = "USER", content = "First"),
            MessageEntity(id = "m2", conversationId = "c1", role = "ASSISTANT", content = "   ", status = "FAILED"),
            MessageEntity(id = "m3", conversationId = "c1", role = "USER", content = "Second"),
        )
        val assembled = MemoryContextEngine.assemble(
            baseSystemInstruction = null,
            memories = emptyList(),
            ragContextBlock = null,
            history = history,
            workspaceId = "default",
            agentId = null,
            conversationId = "c1",
            includeMemory = false,
        )
        assertEquals(2, assembled.turns.size)
        assertEquals("First", assembled.turns[0].content)
        assertEquals("Second", assembled.turns[1].content)
    }

    @Test
    fun `onboarding ui renders cleanly and skip callback triggers`() {
        var finished = false
        var launchedTour = true
        composeRule.setContent {
            NeuronTheme {
                OnboardingScreen(onFinish = { _, launchTour ->
                    finished = true
                    launchedTour = launchTour
                })
            }
        }
        composeRule.onNodeWithTag("onboarding_skip_button").assertIsDisplayed().performClick()
        assertTrue(finished)
        assertFalse(launchedTour)
    }
}
