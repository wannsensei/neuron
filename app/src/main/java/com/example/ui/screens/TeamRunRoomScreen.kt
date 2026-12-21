package com.example.ui.screens

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.feature.*
import com.example.ui.components.*
import com.example.ui.theme.LocalNeuronColors
import com.example.ui.theme.MonoCodeStyle
import java.util.Locale

@Composable
fun TeamRunRoomScreen(
    viewModel: NeuronViewModel,
    teamId: String,
) {
    val context = LocalContext.current
    val ext = LocalNeuronColors.current
    val teams by viewModel.agentTeams.collectAsStateWithLifecycle()
    val run by viewModel.activeTeamRun.collectAsStateWithLifecycle()
    val team = teams.firstOrNull { it.id == teamId }

    var missionDraft by remember(teamId) { mutableStateOf(if (run.teamId == teamId) run.mission else "") }
    var speakingId by remember { mutableStateOf<String?>(null) }

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) tts?.language = Locale.getDefault()
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { speakingId = null }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { speakingId = null }
        })
        tts = engine
        onDispose { engine.shutdown() }
    }

    val toggleSpeak: (String, String) -> Unit = { id, text ->
        if (speakingId == id) {
            tts?.stop()
            speakingId = null
        } else {
            speakingId = id
            tts?.speak(text.take(2000), TextToSpeech.QUEUE_FLUSH, null, id)
        }
    }

    BackHandler { viewModel.openTeamRoom(null) }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        // Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { viewModel.openTeamRoom(null) }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = team?.name ?: run.teamName.ifBlank { stringResource(R.string.teams_tab_label) },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${(team?.mode ?: run.mode).name} · ${run.status}",
                        style = MonoCodeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        val rec = TeamSessionRecord(
                            id = run.sessionId ?: "export",
                            teamId = run.teamId ?: teamId,
                            teamName = team?.name ?: run.teamName,
                            mode = team?.mode ?: run.mode,
                            mission = run.mission.ifBlank { missionDraft },
                            status = run.status,
                            turns = run.turns,
                            finalSummary = run.finalSummary,
                        )
                        launchMarkdownShare(context, rec.teamName, MultiAgentPromptBuilder.exportSessionMarkdown(rec))
                    },
                    enabled = run.turns.isNotEmpty(),
                    modifier = Modifier.testTag("team_export_md_button"),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.chat_export_markdown))
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            // Mission box
            if (team != null) {
                item {
                    NeuronCard {
                        Text(stringResource(R.string.teams_mission_label), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = missionDraft,
                            onValueChange = { missionDraft = it },
                            placeholder = { Text(stringResource(R.string.teams_mission_hint)) },
                            minLines = 2,
                            maxLines = 5,
                            enabled = !run.isRunning,
                            modifier = Modifier.fillMaxWidth().testTag("team_mission_input"),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${team.members.size} roles · max ${team.maxTotalCalls} calls",
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (run.isRunning) {
                                Button(
                                    onClick = { viewModel.stopTeamRun() },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("team_stop_run_button"),
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.teams_stop))
                                }
                            } else {
                                Button(
                                    onClick = { viewModel.startTeamRun(team, missionDraft) },
                                    enabled = missionDraft.isNotBlank(),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("team_start_run_button"),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.teams_start))
                                }
                            }
                        }
                    }
                }
            }

            // Progress banner
            item {
                AnimatedVisibility(visible = run.isRunning) {
                    NeuronCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                stringResource(R.string.teams_active_role, run.activeRoleLabel),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text("${run.currentStep} / ${run.maxSteps}", style = MonoCodeStyle)
                        }
                        Spacer(Modifier.height(6.dp))
                        val progress = if (run.maxSteps > 0) (run.currentStep.toFloat() / run.maxSteps).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            if (!run.errorBanner.isNullOrBlank()) {
                item {
                    NeuronBanner(
                        icon = Icons.Rounded.ErrorOutline,
                        title = "Team Run Notice",
                        body = run.errorBanner.orEmpty(),
                    )
                }
            }

            // Turn timeline
            if (run.turns.isEmpty() && !run.isRunning) {
                item {
                    NeuronEmptyState(
                        icon = Icons.Rounded.Groups,
                        title = stringResource(R.string.teams_room_empty_title),
                        description = stringResource(R.string.teams_room_empty_body),
                    )
                }
            } else {
                items(run.turns, key = { it.id }) { turn ->
                    var expanded by remember(turn.id) { mutableStateOf(true) }
                    val isSpeaking = speakingId == turn.id
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (turn.isSynthesis) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            1.dp,
                            if (turn.isSynthesis) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    NeuronStatusPill(
                                        label = if (turn.isSynthesis) "★ ${turn.roleName}" else turn.roleName,
                                        containerColor = if (turn.isSynthesis) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = if (turn.isSynthesis) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    NeuronStatusPill(
                                        label = turn.status,
                                        containerColor = when (turn.status) {
                                            "COMPLETED" -> ext.successContainer
                                            "FAILED" -> MaterialTheme.colorScheme.errorContainer
                                            else -> MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        contentColor = when (turn.status) {
                                            "COMPLETED" -> ext.success
                                            "FAILED" -> MaterialTheme.colorScheme.onErrorContainer
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                IconButton(onClick = { expanded = !expanded }) {
                                    Icon(
                                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = "Toggle turn",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            if (turn.modelLabel.isNotBlank()) {
                                Text(
                                    "${turn.providerName} · ${turn.modelLabel} · R${turn.roundNumber} · ${turn.latencyMs}ms · ${turn.inputTokens + turn.outputTokens} tok",
                                    style = MonoCodeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            AnimatedVisibility(visible = expanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (turn.content.isNotBlank()) {
                                        MarkdownMessageText(
                                            content = turn.content,
                                            textColor = MaterialTheme.colorScheme.onSurface,
                                            onCopied = { viewModel.notify(it) },
                                        )
                                    } else if (turn.status == "RUNNING") {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    }
                                    if (!turn.errorMessage.isNullOrBlank()) {
                                        Text(turn.errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    }
                                    if (turn.content.isNotBlank()) {
                                        Row {
                                            IconButton(onClick = {
                                                putPlainClip(context, turn.content)
                                                viewModel.notify("Turn copied.")
                                            }) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { toggleSpeak(turn.id, turn.content) }) {
                                                Icon(
                                                    if (isSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                                                    contentDescription = stringResource(if (isSpeaking) R.string.chat_stop_speaking else R.string.chat_read_aloud),
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Final conclusion card
            if (!run.isRunning && run.finalSummary.isNotBlank()) {
                item {
                    NeuronCard(modifier = Modifier.testTag("team_final_summary_card")) {
                        Text(stringResource(R.string.teams_final_answer), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        MarkdownMessageText(
                            content = run.finalSummary,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopied = { viewModel.notify(it) },
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    viewModel.continueTeamResultInChat(
                                        team?.name ?: run.teamName,
                                        run.mission.ifBlank { missionDraft },
                                        run.finalSummary,
                                    )
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("team_continue_chat_button"),
                            ) {
                                Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.teams_continue_chat))
                            }
                            OutlinedButton(
                                onClick = {
                                    putPlainClip(context, run.finalSummary)
                                    viewModel.notify("Final answer copied.")
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy")
                            }
                        }
                    }
                }
            }
        }
    }
}
