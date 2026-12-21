package com.example

import androidx.compose.ui.graphics.Color
import com.example.core.database.MessageEntity
import com.example.feature.AppChangelogRegistry
import com.example.feature.AppVersionMetadata
import com.example.feature.ArtifactSupport
import com.example.feature.ResolvedBranchNode
import com.example.integrations.providers.JsonTextExtractor
import com.example.integrations.providers.ThinkTagStreamSplitter
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.AppFontFamily
import com.example.ui.theme.BubbleStyle
import com.example.ui.theme.CornerStyle
import com.example.ui.theme.NeuronThemeConfig
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.UiDensity
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuronV170FeaturesTest {

    @Test
    fun thinkTagStreamSplitter_handlesTagsSplitAcrossChunkBoundaries() {
        val splitter = ThinkTagStreamSplitter()
        val reasoning = StringBuilder()
        val text = StringBuilder()

        val chunks = listOf("Plan: <th", "ink>Step 1 ", "analyze</thi", "nk>Done! ", "Here is HTML.")
        chunks.forEach { chunk ->
            val out = splitter.feed(chunk)
            reasoning.append(out.reasoning)
            text.append(out.text)
        }
        val tail = splitter.flush()
        reasoning.append(tail.reasoning)
        text.append(tail.text)

        assertEquals("Step 1 analyze", reasoning.toString())
        assertEquals("Plan: Done! Here is HTML.", text.toString())
    }

    @Test
    fun jsonTextExtractor_extractsArrayContentReasoningAndRejectsJsonNull() {
        val nullObj = JSONObject().put("content", JSONObject.NULL)
        assertEquals("", JsonTextExtractor.optNonNullString(nullObj, "content"))
        assertEquals("", JsonTextExtractor.extractOpenAiContent(nullObj))

        val arrayContent = JSONObject().put(
            "content",
            JSONArray()
                .put(JSONObject().put("type", "text").put("text", "Hello "))
                .put(JSONObject().put("type", "output_text").put("text", "World")),
        )
        assertEquals("Hello World", JsonTextExtractor.extractOpenAiContent(arrayContent))

        val reasoningContent = JSONObject().put("reasoning_content", "Thinking deeply…")
        assertEquals("Thinking deeply…", JsonTextExtractor.extractOpenAiReasoning(reasoningContent))

        val reasoningField = JSONObject().put("reasoning", "Chain of thought")
        assertEquals("Chain of thought", JsonTextExtractor.extractOpenAiReasoning(reasoningField))

        val reasoningDetails = JSONObject().put(
            "reasoning_details",
            JSONArray().put(JSONObject().put("text", "Part A ")).put(JSONObject().put("text", "Part B")),
        )
        assertEquals("Part A Part B", JsonTextExtractor.extractOpenAiReasoning(reasoningDetails))
    }

    @Test
    fun artifactSupport_extractsVersionsAndBuildsSandboxedHtml() {
        assertTrue(ArtifactSupport.isRunnableLanguage("html"))
        assertTrue(ArtifactSupport.isRunnableLanguage("SVG"))
        assertTrue(ArtifactSupport.isRunnableLanguage("javascript"))
        assertTrue(ArtifactSupport.isRunnableLanguage("jsx"))
        assertFalse(ArtifactSupport.isRunnableLanguage("kotlin"))
        assertFalse(ArtifactSupport.isRunnableLanguage("sql"))

        val m1 = MessageEntity(
            id = "a1",
            conversationId = "c1",
            role = "ASSISTANT",
            content = "V1:\n```html\n<!DOCTYPE html><html><head><title>Portfolio App</title></head><body><h1>V1</h1></body></html>\n```",
            createdAt = 100L,
        )
        val m2 = MessageEntity(
            id = "a2",
            conversationId = "c1",
            role = "ASSISTANT",
            content = "V2:\n```html\n<!DOCTYPE html><html><head><title>Portfolio App</title></head><body><h1>V2 Updated</h1></body></html>\n```",
            createdAt = 200L,
        )
        val nodes = listOf(
            ResolvedBranchNode(m1, "u1", listOf("a1"), 0),
            ResolvedBranchNode(m2, "u2", listOf("a2"), 0),
        )
        val artifacts = ArtifactSupport.extractArtifactsFromNodes(nodes)
        assertEquals(2, artifacts.size)
        assertEquals("Portfolio App", artifacts[0].title)
        assertEquals(1, artifacts[0].version)
        assertEquals(2, artifacts[1].version)
        assertEquals(artifacts[0].groupKey, artifacts[1].groupKey)

        val htmlOut = ArtifactSupport.buildSandboxHtml("html", "<h1>Hi</h1>", isDark = true, localOnly = true)
        assertTrue(htmlOut.contains("RuntimeError"))
        assertTrue(htmlOut.contains("<h1>Hi</h1>"))

        val mermaidOffline = ArtifactSupport.buildSandboxHtml("mermaid", "graph TD; A-->B;", isDark = false, localOnly = true)
        assertTrue(mermaidOffline.contains("Local-Only"))
        assertFalse(mermaidOffline.contains("cdn.jsdelivr.net"))

        val meta = ArtifactSupport.suggestedFileMeta("html", "My Portfolio!")
        assertEquals("my-portfolio.html", meta.fileName)
        assertEquals("text/html", meta.mimeType)
    }

    @Test
    fun neuronThemeConfig_roundTripsHexValidationAndContrast() {
        val original = NeuronThemeConfig(
            themeMode = ThemeMode.DARK,
            amoledDark = true,
            accentPreset = AccentPreset.TERRACOTTA,
            customAccentHex = "#4F46E5",
            fontFamily = AppFontFamily.NEWSREADER,
            fontScale = 1.15f,
            density = UiDensity.SPACIOUS,
            cornerStyle = CornerStyle.ROUNDED,
            bubbleStyle = BubbleStyle.TINTED_SOFT,
        )
        val decoded = NeuronThemeConfig.decode(NeuronThemeConfig.encode(original))
        assertEquals(original, decoded)

        // Legacy fallback decoding
        val legacy = NeuronThemeConfig.decode(null, legacyMode = "LIGHT", legacyAccent = "COBALT", legacyDensity = "COMPACT")
        assertEquals(ThemeMode.LIGHT, legacy.themeMode)
        assertEquals(AccentPreset.COBALT, legacy.accentPreset)
        assertEquals(UiDensity.COMPACT, legacy.density)

        assertTrue(NeuronThemeConfig.isValidHex("#0F766E"))
        assertFalse(NeuronThemeConfig.isValidHex("0F766E"))
        assertFalse(NeuronThemeConfig.isValidHex("#XYZ123"))
        assertNotNull(NeuronThemeConfig.parseColorOrNull("#6366F1"))
        assertNull(NeuronThemeConfig.parseColorOrNull("bad"))

        // Light background gets dark text; dark background gets white text
        assertEquals(Color(0xFF0F172A), NeuronThemeConfig.contrastOnColor(Color(0xFFFFFFFF)))
        assertEquals(Color(0xFFFFFFFF), NeuronThemeConfig.contrastOnColor(Color(0xFF0F172A)))
    }

    @Test
    fun version170MetadataAndChangelog_areSynced() {
        assertEquals(9, AppVersionMetadata.versionCode)
        assertEquals("1.7.0", AppVersionMetadata.versionName)
        assertEquals("v1.7.0 (9)", AppVersionMetadata.displayLabel)
        assertEquals("1.7.0", AppChangelogRegistry.latest.versionName)
        assertEquals(9, AppChangelogRegistry.latest.versionCode)
        assertTrue(AppChangelogRegistry.latest.highlights(isIndonesian = true).size >= 5)
        assertTrue(AppChangelogRegistry.latest.highlights(isIndonesian = false).size >= 5)
    }
}
