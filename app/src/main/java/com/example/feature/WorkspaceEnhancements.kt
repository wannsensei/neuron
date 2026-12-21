package com.example.feature

import com.example.core.common.newId
import com.example.core.database.ConversationEntity
import com.example.core.database.MessageBranchEntity
import com.example.core.database.MessageEntity
import com.example.core.database.UsageRecordEntity
import com.example.core.database.WorkflowStepEntity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ============================================================
// 1. Non-destructive Chat Branching Resolver
// ============================================================

data class ResolvedBranchNode(
    val message: MessageEntity,
    val parentKey: String,
    val siblingIds: List<String>,
    val activeSiblingIndex: Int,
)

object ChatBranchResolver {
    const val ROOT_KEY = "__ROOT__"

    /**
     * Resolves a linear visible message path from a conversation's message tree.
     * Backward-compatible with legacy linear messages where parentMessageId is null.
     */
    fun resolveActivePath(
        allMessages: List<MessageEntity>,
        branchSelections: List<MessageBranchEntity>,
    ): List<ResolvedBranchNode> {
        if (allMessages.isEmpty()) return emptyList()
        val sorted = allMessages.sortedWith(compareBy<MessageEntity> { it.createdAt }.thenBy { it.branchIndex }.thenBy { it.id })
        val byId = sorted.associateBy { it.id }

        // Detect legacy chats where every message has null parentMessageId (multiple turns created linearly)
        val hasAnyParentLink = sorted.any { it.parentMessageId != null && byId.containsKey(it.parentMessageId) }
        if (!hasAnyParentLink) {
            return sorted.map { msg ->
                ResolvedBranchNode(
                    message = msg,
                    parentKey = ROOT_KEY,
                    siblingIds = listOf(msg.id),
                    activeSiblingIndex = 0,
                )
            }
        }

        val selectionMap = branchSelections.associateBy({ it.parentMessageId }, { it.activeChildMessageId })
        val childrenByParent = mutableMapOf<String, MutableList<MessageEntity>>()
        for (msg in sorted) {
            val key = if (msg.parentMessageId != null && byId.containsKey(msg.parentMessageId)) {
                msg.parentMessageId
            } else {
                ROOT_KEY
            }
            childrenByParent.getOrPut(key) { mutableListOf() }.add(msg)
        }

        val result = mutableListOf<ResolvedBranchNode>()
        val visited = mutableSetOf<String>()
        var currentParentKey = ROOT_KEY

        while (true) {
            val children = childrenByParent[currentParentKey]?.filterNot { it.id in visited } ?: break
            if (children.isEmpty()) break
            val preferredId = selectionMap[currentParentKey]
            val activeIdx = if (preferredId != null) {
                children.indexOfFirst { it.id == preferredId }.takeIf { it >= 0 } ?: children.lastIndex
            } else {
                children.lastIndex
            }
            val chosen = children[activeIdx]
            visited.add(chosen.id)
            result.add(
                ResolvedBranchNode(
                    message = chosen,
                    parentKey = currentParentKey,
                    siblingIds = children.map { it.id },
                    activeSiblingIndex = activeIdx,
                ),
            )
            currentParentKey = chosen.id
        }
        return result
    }
}

// ============================================================
// 2. Global Chat Search
// ============================================================

data class ConversationSearchHit(
    val conversation: ConversationEntity,
    val matchCount: Int,
    val snippet: String?,
)

object GlobalChatSearcher {
    fun search(
        conversations: List<ConversationEntity>,
        allMessages: List<MessageEntity>,
        rawQuery: String,
    ): List<ConversationSearchHit> {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            return conversations.map { ConversationSearchHit(it, 0, null) }
        }
        val messagesByConv = allMessages.groupBy { it.conversationId }
        val hits = mutableListOf<ConversationSearchHit>()
        for (conv in conversations) {
            val titleMatch = conv.title.contains(query, ignoreCase = true)
            val matchedMsgs = messagesByConv[conv.id].orEmpty().filter {
                it.content.contains(query, ignoreCase = true)
            }
            if (titleMatch || matchedMsgs.isNotEmpty()) {
                val snippet = matchedMsgs.firstOrNull()?.let { msg ->
                    buildSnippet(msg.content, query)
                }
                hits.add(
                    ConversationSearchHit(
                        conversation = conv,
                        matchCount = (if (titleMatch) 1 else 0) + matchedMsgs.size,
                        snippet = snippet,
                    ),
                )
            }
        }
        return hits.sortedByDescending { it.matchCount }
    }

    private fun buildSnippet(content: String, query: String, radius: Int = 44): String {
        val idx = content.indexOf(query, ignoreCase = true)
        if (idx < 0) return content.take(90).replace('\n', ' ')
        val start = (idx - radius).coerceAtLeast(0)
        val end = (idx + query.length + radius).coerceAtMost(content.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < content.length) "…" else ""
        return (prefix + content.substring(start, end).replace('\n', ' ').trim() + suffix)
    }
}

// ============================================================
// 3. Markdown Export Formatter
// ============================================================

object ChatMarkdownExporter {
    fun formatConversation(
        conversation: ConversationEntity,
        messages: List<MessageEntity>,
        modelDisplayName: String?,
    ): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        return buildString {
            appendLine("# ${conversation.title}")
            appendLine()
            appendLine("- **Model**: ${modelDisplayName ?: conversation.modelId ?: "Default"}")
            appendLine("- **Privacy**: ${conversation.privacyMode}")
            appendLine("- **Exported**: ${sdf.format(Date())}")
            appendLine("- **Messages**: ${messages.size}")
            appendLine()
            appendLine("---")
            appendLine()
            messages.forEach { msg ->
                val roleLabel = when (msg.role) {
                    "USER" -> "### User"
                    "ASSISTANT" -> {
                        val modelSuffix = msg.modelId?.takeIf { it.isNotBlank() }?.let { " (`$it`)" }.orEmpty()
                        "### Assistant$modelSuffix"
                    }
                    else -> "### ${msg.role}"
                }
                appendLine(roleLabel)
                appendLine("*${sdf.format(Date(msg.createdAt))}*")
                appendLine()
                appendLine(msg.content.ifBlank { "_(empty)_" })
                if (!msg.errorMessage.isNullOrBlank()) {
                    appendLine()
                    appendLine("> Error: ${msg.errorMessage}")
                }
                appendLine()
                appendLine("---")
                appendLine()
            }
        }.trim()
    }
}

// ============================================================
// 4. Prompt Library & Slash Commands (/)
// ============================================================

data class PromptTemplate(
    val id: String = newId(),
    val command: String, // e.g. "ringkas" (displayed as /ringkas)
    val title: String,
    val content: String,
    val category: String = "General",
    val isPinned: Boolean = false,
)

object PromptLibraryCodec {
    const val SETTINGS_KEY = "prompt_library_v1"

    val defaultTemplates: List<PromptTemplate> = listOf(
        PromptTemplate(
            id = "pt_ringkas",
            command = "ringkas",
            title = "Ringkas Poin Utama",
            content = "Ringkas teks berikut menjadi poin-poin utama yang singkat, padat, dan mudah dipindai:\n\n",
            category = "Writing",
            isPinned = true,
        ),
        PromptTemplate(
            id = "pt_jelaskan",
            command = "jelaskan",
            title = "Jelaskan Sederhana",
            content = "Jelaskan topik berikut dengan bahasa sederhana dan contoh nyata sehari-hari:\n\n",
            category = "Learning",
            isPinned = true,
        ),
        PromptTemplate(
            id = "pt_debug",
            command = "debug",
            title = "Analisis & Debug Kode",
            content = "Analisis kode atau pesan error berikut, temukan akar masalahnya, lalu berikan perbaikan yang bersih:\n\n",
            category = "Coding",
            isPinned = true,
        ),
        PromptTemplate(
            id = "pt_terjemahkan",
            command = "terjemahkan",
            title = "Terjemahkan ID ↔ EN",
            content = "Terjemahkan teks berikut secara natural (Indonesia ke Inggris atau sebaliknya) sambil menjaga makna aslinya:\n\n",
            category = "Writing",
            isPinned = false,
        ),
        PromptTemplate(
            id = "pt_rencana",
            command = "rencana",
            title = "Buat Rencana Eksekusi",
            content = "Susun rencana langkah demi langkah beserta prioritas dan potensi risiko untuk tujuan berikut:\n\n",
            category = "Productivity",
            isPinned = false,
        ),
    )

    fun encode(list: List<PromptTemplate>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("command", sanitizeCommand(p.command))
                    .put("title", p.title)
                    .put("content", p.content)
                    .put("category", p.category)
                    .put("isPinned", p.isPinned),
            )
        }
        return arr.toString()
    }

    fun decode(raw: String?): List<PromptTemplate> {
        if (raw.isNullOrBlank()) return defaultTemplates
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val cmd = sanitizeCommand(o.optString("command"))
                    val title = o.optString("title")
                    val content = o.optString("content")
                    if (cmd.isNotBlank() && content.isNotBlank()) {
                        add(
                            PromptTemplate(
                                id = o.optString("id").ifBlank { newId() },
                                command = cmd,
                                title = title.ifBlank { "/$cmd" },
                                content = content,
                                category = o.optString("category").ifBlank { "General" },
                                isPinned = o.optBoolean("isPinned", false),
                            ),
                        )
                    }
                }
            }
        }.getOrDefault(defaultTemplates)
    }

    fun sanitizeCommand(raw: String): String {
        return raw.trim().removePrefix("/").lowercase().replace(Regex("[^a-z0-9_-]"), "")
    }

    fun matchSlashQuery(draft: String, templates: List<PromptTemplate>): List<PromptTemplate> {
        if (!draft.startsWith("/")) return emptyList()
        val token = draft.substringBefore(' ').substringBefore('\n').removePrefix("/").lowercase()
        return templates
            .filter {
                token.isEmpty() ||
                    it.command.contains(token, ignoreCase = true) ||
                    it.title.contains(token, ignoreCase = true) ||
                    it.category.contains(token, ignoreCase = true)
            }
            .sortedWith(compareByDescending<PromptTemplate> { it.isPinned }.thenBy { it.command })
    }
}

// ============================================================
// 5. Analytics Aggregator (Tokens, Latency, Estimated Cost)
// ============================================================

enum class AnalyticsRange { TODAY, WEEK, ALL }

data class ModelUsageBreakdown(
    val label: String,
    val providerName: String,
    val requestCount: Int,
    val inputTokens: Int,
    val outputTokens: Int,
    val totalTokens: Int,
    val estimatedCostUsd: Double,
    val avgLatencyMs: Long,
)

data class AnalyticsSnapshot(
    val requestCount: Int = 0,
    val totalInputTokens: Int = 0,
    val totalOutputTokens: Int = 0,
    val totalTokens: Int = 0,
    val estimatedTokenRequests: Int = 0,
    val totalEstimatedCostUsd: Double = 0.0,
    val avgLatencyMs: Long = 0L,
    val maxLatencyMs: Long = 0L,
    val breakdown: List<ModelUsageBreakdown> = emptyList(),
)

object AnalyticsAggregator {
    fun compute(
        records: List<UsageRecordEntity>,
        range: AnalyticsRange,
        nowMs: Long = System.currentTimeMillis(),
    ): AnalyticsSnapshot {
        val cutoff = when (range) {
            AnalyticsRange.TODAY -> {
                Calendar.getInstance().apply {
                    timeInMillis = nowMs
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
            AnalyticsRange.WEEK -> nowMs - (7L * 24L * 60L * 60L * 1000L)
            AnalyticsRange.ALL -> 0L
        }
        val filtered = records.filter { it.timestamp >= cutoff }
        if (filtered.isEmpty()) return AnalyticsSnapshot()

        val totalIn = filtered.sumOf { it.inputTokens }
        val totalOut = filtered.sumOf { it.outputTokens }
        val avgLat = filtered.map { it.latencyMs }.average().toLong()
        val maxLat = filtered.maxOfOrNull { it.latencyMs } ?: 0L
        val totalCost = filtered.mapNotNull { it.estimatedCostUsd }.sum()
        val estCount = filtered.count { it.isEstimatedTokens }

        val breakdown = filtered
            .groupBy { "${it.providerName} · ${it.modelName}" }
            .map { (key, list) ->
                val prov = list.first().providerName
                val inT = list.sumOf { it.inputTokens }
                val outT = list.sumOf { it.outputTokens }
                ModelUsageBreakdown(
                    label = key,
                    providerName = prov,
                    requestCount = list.size,
                    inputTokens = inT,
                    outputTokens = outT,
                    totalTokens = inT + outT,
                    estimatedCostUsd = list.mapNotNull { it.estimatedCostUsd }.sum(),
                    avgLatencyMs = list.map { it.latencyMs }.average().toLong(),
                )
            }
            .sortedByDescending { it.totalTokens }

        return AnalyticsSnapshot(
            requestCount = filtered.size,
            totalInputTokens = totalIn,
            totalOutputTokens = totalOut,
            totalTokens = totalIn + totalOut,
            estimatedTokenRequests = estCount,
            totalEstimatedCostUsd = totalCost,
            avgLatencyMs = avgLat,
            maxLatencyMs = maxLat,
            breakdown = breakdown,
        )
    }
}

// ============================================================
// 6. Workflow Step Editing Helpers (Reorder & Duplicate)
// ============================================================

object WorkflowStepHelper {
    fun moveStep(steps: List<WorkflowStepEntity>, fromIndex: Int, toIndex: Int): List<WorkflowStepEntity> {
        if (fromIndex !in steps.indices || toIndex !in steps.indices || fromIndex == toIndex) return steps
        val mutable = steps.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return mutable.mapIndexed { idx, s -> s.copy(orderIndex = idx) }
    }

    fun duplicateStep(steps: List<WorkflowStepEntity>, index: Int): List<WorkflowStepEntity> {
        if (index !in steps.indices) return steps
        val src = steps[index]
        val copy = src.copy(
            id = newId(),
            name = "${src.name} (Copy)",
        )
        val mutable = steps.toMutableList()
        mutable.add(index + 1, copy)
        return mutable.mapIndexed { idx, s -> s.copy(orderIndex = idx) }
    }
}
