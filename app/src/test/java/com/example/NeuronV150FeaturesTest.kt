package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.core.di.AppContainer
import com.example.feature.AppChangelogRegistry
import com.example.feature.AppExternalStorageHelper
import com.example.feature.AppLanguage
import com.example.feature.AppVersionMetadata
import com.example.feature.NeuronViewModel
import com.example.feature.UpdateThrottleTracker
import com.example.ui.components.MdBlock
import com.example.ui.components.MdSpan
import com.example.ui.components.RichMarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuronV150FeaturesTest {

    @Test
    fun richMarkdown_parsesInlineFormattingAndPreservesSnakeCase() {
        val spans = RichMarkdownParser.parseInline(
            "Hello **bold**, *italic*, ***both***, ~~old~~, `code_val`, and my_var_name.",
        )
        assertTrue(spans.any { it == MdSpan.Bold(listOf(MdSpan.Plain("bold"))) })
        assertTrue(spans.any { it == MdSpan.Italic(listOf(MdSpan.Plain("italic"))) })
        assertTrue(spans.any { it == MdSpan.BoldItalic(listOf(MdSpan.Plain("both"))) })
        assertTrue(spans.any { it == MdSpan.Strike(listOf(MdSpan.Plain("old"))) })
        assertTrue(spans.any { it == MdSpan.InlineCode("code_val") })
        assertTrue(spans.any { it is MdSpan.Plain && it.text.contains("my_var_name") })
    }

    @Test
    fun richMarkdown_allowsOnlyHttpHttpsLinks() {
        val safe = RichMarkdownParser.parseInline("Visit [Docs](https://example.com/guide)")
        assertTrue(safe.any { it == MdSpan.SafeLink(listOf(MdSpan.Plain("Docs")), "https://example.com/guide") })

        val unsafe = RichMarkdownParser.parseInline("Click [Bad](javascript:alert(1))")
        assertFalse(unsafe.any { it is MdSpan.SafeLink })
        assertTrue(unsafe.any { it is MdSpan.Plain && it.text.contains("javascript:alert(1)") })
    }

    @Test
    fun richMarkdown_parsesBlocksIncludingTablesListsQuotesAndStreamingCode() {
        val sample = """
            # Main Title
            Intro **line**

            - First
            - Second

            1. Step one
            2. Step two

            > Important note

            ---

            | Name | Value |
            | --- | --- |
            | A | 1 |
            | B | 2 |

            ```kotlin
            val x = 42
        """.trimIndent()

        val blocks = RichMarkdownParser.parseBlocks(sample)
        assertTrue(blocks.any { it is MdBlock.Heading && it.level == 1 })
        assertTrue(blocks.any { it is MdBlock.Paragraph })
        assertTrue(blocks.any { it is MdBlock.BulletList && it.items.size == 2 })
        assertTrue(blocks.any { it is MdBlock.OrderedList && it.items.size == 2 })
        assertTrue(blocks.any { it is MdBlock.Blockquote })
        assertTrue(blocks.any { it === MdBlock.Divider })
        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        assertEquals(2, table.headers.size)
        assertEquals(2, table.rows.size)
        val code = blocks.filterIsInstance<MdBlock.CodeBlock>().single()
        assertEquals("kotlin", code.lang)
        assertTrue(code.code.contains("val x = 42"))
    }

    @Test
    fun updateThrottle_enforcesDailyMuteAndLocalOnlyPrivacy() {
        val today = "2026-12-21"
        val tomorrow = "2026-12-22"

        assertTrue(UpdateThrottleTracker.shouldRunAutoCheck("STANDARD"))
        assertTrue(UpdateThrottleTracker.shouldRunAutoCheck("CUSTOM"))
        assertFalse(UpdateThrottleTracker.shouldRunAutoCheck("LOCAL_ONLY"))

        // Without "Don't show me today", popup re-appears on launch whenever a remote release exists
        assertTrue(
            UpdateThrottleTracker.shouldShowDailyUpdatePopup(
                suppressedDate = null,
                todayDate = today,
                hasNewRemoteRelease = true,
                justUpgradedLocally = false,
            ),
        )
        // Suppressed on the same calendar day
        assertFalse(
            UpdateThrottleTracker.shouldShowDailyUpdatePopup(
                suppressedDate = today,
                todayDate = today,
                hasNewRemoteRelease = true,
                justUpgradedLocally = false,
            ),
        )
        // Re-appears automatically on the next day
        assertTrue(
            UpdateThrottleTracker.shouldShowDailyUpdatePopup(
                suppressedDate = today,
                todayDate = tomorrow,
                hasNewRemoteRelease = true,
                justUpgradedLocally = false,
            ),
        )
        // When no remote release or local upgrade exists, popup stays hidden
        assertFalse(
            UpdateThrottleTracker.shouldShowDailyUpdatePopup(
                suppressedDate = null,
                todayDate = today,
                hasNewRemoteRelease = false,
                justUpgradedLocally = false,
            ),
        )
        // Local upgrade popup shows when not suppressed for today
        assertTrue(
            UpdateThrottleTracker.shouldShowDailyUpdatePopup(
                suppressedDate = null,
                todayDate = today,
                hasNewRemoteRelease = false,
                justUpgradedLocally = true,
            ),
        )
        // Notification sent once per remote tag (param order: lastNotifiedTag, candidateTag)
        assertTrue(UpdateThrottleTracker.shouldSendUpdateNotification(null, "v1.7.2"))
        assertFalse(UpdateThrottleTracker.shouldSendUpdateNotification("v1.7.2", "v1.7.2"))
        assertTrue(UpdateThrottleTracker.shouldSendUpdateNotification("v1.7.2", "v1.7.3"))
    }

    @Test
    fun externalStorageHelper_createsAllSubfoldersAndCountsFiles() {
        val tempRoot = Files.createTempDirectory("neuron_ext_test").toFile()
        try {
            val backupFile = File(File(tempRoot, "backups"), "snap.json").apply {
                parentFile?.mkdirs()
                writeText("{\"ok\":true}")
            }
            val snap = AppExternalStorageHelper.inspectDirectory(tempRoot)
            assertTrue(snap.available)
            assertEquals(listOf("backups", "exports", "models_gguf", "logs", "updates"), snap.folders.map { it.name })
            assertEquals(1, snap.totalFiles)
            assertEquals(backupFile.length(), snap.totalBytes)
            assertTrue(File(tempRoot, "exports").isDirectory)
            assertTrue(File(tempRoot, "models_gguf").isDirectory)
            assertTrue(File(tempRoot, "logs").isDirectory)
            assertTrue(File(tempRoot, "updates").isDirectory)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun versionMetadataAndChangelogAndLanguage_matchV150Spec() {
        assertEquals(
            "0B:2E:74:AC:78:4D:16:7D:70:41:17:02:CF:D4:B2:82:D0:61:DB:A4:1B:D3:92:25:E8:D5:BB:36:83:29:E4:A9",
            AppVersionMetadata.EXPECTED_DEBUG_SHA256,
        )
        val v150 = AppChangelogRegistry.forVersion("1.5.0")
        assertNotNull(v150)
        assertEquals(5, v150!!.versionCode)
        assertTrue(v150.highlights(isIndonesian = true).isNotEmpty())
        assertTrue(v150.highlights(isIndonesian = false).isNotEmpty())

        assertEquals(AppLanguage.INDONESIAN, AppLanguage.fromCode("id"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode("en"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromCode("unknown"))
        assertTrue(AppLanguage.INDONESIAN.isIndonesianActive(Locale.ENGLISH))
        assertFalse(AppLanguage.ENGLISH.isIndonesianActive(Locale.forLanguageTag("id")))
    }

    @Test
    fun neuronViewModel_initializesWithoutInitOrderRace() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val container = AppContainer(ctx)
        val vm = NeuronViewModel(container)
        val store = androidx.lifecycle.ViewModelStore()
        store.put("neuron_test_vm", vm)
        val deadline = System.currentTimeMillis() + 3000L
        while (vm.externalStorage.value == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        assertNotNull(vm.externalStorage.value)
        assertNotNull(vm.deviceResources.value)
        store.clear()
    }
}
