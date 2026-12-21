package com.example.ui.screens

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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.database.AgentEntity
import com.example.feature.*
import com.example.ui.components.*

@Composable
fun AgentsScreen(viewModel: NeuronViewModel) {
    val activeRoomId by viewModel.activeTeamRoomId.collectAsStateWithLifecycle()
    val section by viewModel.agentsSection.collectAsStateWithLifecycle()
    if (activeRoomId != null) {
        TeamRunRoomScreen(viewModel = viewModel, teamId = activeRoomId!!)
        return
    }

    val agents by viewModel.agents.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val kbs by viewModel.knowledgeBases.collectAsStateWithLifecycle()
    val tools by viewModel.tools.collectAsStateWithLifecycle()
    val kbLinks by viewModel.agentKnowledgeLinks.collectAsStateWithLifecycle()
    val toolPerms by viewModel.agentToolPermissions.collectAsStateWithLifecycle()

    var editingAgent by remember { mutableStateOf<AgentEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (section == 0) stringResource(R.string.nav_agents) else stringResource(R.string.teams_tab_label),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    if (section == 0) stringResource(R.string.agents_subtitle) else stringResource(R.string.teams_header_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (section == 0) {
                FilledTonalIconButton(
                    onClick = { editingAgent = null; showEditor = true },
                    modifier = Modifier.testTag("agent_create_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.agents_create))
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth().testTag("agents_section_toggle"),
        ) {
            SegmentedButton(
                selected = section == 0,
                onClick = { viewModel.selectAgentsSection(0) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                icon = { Icon(Icons.Rounded.SmartToy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("section_single_agents"),
            ) {
                Text(stringResource(R.string.nav_agents))
            }
            SegmentedButton(
                selected = section == 1,
                onClick = { viewModel.selectAgentsSection(1) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                icon = { Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("section_multi_agent_teams"),
            ) {
                Text(stringResource(R.string.teams_tab_label))
            }
        }
        Spacer(Modifier.height(12.dp))

        if (section == 1) {
            TeamsTabContent(viewModel)
            return@Column
        }

        if (agents.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center,
            ) {
                NeuronEmptyState(
                    icon = Icons.Rounded.SmartToy,
                    title = stringResource(R.string.agents_empty_title),
                    description = stringResource(R.string.agents_empty_body),
                    actionLabel = stringResource(R.string.agents_create),
                    onAction = { editingAgent = null; showEditor = true },
                    testTag = "agents_empty_create_button",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(agents, key = { it.id }) { agent ->
                    val linkedKbCount = kbLinks.count { it.agentId == agent.id }
                    val allowedToolCount = toolPerms.count { it.agentId == agent.id && it.isAllowed }
                    NeuronCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(agent.name, style = MaterialTheme.typography.titleMedium)
                                if (agent.description.isNotBlank()) {
                                    Text(agent.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Row {
                                IconButton(onClick = { viewModel.duplicateAgent(agent) }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { editingAgent = agent; showEditor = true }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { viewModel.deleteAgent(agent.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            NeuronStatusPill(label = "$linkedKbCount KBs")
                            NeuronStatusPill(label = "$allowedToolCount tools")
                            if (agent.useMemory) NeuronStatusPill(label = agent.memoryScope)
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { viewModel.createConversation(agentId = agent.id) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("agent_chat_${agent.id}"),
                        ) {
                            Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.agents_test_chat))
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        val initial = editingAgent
        var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
        var desc by remember(initial) { mutableStateOf(initial?.description.orEmpty()) }
        var instructions by remember(initial) { mutableStateOf(initial?.systemInstructions.orEmpty()) }
        var selectedModelId by remember(initial) { mutableStateOf(initial?.modelId) }
        var useMem by remember(initial) { mutableStateOf(initial?.useMemory ?: true) }
        var selectedKbs by remember(initial) {
            mutableStateOf(if (initial != null) kbLinks.filter { it.agentId == initial.id }.map { it.knowledgeBaseId }.toSet() else emptySet())
        }
        var selectedTools by remember(initial) {
            mutableStateOf(if (initial != null) toolPerms.filter { it.agentId == initial.id && it.isAllowed }.map { it.toolId }.toSet() else emptySet())
        }

        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (initial == null) stringResource(R.string.agents_create) else stringResource(R.string.agents_edit)) },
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
                        modifier = Modifier.fillMaxWidth().testTag("agent_name_input"),
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text(stringResource(R.string.label_description)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = instructions,
                        onValueChange = { instructions = it },
                        label = { Text(stringResource(R.string.agents_instructions)) },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.chat_use_memory), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = useMem, onCheckedChange = { useMem = it })
                    }
                    if (models.isNotEmpty()) {
                        Text(stringResource(R.string.chat_select_model), style = MaterialTheme.typography.titleSmall)
                        models.forEach { m ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = selectedModelId == m.id, onClick = { selectedModelId = m.id })
                                Text(m.displayName, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (kbs.isNotEmpty()) {
                        Text(stringResource(R.string.agents_attach_kb), style = MaterialTheme.typography.titleSmall)
                        kbs.forEach { kb ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = kb.id in selectedKbs,
                                    onCheckedChange = { checked ->
                                        selectedKbs = if (checked) selectedKbs + kb.id else selectedKbs - kb.id
                                    },
                                )
                                Text(kb.name, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (tools.isNotEmpty()) {
                        Text(stringResource(R.string.agents_tool_perms), style = MaterialTheme.typography.titleSmall)
                        tools.forEach { t ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = t.id in selectedTools,
                                    onCheckedChange = { checked ->
                                        selectedTools = if (checked) selectedTools + t.id else selectedTools - t.id
                                    },
                                )
                                Text("${t.name} (${t.riskLevel})", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveAgent(
                            existingId = initial?.id,
                            name = name,
                            description = desc,
                            instructions = instructions,
                            modelId = selectedModelId,
                            knowledgeIds = selectedKbs,
                            allowedToolIds = selectedTools,
                            memoryScope = "GLOBAL",
                            useMemory = useMem,
                        )
                        showEditor = false
                    },
                    enabled = name.isNotBlank(),
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { showEditor = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
