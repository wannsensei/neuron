package com.example

import com.example.feature.AppVersionMetadata
import com.example.feature.GitHubReleaseParser
import com.example.feature.SemVerComparator
import com.example.feature.UpgradeNoticeEvaluator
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
class AppUpdateSupportTest {

    @Test
    fun versionMetadata_reflectsBumpedBuildConfigValues() {
        assertEquals(11, AppVersionMetadata.versionCode)
        assertEquals("1.7.2", AppVersionMetadata.versionName)
        assertEquals("v1.7.2 (11)", AppVersionMetadata.displayLabel)
    }

    @Test
    fun semVerComparator_handlesPrefixesAndPatchVersions() {
        assertTrue(SemVerComparator.isNewer("v1.5.0", "1.4.0"))
        assertTrue(SemVerComparator.isNewer("1.4.1", "v1.4.0"))
        assertTrue(SemVerComparator.isNewer("2.0", "1.9.9"))
        assertFalse(SemVerComparator.isNewer("v1.4.0", "1.4.0"))
        assertFalse(SemVerComparator.isNewer("1.3.9", "1.4.0"))
        assertFalse(SemVerComparator.isNewer("invalid", "1.4.0"))
    }

    @Test
    fun gitHubReleaseParser_acceptsValidHttpsAndRejectsUnsafeUrls() {
        val validJson = """
            {
              "tag_name": "v1.5.0",
              "name": "NEURON v1.5.0",
              "html_url": "https://github.com/wannsensei/neuron/releases/tag/v1.5.0",
              "body": "Bug fixes and improvements",
              "published_at": "2026-12-20T12:00:00Z",
              "assets": [
                {
                  "name": "NEURON-v1.6.0-build6.apk",
                  "browser_download_url": "https://github.com/wannsensei/neuron/releases/download/v1.6.0/NEURON-v1.6.0-build6.apk",
                  "size": 12345678
                }
              ]
            }
        """.trimIndent()

        val parsed = GitHubReleaseParser.parse(validJson)
        assertNotNull(parsed)
        assertEquals("v1.5.0", parsed!!.tagName)
        assertEquals("2026-12-20", parsed.publishedAt)
        assertTrue(parsed.hasApkAsset)
        assertEquals("NEURON-v1.6.0-build6.apk", parsed.apkAssetName)
        assertEquals(
            "https://github.com/wannsensei/neuron/releases/download/v1.6.0/NEURON-v1.6.0-build6.apk",
            parsed.apkDownloadUrl,
        )
        assertEquals(12345678L, parsed.apkSizeBytes)

        val unsafeUrlJson = """
            {
              "tag_name": "v1.5.0",
              "html_url": "http://example.com/fake.apk"
            }
        """.trimIndent()
        assertNull(GitHubReleaseParser.parse(unsafeUrlJson))
        assertNull(GitHubReleaseParser.parse("{bad"))
    }

    @Test
    fun upgradeNoticeEvaluator_detectsAppAndDbUpgrades() {
        assertNull(
            UpgradeNoticeEvaluator.evaluate(
                lastSeenVersionCode = null,
                lastSeenVersionName = null,
                lastSeenDbVersion = null,
                currentVersionCode = 4,
                currentVersionName = "1.4.0",
                currentDbVersion = 1,
            ),
        )
        assertNull(
            UpgradeNoticeEvaluator.evaluate(
                lastSeenVersionCode = 4,
                lastSeenVersionName = "1.4.0",
                lastSeenDbVersion = 1,
                currentVersionCode = 4,
                currentVersionName = "1.4.0",
                currentDbVersion = 1,
            ),
        )
        val appUp = UpgradeNoticeEvaluator.evaluate(1, "1.0", 1, 4, "1.4.0", 1)
        assertNotNull(appUp)
        assertFalse(appUp!!.isDbUpgraded)

        val dbUp = UpgradeNoticeEvaluator.evaluate(4, "1.4.0", 1, 5, "1.5.0", 2)
        assertNotNull(dbUp)
        assertTrue(dbUp!!.isDbUpgraded)
    }
}
