package com.example

import com.example.feature.ApkPreInstallVerifier
import com.example.feature.AppApkUpdater
import com.example.feature.AppChangelogRegistry
import com.example.feature.AppVersionMetadata
import com.example.ui.components.MdBlock
import com.example.ui.components.MdSpan
import com.example.ui.components.RichMarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuronV160FeaturesTest {

    @Test
    fun richMarkdown_parsesNestedLinksInsideBoldAndComplexInline() {
        // Exact failing snippet from user screenshot:
        val line = "- **Hosting Gratis:** Upload ke **[GitHub Pages](https://pages.github.com/)** atau **[Netlify Drop](https://app.netlify.com/drop)** dan **`index.html`**."
        val blocks = RichMarkdownParser.parseBlocks(line)
        val list = blocks.filterIsInstance<MdBlock.BulletList>().single()
        val spans = list.items.single().spans

        val linksInsideBold = spans.filterIsInstance<MdSpan.Bold>()
            .flatMap { it.children }
            .filterIsInstance<MdSpan.SafeLink>()
        assertEquals(2, linksInsideBold.size)
        assertEquals("https://pages.github.com/", linksInsideBold[0].url)
        assertEquals("https://app.netlify.com/drop", linksInsideBold[1].url)

        val boldWithCode = spans.filterIsInstance<MdSpan.Bold>()
            .flatMap { it.children }
            .filterIsInstance<MdSpan.InlineCode>()
        assertEquals("index.html", boldWithCode.single().code)
    }

    @Test
    fun richMarkdown_autoLinksBareUrlsAndHandlesEscapesAndCheckboxes() {
        val inline = RichMarkdownParser.parseInline("Cek https://pages.github.com/. dan \\*bukan tebal\\*")
        val link = inline.filterIsInstance<MdSpan.SafeLink>().single()
        assertEquals("https://pages.github.com/", link.url)
        assertFalse(inline.any { it is MdSpan.Italic })
        assertTrue(inline.any { it is MdSpan.Plain && it.text.contains("*bukan tebal*") })

        val tasks = RichMarkdownParser.parseBlocks(
            """
            - [x] Setup workflow
              baris lanjutan
              - [ ] Nested task
            - [ ] Finish build
            """.trimIndent(),
        )
        val bulletList = tasks.filterIsInstance<MdBlock.BulletList>().single()
        assertEquals(3, bulletList.items.size)
        assertEquals(true, bulletList.items[0].checked)
        assertEquals(0, bulletList.items[0].indentLevel)
        assertTrue(bulletList.items[0].spans.any { it is MdSpan.Plain && it.text.contains("baris lanjutan") })
        assertEquals(false, bulletList.items[1].checked)
        assertEquals(1, bulletList.items[1].indentLevel)
        assertEquals(false, bulletList.items[2].checked)
    }

    @Test
    fun apkVerifier_enforcesSizePackageVersionAndSigningSha256() {
        val validSha = AppVersionMetadata.EXPECTED_DEBUG_SHA256
        assertNull(
            ApkPreInstallVerifier.validateDownloadMetadata(
                actualSizeBytes = 10_000_000L,
                expectedSizeBytes = 10_000_000L,
                archivePackageName = "com.wannsensei.neuron",
                currentPackageName = "com.wannsensei.neuron",
                archiveVersionCode = 7L,
                currentVersionCode = 6,
                archiveSha256 = validSha,
                expectedSha256 = validSha,
            ),
        )

        // Size mismatch rejected
        assertTrue(
            ApkPreInstallVerifier.validateDownloadMetadata(
                actualSizeBytes = 9_999_999L,
                expectedSizeBytes = 10_000_000L,
                archivePackageName = "com.wannsensei.neuron",
                currentPackageName = "com.wannsensei.neuron",
                archiveVersionCode = 7L,
                currentVersionCode = 6,
                archiveSha256 = validSha,
                expectedSha256 = validSha,
            )!!.contains("size mismatch", ignoreCase = true),
        )

        // Package ID mismatch rejected
        assertTrue(
            ApkPreInstallVerifier.validateDownloadMetadata(
                actualSizeBytes = 10_000_000L,
                expectedSizeBytes = 10_000_000L,
                archivePackageName = "com.other.fake",
                currentPackageName = "com.wannsensei.neuron",
                archiveVersionCode = 7L,
                currentVersionCode = 6,
                archiveSha256 = validSha,
                expectedSha256 = validSha,
            )!!.contains("package ID", ignoreCase = true),
        )

        // Downgrade rejected
        assertTrue(
            ApkPreInstallVerifier.validateDownloadMetadata(
                actualSizeBytes = 10_000_000L,
                expectedSizeBytes = 10_000_000L,
                archivePackageName = "com.wannsensei.neuron",
                currentPackageName = "com.wannsensei.neuron",
                archiveVersionCode = 5L,
                currentVersionCode = 6,
                archiveSha256 = validSha,
                expectedSha256 = validSha,
            )!!.contains("older", ignoreCase = true),
        )

        // Certificate mismatch rejected
        assertTrue(
            ApkPreInstallVerifier.validateDownloadMetadata(
                actualSizeBytes = 10_000_000L,
                expectedSizeBytes = 10_000_000L,
                archivePackageName = "com.wannsensei.neuron",
                currentPackageName = "com.wannsensei.neuron",
                archiveVersionCode = 7L,
                currentVersionCode = 6,
                archiveSha256 = "AA:BB:CC:DD",
                expectedSha256 = validSha,
            )!!.contains("certificate mismatch", ignoreCase = true),
        )
    }

    @Test
    fun apkUpdater_validatesGitHubHttpsDownloadUrlsAndV160Changelog() {
        assertTrue(AppApkUpdater.isSafeApkDownloadUrl("https://github.com/wannsensei/neuron/releases/download/v1.6.0/NEURON.apk"))
        assertTrue(AppApkUpdater.isSafeApkDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset/123/NEURON.apk"))
        assertTrue(AppApkUpdater.isSafeApkDownloadUrl("https://release-assets.githubusercontent.com/NEURON.apk"))
        assertFalse(AppApkUpdater.isSafeApkDownloadUrl("http://github.com/wannsensei/neuron/NEURON.apk"))
        assertFalse(AppApkUpdater.isSafeApkDownloadUrl("https://evil.example.com/NEURON.apk"))
        assertFalse(AppApkUpdater.isSafeApkDownloadUrl(null))

        val v161 = AppChangelogRegistry.entries.first { it.versionName == "1.6.1" }
        assertEquals(7, v161.versionCode)
        assertTrue(v161.highlights(isIndonesian = true).size >= 4)
        assertTrue(v161.highlights(isIndonesian = false).size >= 4)
        assertEquals("1.7.2", AppChangelogRegistry.latest.versionName)
        assertEquals(11, AppChangelogRegistry.latest.versionCode)
    }
}
