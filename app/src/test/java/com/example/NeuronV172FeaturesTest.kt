package com.example

import com.example.core.common.DurationFormatter
import com.example.core.common.TokenEstimator
import com.example.feature.AppChangelogRegistry
import com.example.feature.SemVerComparator
import com.example.integrations.providers.StreamRecoveryHelper
import com.example.integrations.providers.ThinkTagStreamSplitter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NeuronV172FeaturesTest {

    @Test
    fun durationFormatterProducesHumanReadableLabels() {
        assertEquals("0.0s", DurationFormatter.formatLatency(0L))
        assertEquals("0.0s", DurationFormatter.formatLatency(null))
        assertEquals("0.5s", DurationFormatter.formatLatency(480L))
        assertEquals("51.3s", DurationFormatter.formatLatency(51_346L))
        assertEquals("1m", DurationFormatter.formatLatency(60_000L))
        assertEquals("1m 14s", DurationFormatter.formatLatency(74_200L))
    }

    @Test
    fun semVerRolloverFollowsZeroToTenPolicy() {
        assertEquals("1.7.3", SemVerComparator.nextPatchRollover("1.7.2"))
        assertEquals("1.7.10", SemVerComparator.nextPatchRollover("1.7.9"))
        assertEquals("1.8.0", SemVerComparator.nextPatchRollover("1.7.10"))
        assertEquals("0.1.0", SemVerComparator.nextPatchRollover("0.0.10"))
        assertEquals("1.0.0", SemVerComparator.nextPatchRollover("0.10.10"))
        assertTrue(SemVerComparator.isNewer("1.8.0", "1.7.10"))
        assertTrue(SemVerComparator.isNewer("1.7.10", "1.7.2"))
        assertFalse(SemVerComparator.isNewer("1.7.2", "1.7.10"))
    }

    @Test
    fun streamRecoveryHandlesIdleTimeoutAndToolCallsGracefully() {
        assertEquals(60_000L, StreamRecoveryHelper.STREAM_IDLE_TIMEOUT_MS)
        assertTrue(StreamRecoveryHelper.isToolCallFinish("tool_calls"))
        assertTrue(StreamRecoveryHelper.isToolCallFinish("TOOL_USE"))
        assertFalse(StreamRecoveryHelper.isToolCallFinish("stop"))

        val toolOutcomeId = StreamRecoveryHelper.resolveEmptyContentOutcome(
            finishReason = "tool_calls",
            outTokens = 116,
            hasReasoning = true,
            capturedToolName = "read_file",
            isIndonesian = true,
        )
        assertEquals("PARTIAL", toolOutcomeId.status)
        assertTrue(toolOutcomeId.isSoftNotice)
        assertTrue(toolOutcomeId.message.contains("read_file"))
        assertTrue(toolOutcomeId.message.contains("Ulangi tanpa Thinking"))

        val timeoutEn = StreamRecoveryHelper.formatIdleTimeoutMessage(isIndonesian = false, hasPartialContent = false)
        assertTrue(timeoutEn.contains("60s"))
        assertTrue(timeoutEn.contains("Retry without Thinking"))

        assertTrue(StreamRecoveryHelper.shouldShowRecoveryActions("TIMEOUT", null))
        assertTrue(StreamRecoveryHelper.shouldShowRecoveryActions("PARTIAL", "notice"))
        assertFalse(StreamRecoveryHelper.shouldShowRecoveryActions("COMPLETED", null))
    }

    @Test
    fun thinkTagSplitterAndTokenEstimatorWorkAcrossBoundaries() {
        val splitter = ThinkTagStreamSplitter()
        val a = splitter.feed("Intro <thi")
        val b = splitter.feed("nk>Cek logika</TH")
        val c = splitter.feed("INK>Jawab!")
        val tail = splitter.flush()

        assertEquals("Cek logika", a.reasoning + b.reasoning + c.reasoning + tail.reasoning)
        assertEquals("Intro Jawab!", a.text + b.text + c.text + tail.text)

        assertEquals(0, TokenEstimator.estimateTokens(""))
        assertEquals(0, TokenEstimator.estimateTokens("   \n\t "))
        assertEquals(2, TokenEstimator.estimateTokens("hello"))
        assertEquals(
            TokenEstimator.estimateTokensKotlin("Halo dunia apa kabar hari ini"),
            TokenEstimator.estimateTokens("Halo dunia apa kabar hari ini"),
        )
    }

    @Test
    fun changelogLatestMatchesV172Build11() {
        assertEquals("1.7.2", AppChangelogRegistry.latest.versionName)
        assertEquals(11, AppChangelogRegistry.latest.versionCode)
        assertTrue(AppChangelogRegistry.latest.highlights(isIndonesian = true).isNotEmpty())
        assertTrue(AppChangelogRegistry.latest.highlights(isIndonesian = false).isNotEmpty())
    }
}
