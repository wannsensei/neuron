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
import com.example.feature.ManageRoute
import com.example.feature.NeuronViewModel
import com.example.feature.PromptLibraryCodec
import com.example.feature.PromptTemplate
import com.example.ui.components.NeuronCard
import com.example.ui.components.NeuronEmptyState
import com.example.ui.components.NeuronStatusPill
import com.example.ui.theme.MonoCodeStyle

@Composable
fun PromptLibraryScreen(viewModel: NeuronViewModel) {
    val templates by viewModel.promptTemplates.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("ALL") }
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PromptTemplate?>(null) }

    val categories = remember(templates) {
        listOf("ALL") + templates.map { it.category }.distinct().sorted()
    }
    val filtered = remember(templates, query, selectedCategory) {
        templates.filter { tpl ->
            val catOk = selectedCategory == "ALL" || tpl.category == selectedCategory
            val qOk = query.isBlank() ||
                tpl.command.contains(query, ignoreCase = true) ||
                tpl.title.contains(query, ignoreCase = true) ||
                tpl.content.contains(query, ignoreCase = true)
            catOk && qOk
        }.sortedWith(compareByDescending<PromptTemplate> { it.isPinned }.thenBy { it.command })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_prompts),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.resetPromptLibrary() }) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.prompt_reset_defaults))
                        }
                        FilledTonalIconButton(
                            onClick = { editing = null; showEditor = true },
                            modifier = Modifier.testTag("prompt_add_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.prompt_create))
                        }
                    }
                },
            )
            Text(
                stringResource(R.string.prompt_library_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.prompt_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().testTag("prompt_search_input"),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                NeuronEmptyState(
                    icon = Icons.Rounded.AutoAwesome,
                    title = stringResource(R.string.prompt_empty_title),
                    description = stringResource(R.string.prompt_empty_body),
                    actionLabel = stringResource(R.string.prompt_create),
                    onAction = { editing = null; showEditor = true },
                    testTag = "prompt_empty_create_button",
                )
            }
        } else {
            items(filtered, key = { it.id }) { tpl ->
                NeuronCard(
                    modifier = Modifier.testTag("prompt_card_${tpl.command}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            NeuronStatusPill(
                                label = "/${tpl.command}",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            NeuronStatusPill(label = tpl.category)
                        }
                        IconButton(onClick = { viewModel.togglePinPrompt(tpl) }) {
                            Icon(
                                if (tpl.isPinned) Icons.Rounded.PushPin else Icons.Rounded.OutlinedFlag,
                                contentDescription = "Pin prompt",
                                tint = if (tpl.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(tpl.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        tpl.content,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = {
                                viewModel.updateChatDraft(tpl.content)
                                viewModel.selectTab(com.example.feature.MainTab.CHAT)
                                viewModel.notify("Loaded '/${tpl.command}' into chat.")
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.prompt_use_in_chat))
                        }
                        IconButton(onClick = { editing = tpl; showEditor = true }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { viewModel.deletePromptTemplate(tpl.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        val init = editing
        var command by remember(init) { mutableStateOf(init?.command ?: "") }
        var title by remember(init) { mutableStateOf(init?.title ?: "") }
        var category by remember(init) { mutableStateOf(init?.category ?: "General") }
        var content by remember(init) { mutableStateOf(init?.content ?: "") }
        val cleanCmd = PromptLibraryCodec.sanitizeCommand(command)

        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (init == null) stringResource(R.string.prompt_create) else "Edit /${init.command}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = command,
                        onValueChange = { command = it },
                        label = { Text("Slash command (e.g. ringkas)") },
                        prefix = { Text("/", style = MonoCodeStyle) },
                        supportingText = { if (cleanCmd.isNotEmpty()) Text("Use /$cleanCmd in chat") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("prompt_command_input"),
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.label_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("General", "Writing", "Coding", "Learning", "Productivity").forEach { c ->
                            FilterChip(
                                selected = category == c,
                                onClick = { category = c },
                                label = { Text(c) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Prompt text") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("prompt_content_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.savePromptTemplate(
                            PromptTemplate(
                                id = init?.id ?: newId(),
                                command = cleanCmd,
                                title = title,
                                content = content,
                                category = category,
                                isPinned = init?.isPinned ?: false,
                            ),
                        )
                        showEditor = false
                    },
                    enabled = cleanCmd.isNotEmpty() && content.isNotBlank(),
                    modifier = Modifier.testTag("prompt_save_button"),
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showEditor = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
