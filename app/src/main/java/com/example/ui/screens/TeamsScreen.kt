package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.common.newId
import com.example.core.database.AgentEntity
import com.example.feature.*
import com.example.ui.components.*
import com.example.ui.theme.MonoCodeStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TeamsTabContent(viewModel: NeuronViewModel) {
    val teams by viewModel.agentTeams.collectAsStateWithLifecycle()
    val sessions by viewModel.teamSessions.collectAsStateWithLifecycle()
    val agents by viewModel.agents.collectAsStateWithLifecycle()

    var showEditor by remember { mutableStateOf(false) }
    var editingTeam by remember { mutableStateOf<TeamConfig?>(null) }
    val presets = remember { MultiAgentPresets.builtIns() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Text(
                stringResource(R.string.teams_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.teams_presets_label), style = MaterialTheme.typography.labelLarge)
                TextButton(
                    onClick = { editingTeam = null; showEditor = true },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("team_create_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.teams_create))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { preset ->
                    AssistChip(
                        onClick = { viewModel.installTeamPreset(preset) },
                        label = { Text(preset.name) },
                        leadingIcon = { Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("team_preset_${preset.id}"),
                    )
                }
            }
        }

        if (teams.isEmpty()) {
            item {
                NeuronEmptyState(
                    icon = Icons.Rounded.Groups,
                    title = stringResource(R.string.teams_empty_title),
                    description = stringResource(R.string.teams_empty_body),
                    actionLabel = stringResource(R.string.teams_create),
                    onAction = { editingTeam = null; showEditor = true },
                    testTag = "teams_empty_create_button",
                )
            }
        } else {
            items(teams, key = { it.id }) { team ->
                TeamConfigCard(
                    team = team,
                    onRun = { viewModel.openTeamRoom(team.id) },
                    onEdit = { editingTeam = team; showEditor = true },
                    onDuplicate = { viewModel.duplicateAgentTeam(team) },
                    onDelete = { viewModel.deleteAgentTeam(team.id) },
                )
            }
        }

        if (sessions.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.teams_history_title), style = MaterialTheme.typography.titleMedium)
            }
            items(sessions.take(10), key = { it.id }) { session ->
                val timeStr = remember(session.createdAt) {
                    SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(session.createdAt))
                }
                NeuronCard(
                    onClick = { viewModel.openSavedTeamSession(session) },
                    modifier = Modifier.testTag("team_session_${session.id}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                session.mission,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${session.teamName} · $timeStr · ${session.totalTokens} tok",
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { viewModel.deleteTeamSession(session.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NeuronStatusPill(label = session.mode.name)
                        NeuronStatusPill(label = session.status)
                    }
                }
            }
        }
    }

    if (showEditor) {
        TeamEditorDialog(
            initial = editingTeam,
            availableAgents = agents,
            onDismiss = { showEditor = false },
            onSave = { config ->
                viewModel.saveAgentTeam(config)
                showEditor = false
            },
        )
    }
}

@Composable
private fun TeamConfigCard(
    team: TeamConfig,
    onRun: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    NeuronCard(modifier = Modifier.testTag("team_card_${team.id}")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(team.name, style = MaterialTheme.typography.titleMedium)
                if (team.description.isNotBlank()) {
                    Text(
                        team.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            NeuronStatusPill(
                label = team.mode.name,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            team.members.forEach { m ->
                NeuronStatusPill(
                    label = if (m.isCoordinator) "★ ${m.roleName}" else m.roleName,
                    containerColor = if (m.isCoordinator) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (m.isCoordinator) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.teams_limits_summary, team.maxRounds, team.maxTotalCalls, team.maxTokensPerTurn),
            style = MonoCodeStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onRun,
                modifier = Modifier.heightIn(min = 48.dp).testTag("team_run_${team.id}"),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.teams_launch))
            }
            Row {
                IconButton(onClick = onDuplicate) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun TeamEditorDialog(
    initial: TeamConfig?,
    availableAgents: List<AgentEntity>,
    onDismiss: () -> Unit,
    onSave: (TeamConfig) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember(initial) { mutableStateOf(initial?.description.orEmpty()) }
    var mode by remember(initial) { mutableStateOf(initial?.mode ?: TeamCollaborationMode.PIPELINE) }
    var maxRounds by remember(initial) { mutableFloatStateOf((initial?.maxRounds ?: 2).toFloat()) }
    var maxCalls by remember(initial) { mutableFloatStateOf((initial?.maxTotalCalls ?: 6).toFloat()) }
    var maxTokens by remember(initial) { mutableFloatStateOf((initial?.maxTokensPerTurn ?: 1024).toFloat()) }
    var localOnly by remember(initial) { mutableStateOf(initial?.privacyMode == "LOCAL_ONLY") }
    var includeSynth by remember(initial) { mutableStateOf(initial?.includeFinalSynthesis ?: true) }
    var synthNote by remember(initial) { mutableStateOf(initial?.synthesizerInstructions.orEmpty()) }
    var members by remember(initial) {
        mutableStateOf(
            initial?.members ?: listOf(
                TeamMemberRole(roleName = "Peneliti", roleInstructions = "Kumpulkan fakta dan konteks inti.", orderIndex = 0),
                TeamMemberRole(roleName = "Reviewer", roleInstructions = "Evaluasi, perbaiki kekurangan, dan beri rekomendasi akhir.", isCoordinator = true, orderIndex = 1),
            ),
        )
    }

    var newRoleName by remember { mutableStateOf("") }
    var newRoleInstr by remember { mutableStateOf("") }
    var newRoleAgentId by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) stringResource(R.string.teams_create) else stringResource(R.string.teams_edit)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.label_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("team_name_input"),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.label_description)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.teams_mode_label), style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TeamCollaborationMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.name) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                Text("Max rounds: ${maxRounds.toInt()} (1–${TeamGuardrails.MAX_ROUNDS_CAP})", style = MaterialTheme.typography.labelMedium)
                Slider(value = maxRounds, onValueChange = { maxRounds = it }, valueRange = 1f..TeamGuardrails.MAX_ROUNDS_CAP.toFloat(), steps = 3)

                Text("Max total calls: ${maxCalls.toInt()} (2–${TeamGuardrails.MAX_CALLS_CAP})", style = MaterialTheme.typography.labelMedium)
                Slider(value = maxCalls, onValueChange = { maxCalls = it }, valueRange = 2f..TeamGuardrails.MAX_CALLS_CAP.toFloat(), steps = 9)

                Text("Max tokens / turn: ${(maxTokens / 128).toInt() * 128}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = maxTokens,
                    onValueChange = { maxTokens = it },
                    valueRange = TeamGuardrails.MIN_TOKENS_CAP.toFloat()..TeamGuardrails.MAX_TOKENS_CAP.toFloat(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.privacy_local_only), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = localOnly, onCheckedChange = { localOnly = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.teams_final_synthesis), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = includeSynth, onCheckedChange = { includeSynth = it })
                }
                if (includeSynth) {
                    OutlinedTextField(
                        value = synthNote,
                        onValueChange = { synthNote = it },
                        label = { Text(stringResource(R.string.teams_synth_hint)) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                HorizontalDivider()
                Text(stringResource(R.string.teams_roles_header, members.size), style = MaterialTheme.typography.titleSmall)
                members.forEachIndexed { idx, m ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                "${idx + 1}. ${m.roleName}" + if (m.isCoordinator) " ★" else "",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            if (m.roleInstructions.isNotBlank()) {
                                Text(m.roleInstructions, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val copy = members.toMutableList()
                                        val tmp = copy[idx]
                                        copy[idx] = copy[idx - 1]
                                        copy[idx - 1] = tmp
                                        members = copy.mapIndexed { i, it -> it.copy(orderIndex = i) }
                                    },
                                    enabled = idx > 0,
                                ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp)) }
                                IconButton(
                                    onClick = {
                                        val copy = members.toMutableList()
                                        val tmp = copy[idx]
                                        copy[idx] = copy[idx + 1]
                                        copy[idx + 1] = tmp
                                        members = copy.mapIndexed { i, it -> it.copy(orderIndex = i) }
                                    },
                                    enabled = idx < members.lastIndex,
                                ) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp)) }
                                IconButton(
                                    onClick = {
                                        members = members.mapIndexed { i, it -> it.copy(isCoordinator = i == idx) }
                                    },
                                ) {
                                    Icon(
                                        if (m.isCoordinator) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = "Set coordinator",
                                        tint = if (m.isCoordinator) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        members = members.filterIndexed { i, _ -> i != idx }.mapIndexed { i, it -> it.copy(orderIndex = i) }
                                    },
                                ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove role", modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text(stringResource(R.string.teams_add_role), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = newRoleName,
                    onValueChange = { newRoleName = it },
                    label = { Text("Role name (e.g. Arsitek)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("team_new_role_name"),
                )
                OutlinedTextField(
                    value = newRoleInstr,
                    onValueChange = { newRoleInstr = it },
                    label = { Text("Role responsibility") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (availableAgents.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = newRoleAgentId == null,
                            onClick = { newRoleAgentId = null },
                            label = { Text("Default model") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        availableAgents.forEach { a ->
                            FilterChip(
                                selected = newRoleAgentId == a.id,
                                onClick = {
                                    newRoleAgentId = a.id
                                    if (newRoleName.isBlank()) newRoleName = a.name
                                    if (newRoleInstr.isBlank()) newRoleInstr = a.description.ifBlank { a.systemInstructions.take(120) }
                                },
                                label = { Text(a.name) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        if (newRoleName.isNotBlank()) {
                            members = members + TeamMemberRole(
                                id = newId(),
                                roleName = newRoleName.trim(),
                                roleInstructions = newRoleInstr.trim(),
                                agentId = newRoleAgentId,
                                isCoordinator = members.none { it.isCoordinator },
                                orderIndex = members.size,
                            )
                            newRoleName = ""
                            newRoleInstr = ""
                            newRoleAgentId = null
                        }
                    },
                    enabled = newRoleName.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("team_add_role_button"),
                ) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.teams_add_role))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        TeamConfig(
                            id = initial?.id ?: newId(),
                            name = name,
                            description = description,
                            mode = mode,
                            members = members,
                            maxRounds = maxRounds.toInt(),
                            maxTotalCalls = maxCalls.toInt(),
                            maxTokensPerTurn = ((maxTokens / 128).toInt() * 128).coerceIn(TeamGuardrails.MIN_TOKENS_CAP, TeamGuardrails.MAX_TOKENS_CAP),
                            privacyMode = if (localOnly) "LOCAL_ONLY" else "STANDARD",
                            includeFinalSynthesis = includeSynth,
                            synthesizerInstructions = synthNote,
                        ),
                    )
                },
                enabled = name.isNotBlank() && members.size >= 2,
                modifier = Modifier.testTag("team_save_button"),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
