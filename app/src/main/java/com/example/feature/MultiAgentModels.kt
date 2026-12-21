package com.example.feature

import com.example.core.common.newId
import com.example.core.common.nowMillis
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TeamCollaborationMode {
    PIPELINE,
    ROUNDTABLE,
    COORDINATOR,
}

object TeamGuardrails {
    const val TEAMS_KEY = "multi_agent_teams_v1"
    const val SESSIONS_KEY = "multi_agent_sessions_v1"
    const val MAX_ROUNDS_CAP = 5
    const val MAX_CALLS_CAP = 12
    const val MIN_TOKENS_CAP = 256
    const val MAX_TOKENS_CAP = 4096
    const val MAX_SESSIONS_KEEP = 30
    const val MAX_CONTEXT_CHARS = 9000
}

data class TeamMemberRole(
    val id: String = newId(),
    val roleName: String,
    val roleInstructions: String,
    val agentId: String? = null,
    val isCoordinator: Boolean = false,
    val orderIndex: Int = 0,
)

data class TeamConfig(
    val id: String = newId(),
    val name: String,
    val description: String = "",
    val mode: TeamCollaborationMode = TeamCollaborationMode.PIPELINE,
    val members: List<TeamMemberRole> = emptyList(),
    val maxRounds: Int = 2,
    val maxTotalCalls: Int = 6,
    val maxTokensPerTurn: Int = 1024,
    val privacyMode: String = "STANDARD",
    val includeFinalSynthesis: Boolean = true,
    val synthesizerInstructions: String = "",
    val updatedAt: Long = nowMillis(),
) {
    fun normalized(): TeamConfig {
        val cleanRounds = maxRounds.coerceIn(1, TeamGuardrails.MAX_ROUNDS_CAP)
        val cleanCalls = maxTotalCalls.coerceIn(1, TeamGuardrails.MAX_CALLS_CAP)
        val cleanTokens = maxTokensPerTurn.coerceIn(TeamGuardrails.MIN_TOKENS_CAP, TeamGuardrails.MAX_TOKENS_CAP)
        val reindexed = members.mapIndexed { idx, m -> m.copy(orderIndex = idx) }
        return copy(
            name = name.trim(),
            description = description.trim(),
            members = reindexed,
            maxRounds = cleanRounds,
            maxTotalCalls = cleanCalls,
            maxTokensPerTurn = cleanTokens,
        )
    }
}

data class TeamTurnRecord(
    val id: String = newId(),
    val stepIndex: Int,
    val roundNumber: Int,
    val roleName: String,
    val isSynthesis: Boolean = false,
    val modelLabel: String = "",
    val providerName: String = "",
    val content: String = "",
    val status: String = "PENDING", // PENDING, RUNNING, COMPLETED, FAILED, CANCELLED
    val errorMessage: String? = null,
    val latencyMs: Long = 0L,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
)

data class TeamSessionRecord(
    val id: String = newId(),
    val teamId: String,
    val teamName: String,
    val mode: TeamCollaborationMode,
    val mission: String,
    val status: String = "COMPLETED",
    val turns: List<TeamTurnRecord> = emptyList(),
    val finalSummary: String = "",
    val createdAt: Long = nowMillis(),
) {
    val totalTokens: Int get() = turns.sumOf { it.inputTokens + it.outputTokens }
    val totalLatencyMs: Long get() = turns.sumOf { it.latencyMs }
}

data class ActiveTeamRunState(
    val sessionId: String? = null,
    val teamId: String? = null,
    val teamName: String = "",
    val mode: TeamCollaborationMode = TeamCollaborationMode.PIPELINE,
    val mission: String = "",
    val isRunning: Boolean = false,
    val currentStep: Int = 0,
    val maxSteps: Int = 0,
    val activeRoleLabel: String = "",
    val status: String = "IDLE", // IDLE, RUNNING, COMPLETED, CANCELLED, FAILED
    val turns: List<TeamTurnRecord> = emptyList(),
    val finalSummary: String = "",
    val errorBanner: String? = null,
)

object MultiAgentPresets {
    fun builtIns(): List<TeamConfig> = listOf(
        TeamConfig(
            id = "preset_research_crew",
            name = "Tim Riset & Ringkas",
            description = "Pencari fakta, analis kritis, lalu perangkum poin keputusan.",
            mode = TeamCollaborationMode.PIPELINE,
            maxRounds = 1,
            maxTotalCalls = 4,
            maxTokensPerTurn = 1024,
            includeFinalSynthesis = true,
            members = listOf(
                TeamMemberRole(
                    id = "pr_1",
                    roleName = "Peneliti",
                    roleInstructions = "Kumpulkan konsep inti, fakta penting, dan asumsi yang perlu diuji. Jawab terstruktur dengan poin jelas.",
                    orderIndex = 0,
                ),
                TeamMemberRole(
                    id = "pr_2",
                    roleName = "Analis Kritis",
                    roleInstructions = "Evaluasi temuan Peneliti, temukan celah logika, risiko, atau sudut pandang yang terlewat.",
                    isCoordinator = true,
                    orderIndex = 1,
                ),
                TeamMemberRole(
                    id = "pr_3",
                    roleName = "Perangkum",
                    roleInstructions = "Gabungkan riset dan kritik menjadi ringkasan singkat yang siap ditindaklanjuti.",
                    orderIndex = 2,
                ),
            ),
        ),
        TeamConfig(
            id = "preset_code_review",
            name = "Tim Coding & Review",
            description = "Arsitek merancang, Developer menulis solusi, Reviewer mengaudit bug.",
            mode = TeamCollaborationMode.PIPELINE,
            maxRounds = 1,
            maxTotalCalls = 4,
            maxTokensPerTurn = 1400,
            includeFinalSynthesis = true,
            members = listOf(
                TeamMemberRole(
                    id = "pc_1",
                    roleName = "Arsitek",
                    roleInstructions = "Pecah kebutuhan teknis menjadi desain modular, kontrak data, dan edge-case utama.",
                    orderIndex = 0,
                ),
                TeamMemberRole(
                    id = "pc_2",
                    roleName = "Developer",
                    roleInstructions = "Susun implementasi yang bersih, aman, dan sesuai rancangan Arsitek.",
                    orderIndex = 1,
                ),
                TeamMemberRole(
                    id = "pc_3",
                    roleName = "Reviewer",
                    roleInstructions = "Periksa bug, celah keamanan, performa, dan berikan saran perbaikan konkret.",
                    isCoordinator = true,
                    orderIndex = 2,
                ),
            ),
        ),
        TeamConfig(
            id = "preset_content_roundtable",
            name = "Tim Diskusi & Editor",
            description = "Diskusi lintas sudut pandang lalu dirapikan menjadi naskah final.",
            mode = TeamCollaborationMode.ROUNDTABLE,
            maxRounds = 2,
            maxTotalCalls = 6,
            maxTokensPerTurn = 900,
            includeFinalSynthesis = true,
            members = listOf(
                TeamMemberRole(
                    id = "pe_1",
                    roleName = "Ahli Strategi",
                    roleInstructions = "Fokus pada tujuan audiens, pesan utama, dan struktur argumen paling kuat.",
                    isCoordinator = true,
                    orderIndex = 0,
                ),
                TeamMemberRole(
                    id = "pe_2",
                    roleName = "Penulis Kreatif",
                    roleInstructions = "Tawarkan gaya bahasa segar, contoh nyata, dan sudut pandang menarik.",
                    orderIndex = 1,
                ),
                TeamMemberRole(
                    id = "pe_3",
                    roleName = "Editor",
                    roleInstructions = "Tajamkan kejelasan, hapus kalimat bertele-tele, dan jaga konsistensi nada.",
                    orderIndex = 2,
                ),
            ),
        ),
    )
}

object MultiAgentCodec {
    fun encodeTeams(teams: List<TeamConfig>): String {
        val arr = JSONArray()
        teams.forEach { t ->
            val memArr = JSONArray()
            t.members.forEach { m ->
                memArr.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("roleName", m.roleName)
                        .put("roleInstructions", m.roleInstructions)
                        .put("agentId", m.agentId ?: JSONObject.NULL)
                        .put("isCoordinator", m.isCoordinator)
                        .put("orderIndex", m.orderIndex),
                )
            }
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("name", t.name)
                    .put("description", t.description)
                    .put("mode", t.mode.name)
                    .put("members", memArr)
                    .put("maxRounds", t.maxRounds)
                    .put("maxTotalCalls", t.maxTotalCalls)
                    .put("maxTokensPerTurn", t.maxTokensPerTurn)
                    .put("privacyMode", t.privacyMode)
                    .put("includeFinalSynthesis", t.includeFinalSynthesis)
                    .put("synthesizerInstructions", t.synthesizerInstructions)
                    .put("updatedAt", t.updatedAt),
            )
        }
        return arr.toString()
    }

    fun decodeTeams(raw: String?): List<TeamConfig> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val mode = runCatching { TeamCollaborationMode.valueOf(o.optString("mode")) }
                        .getOrDefault(TeamCollaborationMode.PIPELINE)
                    val memArr = o.optJSONArray("members") ?: JSONArray()
                    val members = buildList {
                        for (j in 0 until memArr.length()) {
                            val mo = memArr.optJSONObject(j) ?: continue
                            val rn = mo.optString("roleName").trim()
                            if (rn.isEmpty()) continue
                            val aid = if (mo.isNull("agentId")) null else mo.optString("agentId").ifBlank { null }
                            add(
                                TeamMemberRole(
                                    id = mo.optString("id").ifBlank { newId() },
                                    roleName = rn,
                                    roleInstructions = mo.optString("roleInstructions"),
                                    agentId = aid,
                                    isCoordinator = mo.optBoolean("isCoordinator", false),
                                    orderIndex = mo.optInt("orderIndex", j),
                                ),
                            )
                        }
                    }
                    val name = o.optString("name").trim()
                    if (name.isNotEmpty()) {
                        add(
                            TeamConfig(
                                id = o.optString("id").ifBlank { newId() },
                                name = name,
                                description = o.optString("description"),
                                mode = mode,
                                members = members.sortedBy { it.orderIndex },
                                maxRounds = o.optInt("maxRounds", 2),
                                maxTotalCalls = o.optInt("maxTotalCalls", 6),
                                maxTokensPerTurn = o.optInt("maxTokensPerTurn", 1024),
                                privacyMode = o.optString("privacyMode", "STANDARD"),
                                includeFinalSynthesis = o.optBoolean("includeFinalSynthesis", true),
                                synthesizerInstructions = o.optString("synthesizerInstructions"),
                                updatedAt = o.optLong("updatedAt", nowMillis()),
                            ).normalized(),
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeSessions(sessions: List<TeamSessionRecord>): String {
        val arr = JSONArray()
        sessions.take(TeamGuardrails.MAX_SESSIONS_KEEP).forEach { s ->
            val tArr = JSONArray()
            s.turns.forEach { tr ->
                tArr.put(
                    JSONObject()
                        .put("id", tr.id)
                        .put("stepIndex", tr.stepIndex)
                        .put("roundNumber", tr.roundNumber)
                        .put("roleName", tr.roleName)
                        .put("isSynthesis", tr.isSynthesis)
                        .put("modelLabel", tr.modelLabel)
                        .put("providerName", tr.providerName)
                        .put("content", tr.content.take(8000))
                        .put("status", tr.status)
                        .put("errorMessage", tr.errorMessage ?: JSONObject.NULL)
                        .put("latencyMs", tr.latencyMs)
                        .put("inputTokens", tr.inputTokens)
                        .put("outputTokens", tr.outputTokens),
                )
            }
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("teamId", s.teamId)
                    .put("teamName", s.teamName)
                    .put("mode", s.mode.name)
                    .put("mission", s.mission)
                    .put("status", s.status)
                    .put("turns", tArr)
                    .put("finalSummary", s.finalSummary.take(10000))
                    .put("createdAt", s.createdAt),
            )
        }
        return arr.toString()
    }

    fun decodeSessions(raw: String?): List<TeamSessionRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val mode = runCatching { TeamCollaborationMode.valueOf(o.optString("mode")) }
                        .getOrDefault(TeamCollaborationMode.PIPELINE)
                    val tArr = o.optJSONArray("turns") ?: JSONArray()
                    val turns = buildList {
                        for (j in 0 until tArr.length()) {
                            val to = tArr.optJSONObject(j) ?: continue
                            add(
                                TeamTurnRecord(
                                    id = to.optString("id").ifBlank { newId() },
                                    stepIndex = to.optInt("stepIndex", j),
                                    roundNumber = to.optInt("roundNumber", 1),
                                    roleName = to.optString("roleName"),
                                    isSynthesis = to.optBoolean("isSynthesis", false),
                                    modelLabel = to.optString("modelLabel"),
                                    providerName = to.optString("providerName"),
                                    content = to.optString("content"),
                                    status = to.optString("status", "COMPLETED"),
                                    errorMessage = if (to.isNull("errorMessage")) null else to.optString("errorMessage"),
                                    latencyMs = to.optLong("latencyMs", 0L),
                                    inputTokens = to.optInt("inputTokens", 0),
                                    outputTokens = to.optInt("outputTokens", 0),
                                ),
                            )
                        }
                    }
                    add(
                        TeamSessionRecord(
                            id = o.optString("id").ifBlank { newId() },
                            teamId = o.optString("teamId"),
                            teamName = o.optString("teamName"),
                            mode = mode,
                            mission = o.optString("mission"),
                            status = o.optString("status", "COMPLETED"),
                            turns = turns,
                            finalSummary = o.optString("finalSummary"),
                            createdAt = o.optLong("createdAt", nowMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

data class CoordinatorDecision(
    val nextRoleName: String?,
    val instruction: String,
    val shouldFinish: Boolean,
)

object MultiAgentPromptBuilder {
    fun buildMemberSystemPrompt(
        team: TeamConfig,
        member: TeamMemberRole,
        linkedAgentInstructions: String?,
        ragBlock: String?,
    ): String = buildString {
        appendLine("You are acting as the '${member.roleName}' in a multi-agent team named '${team.name}' (${team.mode.name} mode).")
        appendLine("Teammates and roles: ${team.members.joinToString(", ") { it.roleName }}.")
        if (!linkedAgentInstructions.isNullOrBlank()) {
            appendLine()
            appendLine("Base agent persona:")
            appendLine(linkedAgentInstructions.trim())
        }
        if (member.roleInstructions.isNotBlank()) {
            appendLine()
            appendLine("Specific role responsibility:")
            appendLine(member.roleInstructions.trim())
        }
        if (!ragBlock.isNullOrBlank()) {
            appendLine()
            appendLine("Reference knowledge base context:")
            appendLine(ragBlock.trim())
        }
        appendLine()
        appendLine("Respond concisely, stay faithful to your role, build on or constructively critique teammates' prior outputs, and match the user's language.")
    }.trim()

    fun buildMemberUserPrompt(
        mission: String,
        priorTurns: List<TeamTurnRecord>,
        roundNumber: Int,
        coordinatorDirective: String? = null,
    ): String = buildString {
        appendLine("USER MISSION:")
        appendLine(mission.trim())
        if (priorTurns.isNotEmpty()) {
            appendLine()
            appendLine("TEAM PROGRESS SO FAR (Round $roundNumber):")
            val joined = priorTurns
                .filter { it.status == "COMPLETED" && it.content.isNotBlank() }
                .joinToString("\n\n") { "[${it.roleName} · Round ${it.roundNumber}]\n${it.content.trim()}" }
            appendLine(joined.takeLast(TeamGuardrails.MAX_CONTEXT_CHARS))
        }
        if (!coordinatorDirective.isNullOrBlank()) {
            appendLine()
            appendLine("COORDINATOR FOCUS FOR YOU:")
            appendLine(coordinatorDirective.trim())
        }
        appendLine()
        appendLine("Now deliver your contribution strictly from your assigned role.")
    }.trim()

    fun buildCoordinatorPrompt(
        mission: String,
        specialists: List<TeamMemberRole>,
        priorTurns: List<TeamTurnRecord>,
        remainingCalls: Int,
    ): String = buildString {
        appendLine("You coordinate a team of specialist roles to solve the user's mission.")
        appendLine("Available specialist roles:")
        specialists.forEach { appendLine("- ${it.roleName}: ${it.roleInstructions.ifBlank { "Contribute domain expertise." }}") }
        appendLine()
        appendLine("MISSION: ${mission.trim()}")
        if (priorTurns.isNotEmpty()) {
            appendLine()
            appendLine("PRIOR OUTPUTS:")
            val joined = priorTurns
                .filter { it.status == "COMPLETED" }
                .joinToString("\n\n") { "[${it.roleName}]\n${it.content.take(1500)}" }
            appendLine(joined.takeLast(TeamGuardrails.MAX_CONTEXT_CHARS))
        }
        appendLine()
        appendLine("Remaining specialist calls allowed: $remainingCalls.")
        appendLine("Return ONLY valid JSON: {\"nextRole\":\"<exact role name>\",\"instruction\":\"<brief task>\",\"done\":false}")
        appendLine("If the mission already has enough quality input to synthesize, set \"done\":true.")
    }.trim()

    fun parseCoordinatorDecision(
        rawOutput: String,
        specialists: List<TeamMemberRole>,
        fallbackIndex: Int,
    ): CoordinatorDecision {
        val fallbackRole = specialists.getOrNull(fallbackIndex % specialists.size.coerceAtLeast(1))
        val jsonText = extractJsonObject(rawOutput)
        if (jsonText != null) {
            val parsed = runCatching { JSONObject(jsonText) }.getOrNull()
            if (parsed != null) {
                val done = parsed.optBoolean("done", false)
                val requested = parsed.optString("nextRole").trim()
                val matched = specialists.firstOrNull { it.roleName.equals(requested, ignoreCase = true) }
                    ?: specialists.firstOrNull { requested.isNotEmpty() && it.roleName.contains(requested, ignoreCase = true) }
                val instruction = parsed.optString("instruction").trim()
                if (done) return CoordinatorDecision(null, instruction, true)
                if (matched != null) return CoordinatorDecision(matched.roleName, instruction, false)
            }
        }
        return CoordinatorDecision(
            nextRoleName = fallbackRole?.roleName,
            instruction = "",
            shouldFinish = fallbackRole == null,
        )
    }

    fun buildSynthesisPrompt(team: TeamConfig, mission: String, turns: List<TeamTurnRecord>): Pair<String, String> {
        val system = buildString {
            appendLine("You are the final synthesizer for the team '${team.name}'.")
            if (team.synthesizerInstructions.isNotBlank()) {
                appendLine(team.synthesizerInstructions.trim())
            } else {
                appendLine("Produce one clear, unified, actionable final answer combining the best insights and resolving any disagreements.")
            }
            appendLine("Match the user's language and format cleanly with Markdown.")
        }.trim()
        val user = buildString {
            appendLine("ORIGINAL MISSION:")
            appendLine(mission.trim())
            appendLine()
            appendLine("ALL TEAM CONTRIBUTIONS:")
            val transcript = turns
                .filter { it.status == "COMPLETED" && it.content.isNotBlank() }
                .joinToString("\n\n") { "### ${it.roleName} (Round ${it.roundNumber})\n${it.content.trim()}" }
            appendLine(transcript.takeLast(TeamGuardrails.MAX_CONTEXT_CHARS))
        }.trim()
        return system to user
    }

    fun exportSessionMarkdown(session: TeamSessionRecord): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        return buildString {
            appendLine("# ${session.teamName} — Multi-Agent Session")
            appendLine()
            appendLine("- **Mode**: ${session.mode.name}")
            appendLine("- **Status**: ${session.status}")
            appendLine("- **Date**: ${sdf.format(Date(session.createdAt))}")
            appendLine("- **Total Tokens**: ${session.totalTokens}")
            appendLine("- **Total Time**: ${session.totalLatencyMs}ms")
            appendLine()
            appendLine("## Mission")
            appendLine(session.mission)
            appendLine()
            appendLine("---")
            appendLine()
            session.turns.forEach { t ->
                val tag = if (t.isSynthesis) "Final Synthesis" else "Round ${t.roundNumber}"
                appendLine("### ${t.roleName} ($tag)")
                if (t.modelLabel.isNotBlank()) {
                    appendLine("*${t.providerName} · ${t.modelLabel} · ${t.latencyMs}ms · ${t.inputTokens + t.outputTokens} tok*")
                    appendLine()
                }
                appendLine(t.content.ifBlank { "_(${t.status})_" })
                if (!t.errorMessage.isNullOrBlank()) {
                    appendLine()
                    appendLine("> Error: ${t.errorMessage}")
                }
                appendLine()
            }
            if (session.finalSummary.isNotBlank()) {
                appendLine("---")
                appendLine()
                appendLine("## Final Answer")
                appendLine(session.finalSummary)
            }
        }.trim()
    }

    private fun extractJsonObject(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start >= 0 && end > start) return raw.substring(start, end + 1)
        return null
    }
}
