package com.example

import com.example.feature.MultiAgentCodec
import com.example.feature.MultiAgentPresets
import com.example.feature.MultiAgentPromptBuilder
import com.example.feature.TeamCollaborationMode
import com.example.feature.TeamConfig
import com.example.feature.TeamGuardrails
import com.example.feature.TeamMemberRole
import com.example.feature.TeamSessionRecord
import com.example.feature.TeamTurnRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiAgentTeamsTest {

    @Test
    fun teamCodec_roundTripsAndEnforcesHardCaps() {
        val raw = TeamConfig(
            id = "t1",
            name = "  Custom Crew  ",
            mode = TeamCollaborationMode.COORDINATOR,
            maxRounds = 99,
            maxTotalCalls = 50,
            maxTokensPerTurn = 99999,
            members = listOf(
                TeamMemberRole(id = "m1", roleName = "Strategist", roleInstructions = "Plan steps", isCoordinator = true, orderIndex = 5),
                TeamMemberRole(id = "m2", roleName = "Builder", roleInstructions = "Write output", orderIndex = 9),
            ),
        )
        val encoded = MultiAgentCodec.encodeTeams(listOf(raw))
        val decoded = MultiAgentCodec.decodeTeams(encoded)
        assertEquals(1, decoded.size)
        val team = decoded[0]
        assertEquals("Custom Crew", team.name)
        assertEquals(TeamCollaborationMode.COORDINATOR, team.mode)
        assertEquals(TeamGuardrails.MAX_ROUNDS_CAP, team.maxRounds)
        assertEquals(TeamGuardrails.MAX_CALLS_CAP, team.maxTotalCalls)
        assertEquals(TeamGuardrails.MAX_TOKENS_CAP, team.maxTokensPerTurn)
        assertEquals(listOf(0, 1), team.members.map { it.orderIndex })
    }

    @Test
    fun presets_coverPipelineAndRoundtableWithValidRoles() {
        val presets = MultiAgentPresets.builtIns()
        assertTrue(presets.size >= 3)
        presets.forEach { p ->
            assertTrue(p.members.size >= 2)
            assertTrue(p.maxRounds in 1..TeamGuardrails.MAX_ROUNDS_CAP)
            assertTrue(p.maxTotalCalls in 1..TeamGuardrails.MAX_CALLS_CAP)
        }
    }

    @Test
    fun coordinatorParser_handlesValidJsonAndFallsBackSafely() {
        val roles = listOf(
            TeamMemberRole(id = "r1", roleName = "Peneliti", roleInstructions = "Cari fakta"),
            TeamMemberRole(id = "r2", roleName = "Reviewer", roleInstructions = "Audit hasil"),
        )
        val jsonDecision = MultiAgentPromptBuilder.parseCoordinatorDecision(
            rawOutput = "Sure! {\"nextRole\":\"Reviewer\",\"instruction\":\"Periksa argumen\",\"done\":false}",
            specialists = roles,
            fallbackIndex = 0,
        )
        assertFalse(jsonDecision.shouldFinish)
        assertEquals("Reviewer", jsonDecision.nextRoleName)
        assertEquals("Periksa argumen", jsonDecision.instruction)

        val doneDecision = MultiAgentPromptBuilder.parseCoordinatorDecision(
            rawOutput = "{\"nextRole\":\"\",\"instruction\":\"\",\"done\":true}",
            specialists = roles,
            fallbackIndex = 0,
        )
        assertTrue(doneDecision.shouldFinish)

        val fallback = MultiAgentPromptBuilder.parseCoordinatorDecision(
            rawOutput = "not json at all",
            specialists = roles,
            fallbackIndex = 1,
        )
        assertFalse(fallback.shouldFinish)
        assertEquals("Reviewer", fallback.nextRoleName)
    }

    @Test
    fun sessionCodec_andMarkdownExport_preserveTurnsAndFinalSummary() {
        val session = TeamSessionRecord(
            id = "s1",
            teamId = "t1",
            teamName = "Tim Riset",
            mode = TeamCollaborationMode.PIPELINE,
            mission = "Rancang peluncuran fitur baru",
            status = "COMPLETED",
            turns = listOf(
                TeamTurnRecord(
                    id = "tr1",
                    stepIndex = 0,
                    roundNumber = 1,
                    roleName = "Peneliti",
                    modelLabel = "Model A",
                    providerName = "ProvA",
                    content = "Poin riset utama",
                    status = "COMPLETED",
                    latencyMs = 300,
                    inputTokens = 100,
                    outputTokens = 80,
                ),
            ),
            finalSummary = "Kesimpulan akhir tim.",
        )
        val decoded = MultiAgentCodec.decodeSessions(MultiAgentCodec.encodeSessions(listOf(session)))
        assertEquals(1, decoded.size)
        assertEquals(180, decoded[0].totalTokens)

        val md = MultiAgentPromptBuilder.exportSessionMarkdown(decoded[0])
        assertTrue(md.contains("# Tim Riset — Multi-Agent Session"))
        assertTrue(md.contains("Rancang peluncuran fitur baru"))
        assertTrue(md.contains("### Peneliti (Round 1)"))
        assertTrue(md.contains("Kesimpulan akhir tim."))
    }

    @Test
    fun promptBuilder_includesRolePersonaAndPriorProgress() {
        val team = MultiAgentPresets.builtIns().first()
        val sys = MultiAgentPromptBuilder.buildMemberSystemPrompt(
            team = team,
            member = team.members[1],
            linkedAgentInstructions = "Be strictly analytical.",
            ragBlock = "Doc snippet 1",
        )
        assertTrue(sys.contains("Analis Kritis"))
        assertTrue(sys.contains("Be strictly analytical."))
        assertTrue(sys.contains("Doc snippet 1"))

        val usr = MultiAgentPromptBuilder.buildMemberUserPrompt(
            mission = "Evaluate plan",
            priorTurns = listOf(
                TeamTurnRecord(stepIndex = 0, roundNumber = 1, roleName = "Peneliti", content = "Findings here", status = "COMPLETED"),
            ),
            roundNumber = 1,
            coordinatorDirective = "Focus on risks",
        )
        assertTrue(usr.contains("Findings here"))
        assertTrue(usr.contains("Focus on risks"))
    }
}
