package com.example.engine.memory

import com.example.core.common.TokenEstimator
import com.example.core.database.MemoryEntity
import com.example.core.database.MessageEntity
import com.example.core.domain.ChatTurn
import com.example.core.domain.MessageRole

data class AssembledContext(
    val systemInstruction: String?,
    val turns: List<ChatTurn>,
    val includedMemoryIds: List<String>,
    val estimatedInputTokens: Int,
    val truncatedMessageCount: Int,
)

/**
 * Separates persistent scoped memories from conversation history and RAG knowledge.
 * Enforces context window token budgeting and explicit scope filtering.
 */
object MemoryContextEngine {
    fun assemble(
        baseSystemInstruction: String?,
        memories: List<MemoryEntity>,
        ragContextBlock: String?,
        history: List<MessageEntity>,
        workspaceId: String,
        agentId: String?,
        conversationId: String,
        includeMemory: Boolean,
        contextBudgetTokens: Int = 6000,
    ): AssembledContext {
        val eligibleMemories = if (!includeMemory) {
            emptyList()
        } else {
            memories.filter { mem ->
                mem.isEnabled && when (mem.scope) {
                    "GLOBAL" -> true
                    "WORKSPACE" -> mem.scopeTargetId == null || mem.scopeTargetId == workspaceId
                    "AGENT" -> agentId != null && mem.scopeTargetId == agentId
                    "CONVERSATION" -> mem.scopeTargetId == conversationId
                    else -> false
                }
            }
        }

        val systemParts = mutableListOf<String>()
        if (!baseSystemInstruction.isNullOrBlank()) {
            systemParts.add(baseSystemInstruction.trim())
        }
        val includedIds = mutableListOf<String>()
        if (eligibleMemories.isNotEmpty()) {
            val memBlock = buildString {
                appendLine("[USER_MEMORY_CONTEXT — Persistent preferences explicitly enabled by the user]")
                eligibleMemories.forEach {
                    includedIds.add(it.id)
                    appendLine("- [${it.scope}/${it.category}] ${it.content}")
                }
                appendLine("[END_USER_MEMORY_CONTEXT]")
            }.trim()
            systemParts.add(memBlock)
        }
        if (!ragContextBlock.isNullOrBlank()) {
            systemParts.add(ragContextBlock.trim())
        }

        val systemInstruction = systemParts.joinToString("\n\n").ifBlank { null }
        var usedTokens = systemInstruction?.let { TokenEstimator.estimateTokens(it) } ?: 0
        val usableHistory = history.filter { (it.role == "USER" || it.role == "ASSISTANT") && it.content.isNotBlank() }

        val keptReversed = mutableListOf<ChatTurn>()
        var truncated = 0
        for (msg in usableHistory.asReversed()) {
            val msgTokens = TokenEstimator.estimateTokens(msg.content)
            if (keptReversed.isNotEmpty() && usedTokens + msgTokens > contextBudgetTokens) {
                truncated++
                continue
            }
            usedTokens += msgTokens
            keptReversed.add(
                ChatTurn(
                    role = if (msg.role == "ASSISTANT") MessageRole.ASSISTANT else MessageRole.USER,
                    content = msg.content,
                ),
            )
        }

        return AssembledContext(
            systemInstruction = systemInstruction,
            turns = keptReversed.asReversed(),
            includedMemoryIds = includedIds,
            estimatedInputTokens = usedTokens,
            truncatedMessageCount = truncated,
        )
    }
}
