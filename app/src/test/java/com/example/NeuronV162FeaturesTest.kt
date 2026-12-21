package com.example

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.core.database.AIModelEntity
import com.example.core.database.ProviderEntity
import com.example.feature.AppChangelogRegistry
import com.example.feature.AppLanguage
import com.example.feature.AppVersionMetadata
import com.example.feature.MainTab
import com.example.feature.NeuronTtsCodec
import com.example.feature.TtsEngineMode
import com.example.feature.TtsPrefs
import com.example.ui.components.SpotlightCoachOverlay
import com.example.ui.components.SpotlightRegistry
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.filterAndGroupModels
import com.example.ui.theme.NeuronTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuronV162FeaturesTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun unwrapActivity(ctx: Context): ComponentActivity? {
        var cur: Context? = ctx
        while (cur is ContextWrapper) {
            if (cur is ComponentActivity) return cur
            cur = cur.baseContext
        }
        return null
    }

    @Test
    fun appLanguage_wrapContextPreservesActivityAndResultRegistryOwner() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val idContext = AppLanguage.INDONESIAN.wrapContext(activity)
        val enContext = AppLanguage.ENGLISH.wrapContext(activity)

        assertSame(activity, unwrapActivity(idContext))
        assertSame(activity, unwrapActivity(enContext))
        assertTrue(unwrapActivity(idContext) is ActivityResultRegistryOwner)
        assertEquals("Alur Kerja", idContext.getString(R.string.nav_workflows))
        assertEquals("Workflows", enContext.getString(R.string.nav_workflows))
    }

    @Test
    fun mainActivity_navigatesAllFiveTabsIncludingWorkflowsWithoutCrash() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<NeuronApplication>()
        kotlinx.coroutines.runBlocking {
            com.example.core.database.NeuronDatabase.ensureDefaultsSeeded(app.container.database)
        }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithTag("onboarding_skip_button").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("nav_workflows").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithTag("onboarding_skip_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("onboarding_skip_button").performClick()
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithTag("nav_workflows").fetchSemanticsNodes().isNotEmpty()
        }

        // Switch language to INDONESIAN (triggers ContextWrapper recreation) then click Workflows
        kotlinx.coroutines.runBlocking {
            app.container.database.systemDao().upsertSetting(
                com.example.core.database.UserSettingEntity(AppLanguage.SETTINGS_KEY, AppLanguage.INDONESIAN.code),
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithTag("nav_workflows").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("nav_workflows").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithTag("workflow_create_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("workflow_create_button").assertIsDisplayed()

        // Navigate across remaining tabs cleanly
        composeRule.onNodeWithTag("nav_knowledge").performClick()
        composeRule.onNodeWithTag("nav_agents").performClick()
        composeRule.onNodeWithTag("nav_manage").performClick()
        composeRule.onNodeWithTag("nav_chat").performClick()
        composeRule.onNodeWithTag("new_chat_fab").assertIsDisplayed()

        // Trigger SpotlightCoachOverlay from Chat ? button and step through all 6 targets
        composeRule.onNodeWithTag("chat_help_tour_button").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithTag("spotlight_coach_overlay").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(5) {
            composeRule.onNodeWithTag("tour_next_button").performClick()
        }
        composeRule.onNodeWithTag("tour_finish_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithTag("spotlight_coach_overlay").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun neuronTtsCodec_roundTripsSpeedMarkdownCleaningAndChunking() {
        val prefs = TtsPrefs(
            engineMode = TtsEngineMode.CLOUD_OPENAI,
            speechRate = 1.25f,
            autoReadReplies = true,
            cloudVoice = "nova",
            cloudProviderId = "prov_1",
        )
        val decoded = NeuronTtsCodec.decode(NeuronTtsCodec.encode(prefs))
        assertEquals(prefs, decoded)
        assertEquals(TtsPrefs(), NeuronTtsCodec.decode("invalid-json"))

        assertEquals(1.25f, NeuronTtsCodec.nextSpeed(1.0f), 0.01f)
        assertEquals(1.5f, NeuronTtsCodec.nextSpeed(1.25f), 0.01f)
        assertEquals(0.8f, NeuronTtsCodec.nextSpeed(1.5f), 0.01f)

        val cleaned = NeuronTtsCodec.cleanMarkdownForSpeech(
            "# Judul\nHalo **NEURON**, buka [docs](https://example.com) & `code`.\n```kotlin\nprintln(1)\n```",
        )
        assertTrue(cleaned.contains("Judul Halo NEURON, buka docs & code."))
        assertTrue(cleaned.contains("Code snippet omitted."))
        assertFalse(cleaned.contains("println"))

        val longText = List(12) { idx -> "Kalimat nomor $idx sangat panjang untuk diuji pemecahan paragraf audio." }.joinToString(" ")
        val chunks = NeuronTtsCodec.splitIntoSpeakableChunks(longText, maxChunkChars = 180)
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 180 && it.isNotBlank() })
    }

    @Test
    fun filterAndGroupModels_filtersBySearchQueryAndProvider() {
        val p1 = ProviderEntity(id = "p_seek", name = "100milionseek", type = "OPENAI_COMPATIBLE", baseUrl = "https://a.example/v1")
        val p2 = ProviderEntity(id = "p_gem", name = "Google Gemini", type = "GEMINI", baseUrl = "https://b.example/v1beta")
        val m1 = AIModelEntity(id = "m1", providerId = "p_seek", externalId = "deepseek-v3", displayName = "DeepSeek V3", isDefaultChat = true)
        val m2 = AIModelEntity(id = "m2", providerId = "p_gem", externalId = "gemini-2.5-flash", displayName = "Gemini 2.5 Flash")

        val allGrouped = filterAndGroupModels(listOf(m1, m2), listOf(p1, p2), query = "", selectedProviderId = null)
        assertEquals(2, allGrouped.size)
        assertEquals("deepseek-v3", allGrouped["100milionseek"]?.single()?.externalId)

        val filteredByQuery = filterAndGroupModels(listOf(m1, m2), listOf(p1, p2), query = "flash", selectedProviderId = null)
        assertEquals(1, filteredByQuery.size)
        assertEquals("m2", filteredByQuery["Google Gemini"]?.single()?.id)

        val filteredByProvider = filterAndGroupModels(listOf(m1, m2), listOf(p1, p2), query = "", selectedProviderId = "p_seek")
        assertEquals(1, filteredByProvider.size)
        assertEquals("m1", filteredByProvider["100milionseek"]?.single()?.id)
    }

    @Test
    fun version162MetadataAndChangelog_areSynced() {
        assertEquals(10, AppVersionMetadata.versionCode)
        assertEquals("1.7.1", AppVersionMetadata.versionName)
        assertEquals("1.7.1", AppChangelogRegistry.latest.versionName)
        assertEquals(10, AppChangelogRegistry.latest.versionCode)
        val v162 = AppChangelogRegistry.forVersion("1.6.2")!!
        assertEquals(8, v162.versionCode)
        assertTrue(v162.highlights(isIndonesian = true).size >= 4)
        assertTrue(v162.highlights(isIndonesian = false).size >= 4)
    }
}
