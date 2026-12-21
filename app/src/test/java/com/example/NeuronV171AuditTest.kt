package com.example

import com.example.core.domain.*
import com.example.core.security.SecretRedactor
import com.example.engine.rag.DocumentTextExtractor
import com.example.engine.rag.FileVectorStore
import com.example.engine.rag.TextChunker
import com.example.engine.tool.SafeArithmeticParser
import com.example.feature.AppChangelogRegistry
import com.example.integrations.providers.AnthropicProvider
import com.example.integrations.providers.GeminiProvider
import com.example.integrations.providers.OpenAICompatibleProvider
import com.example.integrations.providers.ProviderPresetCatalog
import com.example.integrations.rust.NeuronRustBridge
import com.example.integrations.sync.SyncSafetyHelper
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuronV171AuditTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun providerPresets_100milionseekUsesTopDomainAndChangelogMatchesBuild10() {
        val preset = ProviderPresetCatalog.presets.first { it.id == "100milionseek" }
        assertEquals("https://100milionseek.top/v1", preset.defaultBaseUrl)

        val latest = AppChangelogRegistry.entries.first()
        assertEquals("1.7.1", latest.versionName)
        assertEquals(10, latest.versionCode)
    }

    @Test
    fun openAiProvider_filtersNonChatEndpointsAndDetectsHttp200Errors() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/models") { ex ->
            val payload = """
                {
                  "data": [
                    {"id": "deepseek-v4.1-flash-free", "context_length": 198000},
                    {"id": "jev-1.13-free", "endpoint": "/v1/systemone"}
                  ]
                }
            """.trimIndent().toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/v1/chat/completions") { ex ->
            val payload = """{"error":{"message":"Quota exceeded on upstream node"}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/v1"
            val provider = OpenAICompatibleProvider(baseUrl, "hms-syntheticTestKey12345")
            val discovered = provider.listModels()
            assertTrue(discovered is ModelDiscoveryResult.Success)
            val ids = (discovered as ModelDiscoveryResult.Success).models.map { it.externalId }
            assertEquals(listOf("deepseek-v4.1-flash-free"), ids)

            val events = provider.streamChat(
                ChatRequest(
                    requestId = "req-oai-200-err",
                    modelId = "deepseek-v4.1-flash-free",
                    messages = listOf(ChatTurn(MessageRole.USER, "hi")),
                    stream = false,
                ),
            ).toList()
            val failure = events.filterIsInstance<ChatStreamEvent.Failure>().single()
            assertTrue(failure.message.contains("Quota exceeded"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun geminiProvider_sumsThoughtsTokenCountAndSkipsTtsChatCapability() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1beta/models") { ex ->
            val path = ex.requestURI.path
            if (path.endsWith("/models")) {
                val payload = """
                    {
                      "models": [
                        {
                          "name": "models/gemini-flash-latest",
                          "displayName": "Gemini Flash",
                          "supportedGenerationMethods": ["generateContent"]
                        },
                        {
                          "name": "models/gemini-2.5-flash-preview-tts",
                          "displayName": "Gemini TTS",
                          "supportedGenerationMethods": ["generateContent"]
                        }
                      ]
                    }
                """.trimIndent().toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, payload.size.toLong())
                ex.responseBody.use { it.write(payload) }
            } else {
                val payload = """
                    {
                      "candidates": [{
                        "content": {
                          "parts": [
                            {"text": "Let me think.", "thought": true},
                            {"text": "OK", "thought": false}
                          ]
                        },
                        "finishReason": "STOP"
                      }],
                      "usageMetadata": {
                        "promptTokenCount": 10,
                        "candidatesTokenCount": 2,
                        "thoughtsTokenCount": 18,
                        "totalTokenCount": 30
                      }
                    }
                """.trimIndent().toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, payload.size.toLong())
                ex.responseBody.use { it.write(payload) }
            }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/v1beta"
            val gemini = GeminiProvider(baseUrl, "AQ.SyntheticGeminiTestKey123456")
            val modelsRes = gemini.listModels() as ModelDiscoveryResult.Success
            val flash = modelsRes.models.first { it.externalId == "gemini-flash-latest" }
            val tts = modelsRes.models.first { it.externalId == "gemini-2.5-flash-preview-tts" }
            assertEquals(CapabilityState.SUPPORTED, flash.capabilities.textGeneration)
            assertEquals(CapabilityState.UNSUPPORTED, tts.capabilities.textGeneration)

            val events = gemini.streamChat(
                ChatRequest(
                    requestId = "req-gem-1",
                    modelId = "gemini-flash-latest",
                    messages = listOf(ChatTurn(MessageRole.USER, "Reply OK")),
                    stream = false,
                ),
            ).toList()
            val usage = events.filterIsInstance<ChatStreamEvent.Usage>().single()
            assertEquals(10, usage.metadata.promptTokens)
            assertEquals(20, usage.metadata.completionTokens) // 2 candidates + 18 thoughts
            assertEquals(30, usage.metadata.totalTokens)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun anthropicProvider_mergesConsecutiveSameRoleTurnsAndNormalizesLeadingAssistant() = runTest {
        var capturedMessages: JSONArray? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/messages") { ex ->
            val raw = ex.requestBody.bufferedReader().readText()
            capturedMessages = JSONObject(raw).getJSONArray("messages")
            val payload = """
                {
                  "stop_reason": "end_turn",
                  "content": [{"type": "text", "text": "Merged cleanly"}],
                  "usage": {"input_tokens": 5, "output_tokens": 3}
                }
            """.trimIndent().toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.start()
        try {
            val provider = AnthropicProvider("http://127.0.0.1:${server.address.port}/v1", "sk-ant-syntheticKey123456")
            val events = provider.streamChat(
                ChatRequest(
                    requestId = "req-ant-merge",
                    modelId = "claude-sonnet-4",
                    messages = listOf(
                        ChatTurn(MessageRole.ASSISTANT, "Prior reply"),
                        ChatTurn(MessageRole.USER, "First question"),
                        ChatTurn(MessageRole.USER, "Follow up"),
                    ),
                    stream = false,
                ),
            ).toList()
            assertTrue(events.any { it is ChatStreamEvent.Completed })
            val msgs = capturedMessages!!
            assertEquals(3, msgs.length())
            assertEquals("user", msgs.getJSONObject(0).getString("role"))
            assertEquals("assistant", msgs.getJSONObject(1).getString("role"))
            assertEquals("user", msgs.getJSONObject(2).getString("role"))
            assertTrue(msgs.getJSONObject(2).getString("content").contains("First question\n\nFollow up"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun syncSafetyHelper_andSecretRedactor_enforceHardenedRules() {
        assertTrue(SyncSafetyHelper.validateBaseUrl("http://127.0.0.1:8080").isSuccess)
        assertTrue(SyncSafetyHelper.validateBaseUrl("http://evil-remote.example.com").isFailure)
        assertTrue(SyncSafetyHelper.validateBaseUrl("https://192.168.1.50/sync").isFailure)

        assertThrows(IllegalArgumentException::class.java) {
            SyncSafetyHelper.sanitizePathSegment("../vault/secret")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SyncSafetyHelper.sanitizePathSegment("item/with/slash")
        }
        assertEquals("conv_123", SyncSafetyHelper.sanitizePathSegment("conv_123"))

        val redacted = SecretRedactor.redact(
            "keys: hms-SyntheticRelaySecret1234 AQ.SyntheticGeminiKey987654 gsk_SyntheticGroqKey12345 sk-proj-SyntheticOpenAi123",
        )
        assertFalse(redacted.contains("SyntheticRelaySecret"))
        assertFalse(redacted.contains("SyntheticGeminiKey"))
        assertFalse(redacted.contains("SyntheticGroqKey"))
        assertFalse(redacted.contains("SyntheticOpenAi"))
    }

    @Test
    fun documentExtractor_blocksZipBombAndPreservesLineBreaks() {
        // Normal DOCX with <w:br/> and <w:tab/>
        val validDocxBytes = buildZipBytes(
            "<w:document><w:body><w:p><w:r><w:t>Hello</w:t><w:tab/><w:t>World</w:t><w:br/><w:t>Line2</w:t></w:r></w:p></w:body></w:document>",
        )
        val extracted = DocumentTextExtractor.extract("note.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", validDocxBytes)
        assertNull(extracted.warning)
        assertTrue(extracted.text.contains("Hello World\nLine2"))

        // Oversized word/document.xml (> 8 MiB) triggers zip-bomb guard
        val hugeXml = "<w:document><w:p><w:t>" + "A".repeat(8 * 1024 * 1024 + 512) + "</w:t></w:p></w:document>"
        val bombBytes = buildZipBytes(hugeXml)
        val blocked = DocumentTextExtractor.extract("bomb.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", bombBytes)
        assertTrue(blocked.text.isEmpty())
        assertTrue(blocked.warning?.contains("8 MB") == true)
    }

    @Test
    fun rustFallbackCompute_vectorStoreConcurrencyAndArithmeticGuardsWork() = runTest {
        // Cosine & chunking via NeuronRustBridge fallback
        val score = NeuronRustBridge.cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(1f, 0f)) { a, b ->
            assertEquals(a.size, b.size)
            1f
        }
        assertEquals(1f, score, 0.0001f)

        val chunks = TextChunker.chunk("Alpha ".repeat(80), chunkSizeChars = 150, overlapChars = 30)
        assertTrue(chunks.size >= 3)

        // Arithmetic bounds
        assertEquals(14.0, SafeArithmeticParser.evaluate("2 + 3 * 4"), 0.0001)
        assertThrows(IllegalArgumentException::class.java) {
            val deep = "(".repeat(60) + "1" + ")".repeat(60)
            SafeArithmeticParser.evaluate(deep)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SafeArithmeticParser.evaluate("1e308 * 1e308")
        }

        // Concurrent VectorStore upserts on same collection must not lose records
        val store = FileVectorStore(tempFolder.newFolder("vec_store"))
        val jobs = (1..8).map { i ->
            async {
                store.upsert(
                    "col_concurrent",
                    listOf(
                        VectorRecord(
                            id = "id_$i",
                            documentId = "doc_$i",
                            chunkId = "chunk_$i",
                            embedding = floatArrayOf(i.toFloat(), 1f),
                            modelId = "m1",
                            dimensions = 2,
                        ),
                    ),
                )
            }
        }
        jobs.awaitAll()
        val matches = store.search("col_concurrent", floatArrayOf(8f, 1f), limit = 10)
        assertEquals(8, matches.size)
    }

    private fun buildZipBytes(documentXml: String): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(documentXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }
}
