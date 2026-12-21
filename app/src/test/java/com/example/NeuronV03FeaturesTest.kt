package com.example

import com.example.core.database.ConversationEntity
import com.example.core.database.MessageBranchEntity
import com.example.core.database.MessageEntity
import com.example.core.database.UsageRecordEntity
import com.example.core.database.WorkflowStepEntity
import com.example.feature.AnalyticsAggregator
import com.example.feature.AnalyticsRange
import com.example.feature.ChatBranchResolver
import com.example.feature.ChatMarkdownExporter
import com.example.feature.GlobalChatSearcher
import com.example.feature.PromptLibraryCodec
import com.example.feature.PromptTemplate
import com.example.feature.WorkflowStepHelper
import com.example.integrations.providers.ProviderPresetCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuronV03FeaturesTest {

    @Test
    fun branchResolver_keepsLegacyUnlinkedMessagesLinear() {
        val msgs = listOf(
            MessageEntity(id = "m1", conversationId = "c1", role = "USER", content = "hi", createdAt = 100L),
            MessageEntity(id = "m2", conversationId = "c1", role = "ASSISTANT", content = "hello", createdAt = 200L),
        )
        val resolved = ChatBranchResolver.resolveActivePath(msgs, emptyList())
        assertEquals(listOf("m1", "m2"), resolved.map { it.message.id })
        assertTrue(resolved.all { it.siblingIds.size == 1 })
    }

    @Test
    fun branchResolver_switchesBetweenAssistantSiblings() {
        val u1 = MessageEntity(id = "u1", conversationId = "c1", role = "USER", content = "q", createdAt = 10L)
        val a1 = MessageEntity(id = "a1", conversationId = "c1", parentMessageId = "u1", branchIndex = 0, role = "ASSISTANT", content = "v1", createdAt = 20L)
        val a2 = MessageEntity(id = "a2", conversationId = "c1", parentMessageId = "u1", branchIndex = 1, role = "ASSISTANT", content = "v2", createdAt = 30L)
        val sel = listOf(MessageBranchEntity(id = "c1_u1", conversationId = "c1", parentMessageId = "u1", activeChildMessageId = "a1"))

        val pathFirst = ChatBranchResolver.resolveActivePath(listOf(u1, a1, a2), sel)
        assertEquals(listOf("u1", "a1"), pathFirst.map { it.message.id })
        assertEquals(0, pathFirst[1].activeSiblingIndex)
        assertEquals(2, pathFirst[1].siblingIds.size)

        val pathDefault = ChatBranchResolver.resolveActivePath(listOf(u1, a1, a2), emptyList())
        assertEquals(listOf("u1", "a2"), pathDefault.map { it.message.id })
        assertEquals(1, pathDefault[1].activeSiblingIndex)
    }

    @Test
    fun globalSearch_findsMatchesInTitlesAndBodies() {
        val c1 = ConversationEntity(id = "c1", title = "Roadmap Notes")
        val c2 = ConversationEntity(id = "c2", title = "Daily Chat")
        val msgs = listOf(
            MessageEntity(id = "m1", conversationId = "c2", role = "USER", content = "Check the kotlin build config"),
            MessageEntity(id = "m2", conversationId = "c2", role = "ASSISTANT", content = "Sure, kotlin gradle works."),
        )

        val hits = GlobalChatSearcher.search(listOf(c1, c2), msgs, "kotlin")
        assertEquals(1, hits.size)
        assertEquals("c2", hits[0].conversation.id)
        assertEquals(2, hits[0].matchCount)
        assertNotNull(hits[0].snippet)

        val blankHits = GlobalChatSearcher.search(listOf(c1, c2), msgs, "   ")
        assertEquals(2, blankHits.size)
    }

    @Test
    fun markdownExporter_formatsConversationAndMessages() {
        val conv = ConversationEntity(id = "c1", title = "Sprint Plan", modelId = "gpt-test")
        val msgs = listOf(
            MessageEntity(id = "m1", conversationId = "c1", role = "USER", content = "List steps"),
            MessageEntity(id = "m2", conversationId = "c1", role = "ASSISTANT", content = "1. Build\n2. Verify", modelId = "gpt-test"),
        )
        val md = ChatMarkdownExporter.formatConversation(conv, msgs, "GPT Test")
        assertTrue(md.contains("# Sprint Plan"))
        assertTrue(md.contains("GPT Test"))
        assertTrue(md.contains("### User"))
        assertTrue(md.contains("### Assistant"))
        assertTrue(md.contains("List steps"))
    }

    @Test
    fun promptLibraryCodec_roundTripsAndFiltersSlashQueries() {
        val custom = listOf(
            PromptTemplate(id = "p1", command = " /Brief! ", title = "Brief", content = "Keep it short", category = "Writing", isPinned = true),
            PromptTemplate(id = "p2", command = "sql", title = "SQL Query", content = "Write SQL", category = "Coding", isPinned = false),
        )
        val encoded = PromptLibraryCodec.encode(custom)
        val decoded = PromptLibraryCodec.decode(encoded)
        assertEquals(2, decoded.size)
        assertEquals("brief", decoded[0].command)

        val matches = PromptLibraryCodec.matchSlashQuery("/br", decoded)
        assertEquals(listOf("brief"), matches.map { it.command })
        assertTrue(PromptLibraryCodec.matchSlashQuery("plain text", decoded).isEmpty())
    }

    @Test
    fun analyticsAggregator_filtersByTimeRangeAndGroupsByModel() {
        val now = 1_750_000_000_000L
        val oneDay = 24L * 60L * 60L * 1000L
        val records = listOf(
            UsageRecordEntity(id = "u1", providerId = "p1", providerName = "ProvA", modelId = "m1", modelName = "Model1", runtimeKind = "CLOUD_API", inputTokens = 100, outputTokens = 50, isEstimatedTokens = false, estimatedCostUsd = 0.01, pricingAsOf = null, latencyMs = 200, timestamp = now - 1000),
            UsageRecordEntity(id = "u2", providerId = "p1", providerName = "ProvA", modelId = "m1", modelName = "Model1", runtimeKind = "CLOUD_API", inputTokens = 200, outputTokens = 100, isEstimatedTokens = true, estimatedCostUsd = 0.02, pricingAsOf = null, latencyMs = 400, timestamp = now - (3 * oneDay)),
            UsageRecordEntity(id = "u3", providerId = "p2", providerName = "ProvB", modelId = "m2", modelName = "Model2", runtimeKind = "CLOUD_API", inputTokens = 50, outputTokens = 50, isEstimatedTokens = false, estimatedCostUsd = 0.005, pricingAsOf = null, latencyMs = 100, timestamp = now - (14 * oneDay)),
        )

        val allSnap = AnalyticsAggregator.compute(records, AnalyticsRange.ALL, now)
        assertEquals(550, allSnap.totalTokens)
        assertEquals(2, allSnap.breakdown.size)
        assertEquals("ProvA · Model1", allSnap.breakdown[0].label)

        val weekSnap = AnalyticsAggregator.compute(records, AnalyticsRange.WEEK, now)
        assertEquals(2, weekSnap.requestCount)
        assertEquals(450, weekSnap.totalTokens)

        val todaySnap = AnalyticsAggregator.compute(records, AnalyticsRange.TODAY, now)
        assertEquals(1, todaySnap.requestCount)
        assertEquals(150, todaySnap.totalTokens)
    }

    @Test
    fun workflowStepHelper_reordersAndDuplicatesWithUniqueIds() {
        val steps = listOf(
            WorkflowStepEntity(id = "s1", workflowId = "w1", orderIndex = 0, name = "Step A", stepType = "TOOL"),
            WorkflowStepEntity(id = "s2", workflowId = "w1", orderIndex = 1, name = "Step B", stepType = "AGENT"),
        )
        val moved = WorkflowStepHelper.moveStep(steps, 0, 1)
        assertEquals(listOf("s2", "s1"), moved.map { it.id })
        assertEquals(listOf(0, 1), moved.map { it.orderIndex })

        val duped = WorkflowStepHelper.duplicateStep(moved, 0)
        assertEquals(3, duped.size)
        assertNotEquals(duped[0].id, duped[1].id)
        assertEquals(listOf(0, 1, 2), duped.map { it.orderIndex })
    }

    @Test
    fun providerPresets_includeNewOneTapHttpsEntries() {
        val required = listOf("100milionseek", "deepseek", "qwen", "together", "fireworks")
        val byId = ProviderPresetCatalog.presets.associateBy { it.id }
        required.forEach { id ->
            val preset = byId[id]
            assertNotNull("Missing preset $id", preset)
            assertTrue(preset!!.defaultBaseUrl.startsWith("https://"))
        }
    }
}
