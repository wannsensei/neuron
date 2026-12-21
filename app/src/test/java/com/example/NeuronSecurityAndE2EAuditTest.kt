package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.*
import com.example.core.security.CryptoBackupHelper
import com.example.core.security.SecretRedactor
import com.example.core.security.UrlValidator
import com.example.engine.rag.FileVectorStore
import com.example.engine.rag.RagRetriever
import com.example.engine.rag.buildChunkEntities
import com.example.engine.tool.ToolExecutor
import com.example.engine.workflow.BackupEngine
import com.example.engine.workflow.WorkflowExecutor
import com.example.feature.*
import com.example.integrations.mcp.McpHttpClient
import com.example.integrations.mcp.McpResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer
import okio.BufferedSource
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuronSecurityAndE2EAuditTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: NeuronDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, NeuronDatabase::class.java)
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
    }

    // -------------------------------------------------------------------------
    // 1. Hardened MCP SSRF, DNS, Redirect, Size Limit, Timeout & Redaction
    // -------------------------------------------------------------------------

    @Test
    fun mcpSecurity_blocksHttpAndPrivateLiteralAndDnsResolvedIps() = runTest {
        // Non-HTTPS rejected
        val httpMcp = McpHttpClient("http://public-mcp.example.com/rpc", "tok-secret-999")
        val rHttp = httpMcp.initialize()
        assertTrue(rHttp is McpResult.Failure)

        // CGNAT / link-local / RFC1918 / IPv6 ULA literal hosts rejected
        listOf(
            "https://100.64.1.10/mcp",
            "https://169.254.169.254/latest/meta-data",
            "https://172.16.0.1/mcp",
            "https://192.168.0.50/mcp",
            "https://metadata.google.internal/mcp",
            "https://[fc00::1]/mcp",
        ).forEach { blockedUrl ->
            val client = McpHttpClient(blockedUrl, "tok-secret-999")
            val res = client.initialize()
            assertTrue("Expected SSRF failure for $blockedUrl", res is McpResult.Failure)
        }

        // DNS rebinding / resolved private IP rejected BEFORE connecting
        val rebindingResolver: (String) -> List<InetAddress> = { _ ->
            listOf(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
        }
        val dnsClient = McpHttpClient(
            endpointUrl = "https://public-mcp.example.com/rpc",
            bearerToken = "sk-mcp-token-secret-xyz",
            dnsResolver = rebindingResolver,
        )
        val dnsRes = dnsClient.initialize() as McpResult.Failure
        assertTrue(dnsRes.message.contains("Blocked", ignoreCase = true))
        assertFalse(dnsRes.message.contains("sk-mcp-token-secret-xyz"))

        // CGNAT 100.120.x.x via InetAddress validator
        val cgnatAddr = InetAddress.getByAddress(byteArrayOf(100, 120, 1, 5))
        assertTrue(UrlValidator.isDisallowedAddress(cgnatAddr))
        val publicAddr = InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))
        assertFalse(UrlValidator.isDisallowedAddress(publicAddr))
    }

    @Test
    fun mcpSecurity_blocksRedirectsOversizedPayloadsTimeoutsAndRedactsErrors() = runTest {
        val publicDns: (String) -> List<InetAddress> = { _ ->
            listOf(InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34)))
        }

        // A. HTTP 302 redirect to localhost blocked (followRedirects = false + 3xx check)
        val redirectClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(302)
                    .message("Found")
                    .header("Location", "http://127.0.0.1:8080/admin")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()
        val mcpRedirect = McpHttpClient(
            endpointUrl = "https://mcp.example.com/rpc",
            bearerToken = "bearer-secret-123456",
            client = redirectClient,
            enforcePublicEndpoint = true,
            dnsResolver = publicDns,
        )
        val redirectRes = mcpRedirect.initialize() as McpResult.Failure
        assertEquals(302, redirectRes.httpCode)
        assertTrue(redirectRes.message.contains("redirect", ignoreCase = true))

        // B. Oversized body (> maxResponseBytes) rejected without reading unbounded stream
        val hugePayload = "A".repeat(4096)
        val oversizedClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(hugePayload.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val mcpOversized = McpHttpClient(
            endpointUrl = "https://mcp.example.com/rpc",
            bearerToken = "bearer-secret-123456",
            client = oversizedClient,
            maxResponseBytes = 512L,
            enforcePublicEndpoint = true,
            dnsResolver = publicDns,
        )
        val sizeRes = mcpOversized.initialize() as McpResult.Failure
        assertTrue(sizeRes.message.contains("exceed", ignoreCase = true))

        // C. Timeout exception caught & secret redacted
        val secret = "sk-live-supersecret-987654321"
        val timeoutClient = OkHttpClient.Builder()
            .addInterceptor { _ ->
                throw SocketTimeoutException("Timeout calling with $secret")
            }
            .build()
        val mcpTimeout = McpHttpClient(
            endpointUrl = "https://mcp.example.com/rpc",
            bearerToken = secret,
            client = timeoutClient,
            enforcePublicEndpoint = true,
            dnsResolver = publicDns,
        )
        val timeoutRes = mcpTimeout.initialize() as McpResult.Failure
        assertFalse(timeoutRes.message.contains(secret))
        assertTrue(timeoutRes.message.contains("[REDACTED]"))

        // D. Untrusted 500 JSON error leaks secrets -> SecretRedactor masks them
        val errLeakClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Server Error")
                    .body("""{"error":{"message":"Crash with Authorization: Bearer $secret and AIzaSyAbCdEfGhIjKlMnOpQrStUvWxYz"}}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val mcpErr = McpHttpClient(
            endpointUrl = "https://mcp.example.com/rpc",
            bearerToken = secret,
            client = errLeakClient,
            enforcePublicEndpoint = true,
            dnsResolver = publicDns,
        )
        val errRes = mcpErr.initialize() as McpResult.Failure
        assertFalse(errRes.message.contains(secret))
        assertFalse(errRes.message.contains("AIzaSy"))
        assertTrue(errRes.message.contains("[REDACTED]"))
    }

    // -------------------------------------------------------------------------
    // 2. SecretRedactor Zero-Leak Audit
    // -------------------------------------------------------------------------

    @Test
    fun secretRedactor_masksAllSensitiveFormats() {
        val raw = "Authorization: Bearer my-secret-token-abc x-api-key=secret_key_xyz987 sk-1234567890abcdef AIzaSyD-TestKey-1234567890abcdef password=myPass123!"
        val clean = SecretRedactor.redact(raw, listOf("my-secret-token-abc"))
        assertFalse(clean.contains("my-secret-token-abc"))
        assertFalse(clean.contains("secret_key_xyz987"))
        assertFalse(clean.contains("sk-1234567890abcdef"))
        assertFalse(clean.contains("AIzaSyD-TestKey"))
        assertFalse(clean.contains("myPass123!"))
        assertTrue(SecretRedactor.containsPotentialSecret(raw))
        assertFalse(SecretRedactor.containsPotentialSecret("NEURON local workflow summary"))
    }

    // -------------------------------------------------------------------------
    // 3. RAG Grounded Retrieval & Bounded Workflow Execution
    // -------------------------------------------------------------------------

    @Test
    fun ragAndWorkflow_produceGroundedCitationsAndAuditTrail() = kotlinx.coroutines.runBlocking {
        NeuronDatabase.ensureDefaultsSeeded(db)
        db.knowledgeDao().upsertKnowledgeBase(KnowledgeBaseEntity(id = "kb_audit", name = "Release Policy"))
        db.knowledgeDao().upsertDocument(
            DocumentEntity(
                id = "doc_audit",
                knowledgeBaseId = "kb_audit",
                title = "Signing Guide",
                fileName = "signing.md",
                mimeType = "text/markdown",
                sizeBytes = 128L,
                contentHash = "abc123",
                storagePath = "/tmp/signing.md",
                status = "READY",
            ),
        )
        val chunks = buildChunkEntities(
            "kb_audit",
            "doc_audit",
            "Production GitHub Releases require debuggable false and Signing Certificate SHA-256 verification.",
            300,
            40,
        )
        db.knowledgeDao().insertChunks(chunks)

        val retriever = RagRetriever(db.knowledgeDao(), FileVectorStore(tempDir.newFolder("vec_audit")))
        val hits = retriever.retrieve("kb_audit", "Signing Certificate debuggable")
        assertTrue(hits.isNotEmpty())
        assertEquals("Signing Guide", hits.first().documentTitle)
        assertTrue(hits.first().excerpt.contains("Signing Certificate SHA-256"))

        val toolExecutor = ToolExecutor(db.toolWorkflowDao(), db.agentDao())
        val wf = WorkflowEntity(id = "wf_audit", name = "Math Audit", description = "Check calc")
        db.toolWorkflowDao().upsertWorkflow(wf)
        db.toolWorkflowDao().upsertWorkflowStep(
            WorkflowStepEntity(
                id = "step_calc",
                workflowId = "wf_audit",
                orderIndex = 0,
                name = "Calculate",
                stepType = "TOOL",
                configJson = """{"toolId":"builtin_calculator","inputJson":"{\"expression\":\"12 * 8\"}"}""",
            ),
        )
        val exec = WorkflowExecutor(
            db.toolWorkflowDao(),
            db.agentDao(),
            db.providerDao(),
            com.example.core.security.InMemoryCredentialVault(),
            retriever,
            toolExecutor,
        )
        val run = exec.execute(wf, "12 * 8")
        assertEquals("SUCCEEDED", run.status)
        assertTrue(run.finalOutput.orEmpty().contains("96.0"))
        assertTrue(db.toolWorkflowDao().observeToolExecutions().first().any { it.toolId == "builtin_calculator" && it.status == "SUCCEEDED" })
    }

    // -------------------------------------------------------------------------
    // 4. Breaking Migration Backup Export & Restore (v1.6.0 -> com.wannsensei.neuron)
    // -------------------------------------------------------------------------

    @Test
    fun breakingMigration_backupFromLegacyWorkspaceRestoresCleanlyIntoPermanentPackage() = kotlinx.coroutines.runBlocking {
        // Verify permanent package ID in Robolectric runtime
        assertEquals("com.wannsensei.neuron", context.packageName)

        // Populate legacy workspace state (simulating com.aistudio.neuron.k7x2qp export)
        NeuronDatabase.ensureDefaultsSeeded(db)
        db.chatDao().upsertConversation(ConversationEntity(id = "conv_mig", title = "Legacy v1.6.0 Chat"))
        db.chatDao().upsertMessage(MessageEntity(id = "msg_mig", conversationId = "conv_mig", role = "USER", content = "Keep my notes!"))
        db.knowledgeDao().upsertKnowledgeBase(KnowledgeBaseEntity(id = "kb_mig", name = "Research"))
        db.memoryDao().upsertMemory(MemoryEntity(id = "mem_mig", content = "Prefer concise Bahasa Indonesia"))
        db.agentDao().upsertAgent(AgentEntity(id = "agent_mig", name = "Reviewer", systemInstructions = "Audit APK"))
        db.toolWorkflowDao().upsertWorkflow(WorkflowEntity(id = "wf_mig", name = "Daily Check", description = "Check release"))
        db.providerDao().upsertProvider(
            ProviderEntity(
                id = "prov_mig",
                name = "OpenAI",
                type = "OPENAI",
                baseUrl = "https://api.openai.com/v1",
                credentialRefId = "secret_ref_should_not_export",
                isEnabled = true,
            ),
        )

        val sourceEngine = BackupEngine(
            tempDir.newFolder("legacy_backups"),
            db.chatDao(), db.knowledgeDao(), db.memoryDao(), db.agentDao(), db.toolWorkflowDao(), db.systemDao(),
        )
        val encryptedRecord = sourceEngine.exportBackup("migrate-pass-2026".toCharArray()).getOrThrow()
        val archiveBytes = File(encryptedRecord.filePath).readBytes()
        assertFalse(String(archiveBytes, Charsets.ISO_8859_1).contains("secret_ref_should_not_export"))

        // Target fresh DB under com.wannsensei.neuron
        val targetDb = Room.inMemoryDatabaseBuilder(context, NeuronDatabase::class.java)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    db.execSQL("PRAGMA foreign_keys = ON")
                }
            })
            .allowMainThreadQueries()
            .build()
        try {
            val targetEngine = BackupEngine(
                tempDir.newFolder("new_pkg_backups"),
                targetDb.chatDao(), targetDb.knowledgeDao(), targetDb.memoryDao(), targetDb.agentDao(), targetDb.toolWorkflowDao(), targetDb.systemDao(),
            )
            val (_, rootJson) = targetEngine.inspectArchive(archiveBytes, "migrate-pass-2026".toCharArray()).getOrThrow()
            // Confirm raw JSON excludes BYOK Keystore secrets
            assertFalse(rootJson.toString().contains("secret_ref_should_not_export"))

            targetEngine.restoreFromJson(rootJson).getOrThrow()
            assertEquals("Legacy v1.6.0 Chat", targetDb.chatDao().getAllConversations().single().title)
            assertEquals("Keep my notes!", targetDb.chatDao().getAllMessages().single().content)
            assertEquals("Research", targetDb.knowledgeDao().getAllKnowledgeBases().single().name)
            assertEquals("Prefer concise Bahasa Indonesia", targetDb.memoryDao().getAllMemories().single().content)
            assertEquals("Reviewer", targetDb.agentDao().getAllAgents().single().name)
            assertEquals("Daily Check", targetDb.toolWorkflowDao().getAllWorkflows().single().name)
        } finally {
            targetDb.close()
        }
    }

    // -------------------------------------------------------------------------
    // 5. In-App Updater PackageInstaller Intent & Runtime Permission State Machine
    // -------------------------------------------------------------------------

    @Test
    fun updater_rejectsLegacyPackageIdAndLaunchesFileProviderInstallerIntent() {
        val validSha = AppVersionMetadata.EXPECTED_DEBUG_SHA256
        // Rejects v1.6.0 package ID mismatch when installing into v1.6.1 com.wannsensei.neuron
        val mismatchErr = ApkPreInstallVerifier.validateDownloadMetadata(
            actualSizeBytes = 15_000_000L,
            expectedSizeBytes = 15_000_000L,
            archivePackageName = "com.aistudio.neuron.k7x2qp",
            currentPackageName = "com.wannsensei.neuron",
            archiveVersionCode = 8L,
            currentVersionCode = 7,
            archiveSha256 = validSha,
            expectedSha256 = validSha,
        )
        assertNotNull(mismatchErr)
        assertTrue(mismatchErr!!.contains("package ID", ignoreCase = true))

        // Verified APK launches Intent.ACTION_VIEW with FileProvider URI + READ grant
        val fakeApk = File(AppApkUpdater.updatesDirectory(context), "NEURON-v1.6.2-build8-release.apk").apply {
            writeText("apk-placeholder-for-uri-intent-test")
        }
        val launched = AppApkUpdater.launchApkInstaller(context, fakeApk)
        assertTrue(launched)
        val startedIntent = shadowOf(context as android.app.Application).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Intent.ACTION_VIEW, startedIntent.action)
        assertEquals("application/vnd.android.package-archive", startedIntent.type)
        assertEquals("com.wannsensei.neuron.fileprovider", startedIntent.data?.authority)
        assertTrue((startedIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    @Test
    fun runtimePermissionEvaluator_handlesGrantedDeniedPermanentlyDeniedRevokedAndApiLevels() {
        // Not requested yet -> NOT_REQUESTED
        assertEquals(
            RuntimePermissionStatus.NOT_REQUESTED,
            RuntimePermissionEvaluator.evaluate(
                isGranted = false,
                wasRequestedBefore = false,
                shouldShowRationale = false,
            ),
        )
        // User denied once (OS rationale returns true) -> DENIED_CAN_RETRY
        assertEquals(
            RuntimePermissionStatus.DENIED_CAN_RETRY,
            RuntimePermissionEvaluator.evaluate(
                isGranted = false,
                wasRequestedBefore = true,
                shouldShowRationale = true,
            ),
        )
        // Permanently denied / "Don't ask again" (requested before, rationale false) -> PERMANENTLY_DENIED
        assertEquals(
            RuntimePermissionStatus.PERMANENTLY_DENIED,
            RuntimePermissionEvaluator.evaluate(
                isGranted = false,
                wasRequestedBefore = true,
                shouldShowRationale = false,
            ),
        )
        // Granted -> GRANTED
        assertEquals(
            RuntimePermissionStatus.GRANTED,
            RuntimePermissionEvaluator.evaluate(
                isGranted = true,
                wasRequestedBefore = true,
                shouldShowRationale = false,
            ),
        )
        // Revoked later in OS Settings after prior grant -> PERMANENTLY_DENIED / DENIED_CAN_RETRY (never stuck as GRANTED)
        assertEquals(
            RuntimePermissionStatus.PERMANENTLY_DENIED,
            RuntimePermissionEvaluator.evaluate(
                isGranted = false,
                wasRequestedBefore = true,
                shouldShowRationale = false,
            ),
        )

        // Android 10 (API 29) -> POST_NOTIFICATIONS auto-allowed without runtime prompt
        assertEquals(
            RuntimePermissionStatus.NOT_REQUIRED_ON_API,
            RuntimePermissionEvaluator.evaluateForContext(
                context = context,
                permission = Manifest.permission.POST_NOTIFICATIONS,
                apiInt = 29,
            ),
        )
        // Android 13 (API 33) -> POST_NOTIFICATIONS requires runtime prompt when not granted
        assertEquals(
            RuntimePermissionStatus.NOT_REQUESTED,
            RuntimePermissionEvaluator.evaluateForContext(
                context = context,
                permission = Manifest.permission.POST_NOTIFICATIONS,
                apiInt = 33,
            ),
        )
    }
}
