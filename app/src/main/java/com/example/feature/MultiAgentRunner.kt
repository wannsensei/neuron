package com.example.feature

import com.example.core.common.PricingCatalog
import com.example.core.common.TokenEstimator
import com.example.core.common.newId
import com.example.core.common.nowMillis
import com.example.core.database.AgentEntity
import com.example.core.database.RoutingPolicyEntity
import com.example.core.database.UsageRecordEntity
import com.example.core.database.UserSettingEntity
import com.example.core.domain.ChatRequest
import com.example.core.domain.ChatStreamEvent
import com.example.core.domain.ChatTurn
import com.example.core.domain.InferenceEvent
import com.example.core.domain.InferenceRequest
import com.example.core.domain.MessageRole
import com.example.core.domain.PrivacyMode
import com.example.core.domain.ProviderType
import com.example.core.domain.RuntimeKind
import com.example.core.domain.UsageMetadata
import com.example.engine.router.ModelRouter
import com.example.engine.router.RoutingDecision
import com.example.integrations.providers.OpenAICompatibleProvider
import com.example.integrations.providers.ProviderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

fun NeuronViewModel.saveAgentTeam(rawTeam: TeamConfig) = getDeps().let { d ->
    d.scope.launch {
        val clean = rawTeam.normalized()
        if (clean.name.isBlank() || clean.members.size < 2) {
            d.notify("Team needs a name and at least 2 roles.")
            return@launch
        }
        val list = agentTeams.value.toMutableList()
        val idx = list.indexOfFirst { it.id == clean.id }
        val updated = clean.copy(updatedAt = nowMillis())
        if (idx >= 0) list[idx] = updated else list.add(0, updated)
        d.systemDao.upsertSetting(UserSettingEntity(TeamGuardrails.TEAMS_KEY, MultiAgentCodec.encodeTeams(list)))
        d.notify("Saved team '${updated.name}'.")
    }
}

fun NeuronViewModel.installTeamPreset(preset: TeamConfig) = getDeps().let { d ->
    d.scope.launch {
        val copy = preset.copy(
            id = newId(),
            members = preset.members.mapIndexed { idx, m -> m.copy(id = newId(), orderIndex = idx) },
            updatedAt = nowMillis(),
        ).normalized()
        val list = agentTeams.value.toMutableList()
        list.add(0, copy)
        d.systemDao.upsertSetting(UserSettingEntity(TeamGuardrails.TEAMS_KEY, MultiAgentCodec.encodeTeams(list)))
        d.notify("Added preset '${copy.name}'.")
    }
}

fun NeuronViewModel.duplicateAgentTeam(team: TeamConfig) = getDeps().let { d ->
    d.scope.launch {
        val copy = team.copy(
            id = newId(),
            name = "${team.name} (Copy)",
            members = team.members.mapIndexed { idx, m -> m.copy(id = newId(), orderIndex = idx) },
            updatedAt = nowMillis(),
        ).normalized()
        val list = agentTeams.value.toMutableList()
        list.add(0, copy)
        d.systemDao.upsertSetting(UserSettingEntity(TeamGuardrails.TEAMS_KEY, MultiAgentCodec.encodeTeams(list)))
        d.notify("Duplicated '${team.name}'.")
    }
}

fun NeuronViewModel.deleteAgentTeam(teamId: String) = getDeps().let { d ->
    d.scope.launch {
        val updated = agentTeams.value.filterNot { it.id == teamId }
        d.systemDao.upsertSetting(UserSettingEntity(TeamGuardrails.TEAMS_KEY, MultiAgentCodec.encodeTeams(updated)))
        if (_activeTeamRoomId.value == teamId && !_activeTeamRun.value.isRunning) {
            _activeTeamRoomId.value = null
        }
        d.notify("Team deleted.")
    }
}

fun NeuronViewModel.deleteTeamSession(sessionId: String) = getDeps().let { d ->
    d.scope.launch {
        val updated = teamSessions.value.filterNot { it.id == sessionId }
        d.systemDao.upsertSetting(UserSettingEntity(TeamGuardrails.SESSIONS_KEY, MultiAgentCodec.encodeSessions(updated)))
        d.notify("Session removed.")
    }
}

fun NeuronViewModel.stopTeamRun() {
    teamCancelCall?.invoke()
    teamCancelCall = null
    teamRunJob?.cancel()
    teamRunJob = null
    val current = _activeTeamRun.value
    if (current.isRunning) {
        val fixedTurns = current.turns.map {
            if (it.status == "RUNNING") it.copy(status = "CANCELLED") else it
        }
        _activeTeamRun.value = current.copy(
            isRunning = false,
            activeRoleLabel = "",
            status = "CANCELLED",
            turns = fixedTurns,
        )
        notify("Team run stopped.")
    }
}

fun NeuronViewModel.continueTeamResultInChat(teamName: String, mission: String, finalAnswer: String) {
    val seedDraft = buildString {
        appendLine("Follow up on multi-agent session ($teamName):")
        appendLine("Mission: $mission")
        if (finalAnswer.isNotBlank()) {
            appendLine()
            appendLine("Previous team conclusion:")
            appendLine(finalAnswer.take(1800))
        }
    }.trim()
    createConversation(title = "Follow-up: $teamName".take(42))
    updateChatDraft(seedDraft)
}

fun NeuronViewModel.startTeamRun(rawTeam: TeamConfig, rawMission: String) {
    val mission = rawMission.trim()
    val team = rawTeam.normalized()
    if (mission.isEmpty() || team.members.isEmpty() || _activeTeamRun.value.isRunning) return

    val d = getDeps()
    val sessionId = newId()
    val maxCalls = team.maxTotalCalls
    val hasSynthesis = team.includeFinalSynthesis
    val maxDisplaySteps = maxCalls

    _activeTeamRoomId.value = team.id
    _activeTeamRun.value = ActiveTeamRunState(
        sessionId = sessionId,
        teamId = team.id,
        teamName = team.name,
        mode = team.mode,
        mission = mission,
        isRunning = true,
        currentStep = 0,
        maxSteps = maxDisplaySteps,
        activeRoleLabel = team.members.first().roleName,
        status = "RUNNING",
        turns = emptyList(),
        finalSummary = "",
    )

    teamRunJob?.cancel()
    teamRunJob = d.scope.launch {
        val recordedTurns = mutableListOf<TeamTurnRecord>()
        var callsUsed = 0
        var finalSummary = ""
        var endStatus = "COMPLETED"
        var bannerErr: String? = null

        try {
            val policy = d.providerDao.getRoutingPolicy() ?: RoutingPolicyEntity()
            val allModels = d.providerDao.getAllModels()
            val allProviders = d.providerDao.getAllProviders()
            val privacy = if (team.privacyMode == "LOCAL_ONLY" || policy.privacyMode == "LOCAL_ONLY") {
                PrivacyMode.LOCAL_ONLY
            } else {
                PrivacyMode.STANDARD
            }

            suspend fun persistSession(status: String, summary: String) {
                val rec = TeamSessionRecord(
                    id = sessionId,
                    teamId = team.id,
                    teamName = team.name,
                    mode = team.mode,
                    mission = mission,
                    status = status,
                    turns = recordedTurns.toList(),
                    finalSummary = summary,
                    createdAt = nowMillis(),
                )
                val updated = listOf(rec) + teamSessions.value.filterNot { it.id == sessionId }
                d.systemDao.upsertSetting(
                    UserSettingEntity(
                        TeamGuardrails.SESSIONS_KEY,
                        MultiAgentCodec.encodeSessions(updated.take(TeamGuardrails.MAX_SESSIONS_KEEP)),
                    ),
                )
            }

            suspend fun runSingleTurn(
                roundNumber: Int,
                roleName: String,
                member: TeamMemberRole?,
                systemPrompt: String,
                userPrompt: String,
                isSynthesis: Boolean,
                maxTokens: Int,
            ): TeamTurnRecord {
                val stepIdx = recordedTurns.size
                val turnId = newId()
                val startMs = System.currentTimeMillis()
                val linkedAgent: AgentEntity? = member?.agentId?.let { d.agentDao.getAgentById(it) }

                var turn = TeamTurnRecord(
                    id = turnId,
                    stepIndex = stepIdx,
                    roundNumber = roundNumber,
                    roleName = roleName,
                    isSynthesis = isSynthesis,
                    status = "RUNNING",
                )
                recordedTurns.add(turn)
                _activeTeamRun.value = _activeTeamRun.value.copy(
                    currentStep = recordedTurns.size,
                    activeRoleLabel = roleName,
                    turns = recordedTurns.toList(),
                )

                val requestedModel = linkedAgent?.modelId ?: policy.defaultChatModelId
                val decision = ModelRouter.resolve(
                    requestedModelId = requestedModel,
                    policy = policy,
                    conversationPrivacy = privacy,
                    models = allModels,
                    providers = allProviders,
                    hasImageAttachment = false,
                    hasAudioAttachment = false,
                )

                if (decision is RoutingDecision.Blocked) {
                    turn = turn.copy(
                        status = "FAILED",
                        errorMessage = decision.reason,
                        latencyMs = System.currentTimeMillis() - startMs,
                    )
                    recordedTurns[stepIdx] = turn
                    _activeTeamRun.value = _activeTeamRun.value.copy(turns = recordedTurns.toList())
                    d.logRequest("MULTI_AGENT", "Router", null, "CLOUD_API", "FAILED", null, turn.latencyMs, decision.category, decision.reason)
                    return turn
                }

                decision as RoutingDecision.Selected
                turn = turn.copy(
                    modelLabel = decision.model.displayName,
                    providerName = decision.provider.name,
                )
                recordedTurns[stepIdx] = turn
                _activeTeamRun.value = _activeTeamRun.value.copy(turns = recordedTurns.toList())

                val sb = StringBuilder()
                var usageMeta: UsageMetadata? = null
                var finalStatus = "COMPLETED"
                var errMsg: String? = null
                var httpCode: Int? = null
                var errCat: String? = null

                if (decision.runtimeKind == RuntimeKind.LOCAL_GGUF) {
                    teamCancelCall = {
                        d.scope.launch { d.container.localLlamaRuntime.cancel(turnId) }
                    }
                    d.container.localLlamaRuntime.generate(
                        InferenceRequest(
                            requestId = turnId,
                            modelPathOrId = decision.model.localFilePath.orEmpty(),
                            prompt = userPrompt,
                            systemPrompt = systemPrompt,
                            contextLength = decision.model.contextWindowTokens ?: 2048,
                            maxTokens = maxTokens.coerceAtMost(decision.model.defaultMaxTokens),
                            temperature = (linkedAgent?.temperature ?: decision.model.defaultTemperature).toFloat(),
                        ),
                    ).collect { ev ->
                        when (ev) {
                            is InferenceEvent.TokenDelta -> {
                                sb.append(ev.text)
                                recordedTurns[stepIdx] = turn.copy(content = sb.toString())
                                _activeTeamRun.value = _activeTeamRun.value.copy(turns = recordedTurns.toList())
                            }
                            is InferenceEvent.Cancelled -> finalStatus = "CANCELLED"
                            is InferenceEvent.Failure -> {
                                finalStatus = if (sb.isEmpty()) "FAILED" else "COMPLETED"
                                errMsg = ev.message
                                errCat = ev.category
                            }
                            is InferenceEvent.Completed -> Unit
                        }
                    }
                } else {
                    val pType = runCatching { ProviderType.valueOf(decision.provider.type) }.getOrNull()
                    if (pType == null) {
                        turn = turn.copy(status = "FAILED", errorMessage = "Unknown provider type")
                        recordedTurns[stepIdx] = turn
                        _activeTeamRun.value = _activeTeamRun.value.copy(turns = recordedTurns.toList())
                        return turn
                    }
                    val credId = decision.provider.credentialRefId
                    val apiKey = if (credId != null) {
                        val keyRes = runCatching { d.container.credentialVault.retrieve(credId)?.toString(Charsets.UTF_8) }
                        if (keyRes.isFailure || keyRes.getOrNull() == null) {
                            val msg = "Unable to decrypt API key for '${decision.provider.name}'."
                            turn = turn.copy(status = "FAILED", errorMessage = msg)
                            recordedTurns[stepIdx] = turn
                            _activeTeamRun.value = _activeTeamRun.value.copy(turns = recordedTurns.toList())
                            return turn
                        }
                        keyRes.getOrNull()
                    } else null

                    val adapter = ProviderFactory.create(pType, decision.provider.baseUrl, apiKey)
                    teamCancelCall = {
                        if (adapter is OpenAICompatibleProvider) adapter.cancel(turnId)
                    }
                    adapter.streamChat(
                        ChatRequest(
                            requestId = turnId,
                            modelId = decision.model.externalId,
                            systemInstruction = systemPrompt,
                            messages = listOf(ChatTurn(MessageRole.USER, userPrompt)),
                            temperature = linkedAgent?.temperature ?: decision.model.defaultTemperature,
                            maxTokens = maxTokens,
                            stream = decision.model.supportsStreaming != "UNSUPPORTED",
                        ),
                    ).collect { ev ->
                        when (ev) {
                            is ChatStreamEvent.TextDelta -> {
                                sb.append(ev.delta)
                                recordedTurns[stepIdx] = turn.copy(content = sb.toString())
                                _activeTeamRun.value = _activeTeamRun.value.copy(turns = recordedTurns.toList())
                            }
                            is ChatStreamEvent.Usage -> usageMeta = ev.metadata
                            is ChatStreamEvent.Cancelled -> finalStatus = "CANCELLED"
                            is ChatStreamEvent.Failure -> {
                                finalStatus = if (sb.isEmpty()) "FAILED" else "COMPLETED"
                                errMsg = ev.message
                                httpCode = ev.httpCode
                                errCat = ev.category
                            }
                            else -> Unit
                        }
                    }
                }

                val latency = System.currentTimeMillis() - startMs
                val inTok = usageMeta?.promptTokens ?: TokenEstimator.estimateTokens(systemPrompt + "\n" + userPrompt)
                val outTok = usageMeta?.completionTokens ?: TokenEstimator.estimateTokens(sb.toString())
                val isEst = usageMeta == null || usageMeta!!.isEstimated
                val costPair = PricingCatalog.estimateCostUsd(decision.model.externalId, inTok, outTok)

                turn = turn.copy(
                    content = sb.toString(),
                    status = finalStatus,
                    errorMessage = errMsg,
                    latencyMs = latency,
                    inputTokens = inTok,
                    outputTokens = outTok,
                )
                recordedTurns[stepIdx] = turn
                _activeTeamRun.value = _activeTeamRun.value.copy(turns = recordedTurns.toList())

                d.systemDao.insertUsageRecord(
                    UsageRecordEntity(
                        providerId = decision.provider.id,
                        providerName = decision.provider.name,
                        modelId = decision.model.id,
                        modelName = decision.model.displayName,
                        runtimeKind = decision.runtimeKind.name,
                        inputTokens = inTok,
                        outputTokens = outTok,
                        isEstimatedTokens = isEst,
                        estimatedCostUsd = costPair?.first,
                        pricingAsOf = costPair?.second,
                        latencyMs = latency,
                    ),
                )
                d.logRequest(
                    "MULTI_AGENT",
                    decision.provider.name,
                    decision.model.displayName,
                    decision.runtimeKind.name,
                    if (finalStatus == "COMPLETED") "SUCCESS" else finalStatus,
                    httpCode,
                    latency,
                    errCat,
                    "${team.name} · $roleName: ${errMsg ?: "OK ($outTok tok)"}",
                )
                return turn
            }

            suspend fun loadMemberPromptContext(member: TeamMemberRole): Pair<String?, String?> {
                val linked = member.agentId?.let { d.agentDao.getAgentById(it) }
                val kbIds = member.agentId?.let { d.agentDao.getKnowledgeIdsForAgent(it) }.orEmpty()
                var ragText: String? = null
                if (kbIds.isNotEmpty() && isModuleEnabled("knowledge")) {
                    val hits = d.container.ragRetriever.retrieve(kbIds.first(), mission, sessionId, topK = 3)
                    if (hits.isNotEmpty()) ragText = d.container.ragRetriever.formatContextBlock(hits)
                }
                return linked?.systemInstructions to ragText
            }

            val reserveForSynthesis = if (hasSynthesis && maxCalls >= 2) 1 else 0
            val memberCallBudget = (maxCalls - reserveForSynthesis).coerceAtLeast(1)

            when (team.mode) {
                TeamCollaborationMode.PIPELINE -> {
                    val rounds = team.maxRounds.coerceAtLeast(1)
                    outer@ for (round in 1..rounds) {
                        for (member in team.members) {
                            if (callsUsed >= memberCallBudget) break@outer
                            val (agentPersona, ragBlock) = loadMemberPromptContext(member)
                            val sys = MultiAgentPromptBuilder.buildMemberSystemPrompt(team, member, agentPersona, ragBlock)
                            val usr = MultiAgentPromptBuilder.buildMemberUserPrompt(mission, recordedTurns, round)
                            val result = runSingleTurn(round, member.roleName, member, sys, usr, false, team.maxTokensPerTurn)
                            callsUsed++
                            if (result.status == "CANCELLED") { endStatus = "CANCELLED"; break@outer }
                            if (result.status == "FAILED" && recordedTurns.none { it.status == "COMPLETED" }) {
                                bannerErr = result.errorMessage
                            }
                        }
                    }
                }
                TeamCollaborationMode.ROUNDTABLE -> {
                    val rounds = team.maxRounds.coerceAtLeast(1)
                    outer@ for (round in 1..rounds) {
                        for (member in team.members) {
                            if (callsUsed >= memberCallBudget) break@outer
                            val (agentPersona, ragBlock) = loadMemberPromptContext(member)
                            val sys = MultiAgentPromptBuilder.buildMemberSystemPrompt(team, member, agentPersona, ragBlock)
                            val usr = MultiAgentPromptBuilder.buildMemberUserPrompt(mission, recordedTurns, round)
                            val result = runSingleTurn(round, member.roleName, member, sys, usr, false, team.maxTokensPerTurn)
                            callsUsed++
                            if (result.status == "CANCELLED") { endStatus = "CANCELLED"; break@outer }
                        }
                    }
                }
                TeamCollaborationMode.COORDINATOR -> {
                    val coordinator = team.members.firstOrNull { it.isCoordinator } ?: team.members.first()
                    val specialists = team.members.filterNot { it.id == coordinator.id }.ifEmpty { team.members }
                    var stepCursor = 0
                    while (callsUsed < memberCallBudget) {
                        val remainingForSpecialists = memberCallBudget - callsUsed
                        if (remainingForSpecialists <= 1) break
                        val routePrompt = MultiAgentPromptBuilder.buildCoordinatorPrompt(
                            mission, specialists, recordedTurns, remainingForSpecialists - 1,
                        )
                        val decisionTurn = runSingleTurn(
                            roundNumber = stepCursor + 1,
                            roleName = "${coordinator.roleName} (Routing)",
                            member = coordinator,
                            systemPrompt = "You are a concise multi-agent coordinator. Respond only with JSON.",
                            userPrompt = routePrompt,
                            isSynthesis = false,
                            maxTokens = 256,
                        )
                        callsUsed++
                        if (decisionTurn.status == "CANCELLED") { endStatus = "CANCELLED"; break }
                        val decision = MultiAgentPromptBuilder.parseCoordinatorDecision(
                            decisionTurn.content, specialists, stepCursor,
                        )
                        if (decision.shouldFinish || decision.nextRoleName == null) break
                        val chosen = specialists.firstOrNull { it.roleName == decision.nextRoleName } ?: specialists.first()
                        val (agentPersona, ragBlock) = loadMemberPromptContext(chosen)
                        val sys = MultiAgentPromptBuilder.buildMemberSystemPrompt(team, chosen, agentPersona, ragBlock)
                        val usr = MultiAgentPromptBuilder.buildMemberUserPrompt(mission, recordedTurns, stepCursor + 1, decision.instruction)
                        val workerTurn = runSingleTurn(stepCursor + 1, chosen.roleName, chosen, sys, usr, false, team.maxTokensPerTurn)
                        callsUsed++
                        stepCursor++
                        if (workerTurn.status == "CANCELLED") { endStatus = "CANCELLED"; break }
                    }
                }
            }

            if (endStatus != "CANCELLED" && hasSynthesis && recordedTurns.any { it.status == "COMPLETED" }) {
                val (synSys, synUsr) = MultiAgentPromptBuilder.buildSynthesisPrompt(team, mission, recordedTurns)
                val synthRole = team.members.firstOrNull { it.isCoordinator }?.roleName ?: "Perangkum"
                val synthTurn = runSingleTurn(
                    roundNumber = team.maxRounds,
                    roleName = synthRole,
                    member = team.members.firstOrNull { it.isCoordinator },
                    systemPrompt = synSys,
                    userPrompt = synUsr,
                    isSynthesis = true,
                    maxTokens = team.maxTokensPerTurn,
                )
                if (synthTurn.status == "COMPLETED") {
                    finalSummary = synthTurn.content
                } else if (synthTurn.status == "CANCELLED") {
                    endStatus = "CANCELLED"
                }
            } else if (finalSummary.isBlank()) {
                finalSummary = recordedTurns.lastOrNull { it.status == "COMPLETED" }?.content.orEmpty()
            }

            if (recordedTurns.isNotEmpty() && recordedTurns.all { it.status == "FAILED" }) {
                endStatus = "FAILED"
                bannerErr = recordedTurns.firstOrNull()?.errorMessage ?: "All agent turns failed."
            }

            persistSession(endStatus, finalSummary)
        } catch (_: CancellationException) {
            endStatus = "CANCELLED"
            if (recordedTurns.isNotEmpty()) {
                val fixed = recordedTurns.map { if (it.status == "RUNNING") it.copy(status = "CANCELLED") else it }
                recordedTurns.clear()
                recordedTurns.addAll(fixed)
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    val rec = TeamSessionRecord(
                        id = sessionId,
                        teamId = team.id,
                        teamName = team.name,
                        mode = team.mode,
                        mission = mission,
                        status = "CANCELLED",
                        turns = recordedTurns.toList(),
                        finalSummary = recordedTurns.lastOrNull { it.status == "COMPLETED" }?.content.orEmpty(),
                        createdAt = nowMillis(),
                    )
                    val updated = listOf(rec) + teamSessions.value.filterNot { it.id == sessionId }
                    d.systemDao.upsertSetting(
                        UserSettingEntity(
                            TeamGuardrails.SESSIONS_KEY,
                            MultiAgentCodec.encodeSessions(updated.take(TeamGuardrails.MAX_SESSIONS_KEEP)),
                        ),
                    )
                }
            }
        } catch (t: Throwable) {
            endStatus = "FAILED"
            bannerErr = t.message ?: "Multi-agent execution error."
        } finally {
            teamCancelCall = null
            _activeTeamRun.value = _activeTeamRun.value.copy(
                isRunning = false,
                activeRoleLabel = "",
                status = endStatus,
                turns = recordedTurns.toList(),
                finalSummary = finalSummary,
                errorBanner = bannerErr,
            )
        }
    }
}
