package com.example

import com.example.core.database.*
import com.example.core.domain.PrivacyMode
import com.example.core.domain.VectorRecord
import com.example.core.security.CryptoBackupHelper
import com.example.core.security.SecretRedactor
import com.example.core.security.UrlValidator
import com.example.engine.memory.MemoryContextEngine
import com.example.engine.rag.FileVectorStore
import com.example.engine.rag.RagRetriever
import com.example.engine.rag.TextChunker
import com.example.engine.router.ModelRouter
import com.example.engine.router.RoutingDecision
import com.example.engine.tool.SafeArithmeticParser
import com.example.integrations.llama.GgufInspector
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuronCoreUnitTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun `secret redactor masks api keys and bearer headers`() {
        val raw = "Authorization: Bearer sk-proj-1234567890abcdef and key=AIzaSyAbCdEfGhIjKlMnOpQrStUvWx"
        val redacted = SecretRedactor.redact(raw)
        assertFalse(redacted.contains("sk-proj-1234567890abcdef"))
        assertFalse(redacted.contains("AIzaSyAbCdEfGhIjKlMnOpQrStUvWx"))
        assertTrue(redacted.contains("[REDACTED]"))
        assertTrue(SecretRedactor.containsPotentialSecret("my key is sk-1234567890abcdef"))
    }

    @Test
    fun `url validator enforces https by default`() {
        assertTrue(UrlValidator.validateEndpoint("https://api.openai.com/v1").isSuccess)
        assertTrue(UrlValidator.validateEndpoint("http://api.example.com/v1").isFailure)
        assertTrue(UrlValidator.validateEndpoint("http://127.0.0.1:11434/v1", allowHttpLocalhost = true).isSuccess)
        assertTrue(UrlValidator.validateEndpoint("http://remote-host.com/v1", allowHttpLocalhost = true).isFailure)
    }

    @Test
    fun `model router never silently falls back from local only to cloud`() {
        val cloudProvider = ProviderEntity(id = "p1", name = "OpenAI", type = "OPENAI", baseUrl = "https://api.openai.com/v1", isEnabled = true)
        val cloudModel = AIModelEntity(id = "m1", providerId = "p1", externalId = "gpt-4o", displayName = "GPT-4o", runtimeKind = "CLOUD_API")
        val policy = RoutingPolicyEntity(privacyMode = "LOCAL_ONLY")

        val decision = ModelRouter.resolve(
            requestedModelId = "m1",
            conversationPrivacy = PrivacyMode.LOCAL_ONLY,
            policy = policy,
            models = listOf(cloudModel),
            providers = listOf(cloudProvider),
        )
        assertTrue(decision is RoutingDecision.Blocked)
        assertEquals("PRIVACY_BLOCKED", (decision as RoutingDecision.Blocked).category)
    }

    @Test
    fun `model router blocks unsupported vision attachment`() {
        val p = ProviderEntity(id = "p1", name = "Test", type = "OPENAI_COMPATIBLE", baseUrl = "https://example.com", isEnabled = true)
        val m = AIModelEntity(id = "m1", providerId = "p1", externalId = "text-only", displayName = "Text Only", supportsVision = "UNSUPPORTED")
        val decision = ModelRouter.resolve(
            requestedModelId = "m1",
            conversationPrivacy = PrivacyMode.STANDARD,
            policy = RoutingPolicyEntity(),
            models = listOf(m),
            providers = listOf(p),
            hasImageAttachment = true,
        )
        assertTrue(decision is RoutingDecision.Blocked)
        assertEquals("CAPABILITY_UNSUPPORTED", (decision as RoutingDecision.Blocked).category)
    }

    @Test
    fun `chunker respects overlap and lexical retrieval scores relevant chunk first`() {
        val longText = "Kotlin coroutines enable structured concurrency on Android. ".repeat(10) +
            "GGUF models store quantized tensor weights for llama.cpp inference."
        val chunks = TextChunker.chunk(longText, chunkSizeChars = 220, overlapChars = 40)
        assertTrue(chunks.size >= 2)
        val entities = chunks.mapIndexed { idx, txt ->
            DocumentChunkEntity(knowledgeBaseId = "kb1", documentId = "d1", chunkIndex = idx, content = txt)
        }
        val hits = RagRetriever.lexicalScoreChunks(entities, "quantized llama.cpp GGUF", topK = 1)
        assertEquals(1, hits.size)
        assertTrue(hits.first().first.content.contains("GGUF"))
    }

    @Test
    fun `vector store prevents mixing incompatible embedding spaces`() = runTest {
        val store = FileVectorStore(tempDir.newFolder("vecs"))
        store.upsert(
            "kb_test",
            listOf(VectorRecord("v1", "d1", "c1", floatArrayOf(1f, 0f, 0f), "model-a", 3)),
        )
        val searchRes = store.search("kb_test", floatArrayOf(0.9f, 0.1f, 0f), 1)
        assertEquals("c1", searchRes.first().chunkId)

        var threw = false
        try {
            store.upsert(
                "kb_test",
                listOf(VectorRecord("v2", "d1", "c2", floatArrayOf(1f, 0f), "model-b", 2)),
            )
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue("Expected embedding mismatch guard to throw", threw)
    }

    @Test
    fun `memory engine scopes memories and respects disabled toggle`() {
        val mems = listOf(
            MemoryEntity(id = "g1", content = "Prefer concise Kotlin code.", scope = "GLOBAL", isEnabled = true),
            MemoryEntity(id = "a1", content = "Agent-only instruction.", scope = "AGENT", scopeTargetId = "other_agent", isEnabled = true),
            MemoryEntity(id = "off", content = "Disabled memory.", scope = "GLOBAL", isEnabled = false),
        )
        val assembled = MemoryContextEngine.assemble(
            baseSystemInstruction = "Base",
            memories = mems,
            ragContextBlock = null,
            history = listOf(MessageEntity(conversationId = "c1", role = "USER", content = "Hello")),
            workspaceId = "default",
            agentId = "my_agent",
            conversationId = "c1",
            includeMemory = true,
        )
        assertEquals(listOf("g1"), assembled.includedMemoryIds)
        val sys = requireNotNull(assembled.systemInstruction)
        assertTrue(sys.contains("concise Kotlin"))
        assertFalse(sys.contains("Agent-only"))
        assertFalse(sys.contains("Disabled memory"))
    }

    @Test
    fun `encrypted backup round trips and rejects wrong password`() {
        val secret = """{"format":"NEURON_BACKUP_V1","conversations":[]}""".toByteArray(Charsets.UTF_8)
        val enc = CryptoBackupHelper.encryptArchive(secret, "strong-pass-123".toCharArray())
        val dec = CryptoBackupHelper.decryptArchive(enc, "strong-pass-123".toCharArray())
        assertArrayEquals(secret, dec)

        var failedWrongPass = false
        try {
            CryptoBackupHelper.decryptArchive(enc, "wrong-password".toCharArray())
        } catch (_: Exception) {
            failedWrongPass = true
        }
        assertTrue(failedWrongPass)
    }

    @Test
    fun `safe arithmetic parser evaluates expressions accurately`() {
        assertEquals(60.0, SafeArithmeticParser.evaluate("(12 + 8) * 3"), 0.0001)
        assertEquals(2.5, SafeArithmeticParser.evaluate("5 / 2"), 0.0001)
    }

    @Test
    fun `gguf inspector validates magic header and reads version`() {
        val f = tempDir.newFile("sample-q4_k_m.gguf")
        val buf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x46554747) // "GGUF"
        buf.putInt(3)          // version 3
        buf.putLong(12L)       // tensor count
        buf.putLong(0L)        // kv count
        f.writeBytes(buf.array())

        val meta = GgufInspector.inspect(f, deviceAvailableRamMb = 4096L)
        assertTrue(meta.isValidGguf)
        assertEquals(3, meta.formatVersion)
        assertEquals(12L, meta.tensorCount)
        assertEquals("Q4_K_M", meta.quantizationGuess)

        val bad = tempDir.newFile("not_gguf.bin").apply { writeText("hello world hello world hello world") }
        assertFalse(GgufInspector.inspect(bad).isValidGguf)
    }

    @Test
    fun `provider upsert preserves credential references and models with foreign keys enabled`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NeuronDatabase::class.java,
        )
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        db.execSQL("PRAGMA foreign_keys = ON")
                    }
                },
            )
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.providerDao()
            val provider = ProviderEntity(
                id = "p_custom",
                name = "100milionseek",
                type = "CUSTOM",
                baseUrl = "https://api.example.com/v1",
                credentialRefId = "cred_1",
            )
            // Parent first, then child (matches fixed saveProvider order)
            dao.upsertProvider(provider)
            dao.upsertCredentialRef(
                CredentialReferenceEntity(
                    id = "cred_1",
                    providerId = "p_custom",
                    label = "100milionseek Key",
                    maskedHint = "sk-...abcd",
                ),
            )
            dao.upsertModel(
                AIModelEntity(
                    id = "m_1",
                    providerId = "p_custom",
                    externalId = "deepseek-chat",
                    displayName = "DeepSeek Chat",
                ),
            )

            // Updating parent via @Upsert must NOT trigger ON DELETE CASCADE
            dao.upsertProvider(provider.copy(status = "CONNECTED", isEnabled = false))

            assertEquals(1, dao.observeCredentialRefs("p_custom").first().size)
            assertEquals(1, dao.getModelsByProvider("p_custom").size)
            assertEquals("CONNECTED", dao.getProviderById("p_custom")?.status)
        } finally {
            db.close()
        }
    }
}
