package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.database.KnowledgeBaseEntity
import com.example.feature.*
import com.example.ui.components.*
import com.example.ui.theme.LocalNeuronColors
import com.example.ui.theme.MonoCodeStyle

@Composable
fun KnowledgeScreen(viewModel: NeuronViewModel) {
    val activeKbId by viewModel.activeKnowledgeBaseId.collectAsStateWithLifecycle()
    val kbs by viewModel.knowledgeBases.collectAsStateWithLifecycle()
    val activeKb = kbs.firstOrNull { it.id == activeKbId }

    if (activeKb != null) {
        BackHandler { viewModel.selectKnowledgeBase(null) }
        KnowledgeBaseDetailPane(viewModel, activeKb)
    } else {
        KnowledgeBaseListPane(viewModel, kbs)
    }
}

@Composable
private fun KnowledgeBaseListPane(
    viewModel: NeuronViewModel,
    kbs: List<KnowledgeBaseEntity>,
) {
    val docs by viewModel.allDocuments.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(stringResource(R.string.nav_knowledge), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.kb_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalIconButton(
                onClick = { showCreate = true },
                modifier = Modifier.testTag("kb_create_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.kb_create))
            }
        }
        Spacer(Modifier.height(12.dp))

        if (kbs.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center,
            ) {
                NeuronEmptyState(
                    icon = Icons.Rounded.MenuBook,
                    title = stringResource(R.string.kb_empty_title),
                    description = stringResource(R.string.kb_empty_body),
                    actionLabel = stringResource(R.string.kb_create),
                    onAction = { showCreate = true },
                    testTag = "kb_empty_create_button",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(kbs, key = { it.id }) { kb ->
                    val count = docs.count { it.knowledgeBaseId == kb.id }
                    NeuronCard(onClick = { viewModel.selectKnowledgeBase(kb.id) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(kb.name, style = MaterialTheme.typography.titleMedium)
                                if (kb.description.isNotBlank()) {
                                    Text(kb.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            IconButton(onClick = { viewModel.deleteKnowledgeBase(kb) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(20.dp))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            NeuronStatusPill(label = "$count docs")
                            NeuronStatusPill(label = kb.indexMode)
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text(stringResource(R.string.kb_create)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.label_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("kb_name_input"),
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text(stringResource(R.string.label_description)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            viewModel.createKnowledgeBase(name, desc)
                            name = ""; desc = ""; showCreate = false
                        }
                    },
                    enabled = name.isNotBlank(),
                ) { Text(stringResource(R.string.action_create)) }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun KnowledgeBaseDetailPane(
    viewModel: NeuronViewModel,
    kb: KnowledgeBaseEntity,
) {
    val context = LocalContext.current
    val allDocs by viewModel.allDocuments.collectAsStateWithLifecycle()
    val docs = remember(allDocs, kb.id) { allDocs.filter { it.knowledgeBaseId == kb.id } }
    val retrievalResults by viewModel.retrievalResults.collectAsStateWithLifecycle()
    val ext = LocalNeuronColors.current
    var inspectQuery by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importDocumentToKb(context, kb, uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.selectKnowledgeBase(null) }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(kb.name, style = MaterialTheme.typography.headlineSmall)
                    Text("Chunk ${kb.chunkSizeChars} / overlap ${kb.chunkOverlapChars}", style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    onClick = {
                        picker.launch(
                            arrayOf("text/plain", "text/markdown", "application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "*/*"),
                        )
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("kb_import_doc_button"),
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_import))
                }
            }
        }

        if (docs.isEmpty()) {
            item {
                NeuronEmptyState(
                    icon = Icons.Rounded.Description,
                    title = stringResource(R.string.kb_no_docs_title),
                    description = stringResource(R.string.kb_no_docs_body),
                )
            }
        } else {
            items(docs, key = { it.id }) { doc ->
                NeuronCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.fileName, style = MaterialTheme.typography.titleMedium)
                            Text("${doc.chunkCount} chunks · ${doc.sizeBytes / 1024} KB", style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { viewModel.deleteDocument(doc) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    NeuronStatusPill(
                        label = doc.status,
                        containerColor = when (doc.status) {
                            "READY" -> ext.successContainer
                            "FAILED" -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = when (doc.status) {
                            "READY" -> ext.success
                            "FAILED" -> MaterialTheme.colorScheme.onErrorContainer
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    )
                    if (!doc.errorMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(doc.errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // Retrieval Inspector
        item {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.kb_inspector_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = inspectQuery,
                    onValueChange = { inspectQuery = it },
                    placeholder = { Text(stringResource(R.string.kb_inspector_hint)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("kb_inspect_input"),
                )
                FilledTonalIconButton(
                    onClick = { viewModel.runRetrievalInspection(kb.id, inspectQuery) },
                    modifier = Modifier.testTag("kb_inspect_button"),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.action_search))
                }
            }
        }

        items(retrievalResults, key = { it.chunkId }) { hit ->
            NeuronCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NeuronStatusPill(label = hit.mode)
                    NeuronStatusPill(label = "score ${"%.3f".format(hit.score)}")
                    NeuronStatusPill(label = "chunk #${hit.chunkIndex + 1}")
                }
                Spacer(Modifier.height(6.dp))
                Text(hit.documentTitle, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(hit.excerpt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
