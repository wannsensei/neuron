package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.domain.PrivacyMode
import com.example.core.domain.SyncAdapterType
import com.example.feature.*
import com.example.ui.components.*
import com.example.ui.theme.*

@Composable
fun MemoryScreen(viewModel: NeuronViewModel) {
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var content by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf("GLOBAL") }
    var category by remember { mutableStateOf("PREFERENCE") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_memory),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
                trailing = {
                    FilledTonalIconButton(onClick = { showAdd = true }, modifier = Modifier.testTag("add_memory_button")) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add memory")
                    }
                },
            )
            Text("Persistent scoped facts distinct from chat history and RAG documents.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (memories.isEmpty()) {
            item {
                NeuronEmptyState(Icons.Rounded.Psychology, "No persistent memories", "Add concise user preferences or project facts to include selectively in context.", "Add memory", { showAdd = true })
            }
        } else {
            items(memories, key = { it.id }) { mem ->
                NeuronCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            NeuronStatusPill(mem.scope)
                            NeuronStatusPill(mem.category)
                            if (mem.containsWarning) NeuronStatusPill("SECRET WARN", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                        }
                        Switch(checked = mem.isEnabled, onCheckedChange = { viewModel.toggleMemory(mem) })
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(mem.content, style = MaterialTheme.typography.bodyMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton(onClick = { viewModel.deleteMemory(mem.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add Persistent Memory") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Memory text") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("GLOBAL", "WORKSPACE", "AGENT").forEach { s ->
                            FilterChip(selected = scope == s, onClick = { scope = s }, label = { Text(s) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("PREFERENCE", "FACT", "PROJECT").forEach { c ->
                            FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.saveMemory(null, content, scope, category); content = ""; showAdd = false }, enabled = content.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun ToolsMcpScreen(viewModel: NeuronViewModel) {
    val tools by viewModel.tools.collectAsStateWithLifecycle()
    val mcpServers by viewModel.mcpServers.collectAsStateWithLifecycle()
    val executions by viewModel.toolExecutions.collectAsStateWithLifecycle()
    var showAddMcp by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_tools),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
                trailing = {
                    FilledTonalIconButton(onClick = { showAddMcp = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add MCP Server")
                    }
                },
            )
            Text("Tool Registry", style = MaterialTheme.typography.titleMedium)
        }
        items(tools, key = { it.id }) { t ->
            NeuronCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(t.name, style = MaterialTheme.typography.titleSmall)
                        Text(t.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = t.isEnabled, onCheckedChange = { viewModel.toggleToolEnabled(t) })
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    NeuronStatusPill(t.source)
                    NeuronStatusPill("RISK: ${t.riskLevel}")
                    if (t.source == "BUILT_IN") {
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(
                            onClick = {
                                val sampleInput = when (t.id) {
                                    "builtin_calculator" -> """{"expression":"(12+8)*3"}"""
                                    "builtin_text_stats" -> """{"text":"NEURON local-first Android AI workspace"}"""
                                    "builtin_http_get" -> """{"url":"https://example.com"}"""
                                    else -> "{}"
                                }
                                viewModel.invokeTool(t, sampleInput)
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Test") }
                    }
                }
            }
        }
        item { Text("MCP Servers (HTTP JSON-RPC)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
        if (mcpServers.isEmpty()) {
            item { Text("No MCP servers configured. Tap + to add an HTTPS MCP endpoint.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(mcpServers, key = { it.id }) { s ->
                NeuronCard {
                    Text(s.name, style = MaterialTheme.typography.titleSmall)
                    Text(s.endpointUrl, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NeuronStatusPill(s.status)
                        OutlinedButton(onClick = { viewModel.connectAndDiscoverMcp(s) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Connect & List") }
                        IconButton(onClick = { viewModel.deleteMcpServer(s) }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
        if (executions.isNotEmpty()) {
            item { Text("Recent Execution Log", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(executions.take(15), key = { it.id }) { ex ->
                NeuronCard {
                    Text("${ex.toolName} · ${ex.status} (${ex.durationMs}ms)", style = MonoCodeStyle)
                    Text(ex.outputSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showAddMcp) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("https://") }
        var token by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddMcp = false },
            title = { Text("Add MCP Server") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Server Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("MCP Endpoint URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = token, onValueChange = { token = it }, label = { Text("Bearer Token (optional)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { viewModel.addMcpServer(name, url, token.takeIf { it.isNotBlank() }); showAddMcp = false }, enabled = name.isNotBlank()) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showAddMcp = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun SyncScreen(viewModel: NeuronViewModel) {
    val profiles by viewModel.syncProfiles.collectAsStateWithLifecycle()
    val conflicts by viewModel.syncConflicts.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_sync),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
                trailing = { FilledTonalIconButton(onClick = { showAdd = true }) { Icon(Icons.Rounded.Add, contentDescription = "Add sync profile") } },
            )
            NeuronBanner(Icons.Rounded.SyncLock, "Optional User-Owned Sync", "Credentials and local GGUF binaries are excluded from sync by default.")
        }
        if (profiles.isEmpty()) {
            item { NeuronEmptyState(Icons.Rounded.Sync, "No sync targets configured", "Connect a WebDAV server, self-hosted NEURON sync server, or S3-compatible gateway.", "Add Sync Profile", { showAdd = true }) }
        } else {
            items(profiles, key = { it.id }) { sp ->
                NeuronCard {
                    Text(sp.name, style = MaterialTheme.typography.titleMedium)
                    Text("${sp.adapterType} · ${sp.endpointUrl}", style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        NeuronStatusPill(sp.status)
                        OutlinedButton(onClick = { viewModel.testSyncConnection(sp) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Test Connection") }
                        IconButton(onClick = { viewModel.deleteSyncProfile(sp) }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", modifier = Modifier.size(18.dp)) }
                    }
                    sp.lastError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        if (conflicts.isNotEmpty()) {
            item { Text("Sync Conflicts", style = MaterialTheme.typography.titleMedium) }
            items(conflicts, key = { it.id }) { c ->
                NeuronCard {
                    Text("${c.entityTitle} (${c.status})", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.resolveSyncConflict(c, "RESOLVED_LOCAL") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Keep Local") }
                        OutlinedButton(onClick = { viewModel.resolveSyncConflict(c, "RESOLVED_REMOTE") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Keep Remote") }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(SyncAdapterType.WEBDAV) }
        var url by remember { mutableStateOf("https://") }
        var user by remember { mutableStateOf("") }
        var secret by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add Sync Profile") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(SyncAdapterType.WEBDAV, SyncAdapterType.SELF_HOSTED, SyncAdapterType.S3_COMPATIBLE).forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.name.take(7)) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Endpoint URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("Username / Bucket") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = secret, onValueChange = { secret = it }, label = { Text("Password / Bearer Token") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { viewModel.saveSyncProfile(name, type, url, user, secret.takeIf { it.isNotBlank() }, true); showAdd = false }, enabled = name.isNotBlank()) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun BackupScreen(viewModel: NeuronViewModel) {
    val backups by viewModel.backupRecords.collectAsStateWithLifecycle()
    val preview by viewModel.backupPreview.collectAsStateWithLifecycle()
    var password by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(title = stringResource(R.string.manage_backup), onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) })
            NeuronBanner(Icons.Rounded.WarningAmber, "Credentials Excluded", "Standard exports are unencrypted JSON. Enter a password below for PBKDF2 + AES-256-GCM encrypted archives.", isWarning = true)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Archive password (for encrypted backup/restore)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.exportBackup(password.takeIf { it.isNotBlank() }) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_encrypted_backup_btn")) {
                    Text(if (password.isNotBlank()) "Export Encrypted" else "Export Standard")
                }
            }
        }
        items(backups, key = { it.id }) { b ->
            NeuronCard {
                Text(b.fileName, style = MonoCodeStyle)
                Text("${b.itemSummary} · ${b.sizeBytes / 1024} KB", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    NeuronStatusPill(if (b.isEncrypted) "AES-256-GCM" else "UNENCRYPTED")
                    OutlinedButton(onClick = { viewModel.previewBackupFromFile(b, password.takeIf { it.isNotBlank() }) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Preview & Restore") }
                }
            }
        }
    }

    preview?.let { (p, _) ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissBackupPreview() },
            title = { Text("Verify & Restore Backup") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("SHA-256: ${p.sha256.take(24)}...", style = MonoCodeStyle)
                    Text("Chats: ${p.conversationCount}, Messages: ${p.messageCount}")
                    Text("KBs: ${p.knowledgeBaseCount}, Memories: ${p.memoryCount}, Agents: ${p.agentCount}")
                    Text("Non-destructive upsert preserves existing unrelated data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { Button(onClick = { viewModel.confirmRestoreBackup() }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { viewModel.dismissBackupPreview() }) { Text("Cancel") } },
        )
    }
}

@Composable
fun ModulesScreen(viewModel: NeuronViewModel) {
    val modules by viewModel.modules.collectAsStateWithLifecycle()
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_modules),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
                trailing = { TextButton(onClick = { viewModel.resetWorkspaceDefaults() }) { Text("Reset") } },
            )
            Text("Disabling an optional module hides its navigation/actions without deleting any stored data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(modules, key = { it.moduleKey }) { m ->
            NeuronCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(m.displayName, style = MaterialTheme.typography.titleMedium)
                        val note = when {
                            m.isCore -> "Core module (always required)"
                            m.dependsOnKey != null -> "Requires: ${m.dependsOnKey}"
                            else -> "Optional module"
                        }
                        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = m.isEnabled, enabled = !m.isCore, onCheckedChange = { viewModel.toggleModule(m.moduleKey, it) })
                }
            }
        }
    }
}

@Composable
fun SecurityPrivacyScreen(viewModel: NeuronViewModel) {
    val context = LocalContext.current
    val policy by viewModel.routingPolicy.collectAsStateWithLifecycle()
    val permPrefs = remember(context) { PermissionPreferenceStore(context) }

    var micStatus by remember(context) {
        mutableStateOf(RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.RECORD_AUDIO))
    }
    var notifStatus by remember(context) {
        mutableStateOf(RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.POST_NOTIFICATIONS))
    }
    var notifEnabled by remember(context) { mutableStateOf(permPrefs.isWorkflowNotificationsEnabled()) }
    var pendingRationale by remember { mutableStateOf<String?>(null) }
    var blockedPermission by remember { mutableStateOf<String?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                micStatus = RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.RECORD_AUDIO)
                notifStatus = RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.POST_NOTIFICATIONS)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    notifStatus != RuntimePermissionStatus.GRANTED &&
                    notifEnabled
                ) {
                    permPrefs.setWorkflowNotificationsEnabled(false)
                    notifEnabled = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val requested = pendingRationale
        pendingRationale = null
        if (requested != null) {
            permPrefs.markPermissionRequested(requested)
            val status = RuntimePermissionEvaluator.evaluateForContext(context, requested)
            if (requested == Manifest.permission.RECORD_AUDIO) {
                micStatus = status
            } else if (requested == Manifest.permission.POST_NOTIFICATIONS) {
                notifStatus = status
                permPrefs.setWorkflowNotificationsEnabled(granted)
                notifEnabled = granted
            }
            if (!granted && status == RuntimePermissionStatus.PERMANENTLY_DENIED) {
                blockedPermission = requested
            }
        }
    }

    var dialogRationalePerm by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ManageSubTopBar(title = stringResource(R.string.manage_security), onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) })
        NeuronCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.privacy_local_only), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.privacy_local_only_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = policy?.privacyMode == "LOCAL_ONLY",
                    onCheckedChange = { viewModel.setGlobalPrivacyMode(if (it) PrivacyMode.LOCAL_ONLY else PrivacyMode.STANDARD) },
                )
            }
        }

        NeuronCard(modifier = Modifier.testTag("security_permissions_card")) {
            Text(stringResource(R.string.perm_section_title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.perm_section_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))

            // Microphone (RECORD_AUDIO)
            PermissionStatusRow(
                label = stringResource(R.string.perm_mic_title),
                statusLabel = permissionStatusText(micStatus),
                actionLabel = if (micStatus == RuntimePermissionStatus.GRANTED) {
                    stringResource(R.string.perm_manage_btn)
                } else {
                    stringResource(R.string.perm_grant_btn)
                },
                onAction = {
                    when (micStatus) {
                        RuntimePermissionStatus.GRANTED,
                        RuntimePermissionStatus.PERMANENTLY_DENIED -> RuntimePermissionEvaluator.openAppPermissionSettings(context)
                        RuntimePermissionStatus.NOT_REQUESTED,
                        RuntimePermissionStatus.DENIED_CAN_RETRY -> dialogRationalePerm = Manifest.permission.RECORD_AUDIO
                        RuntimePermissionStatus.NOT_REQUIRED_ON_API -> Unit
                    }
                },
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Notifications (POST_NOTIFICATIONS on Android 13+)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.perm_notif_title), style = MaterialTheme.typography.bodyMedium)
                    Text(permissionStatusText(notifStatus), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = notifEnabled,
                    onCheckedChange = { wantEnable ->
                        if (!wantEnable) {
                            permPrefs.setWorkflowNotificationsEnabled(false)
                            notifEnabled = false
                        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            permPrefs.setWorkflowNotificationsEnabled(true)
                            notifEnabled = true
                        } else {
                            when (notifStatus) {
                                RuntimePermissionStatus.GRANTED,
                                RuntimePermissionStatus.NOT_REQUIRED_ON_API -> {
                                    permPrefs.setWorkflowNotificationsEnabled(true)
                                    notifEnabled = true
                                }
                                RuntimePermissionStatus.NOT_REQUESTED,
                                RuntimePermissionStatus.DENIED_CAN_RETRY -> dialogRationalePerm = Manifest.permission.POST_NOTIFICATIONS
                                RuntimePermissionStatus.PERMANENTLY_DENIED -> blockedPermission = Manifest.permission.POST_NOTIFICATIONS
                            }
                        }
                    },
                    modifier = Modifier.testTag("security_notifications_switch"),
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Photo Picker & SAF (Zero-Permission)
            PermissionStatusRow(
                label = stringResource(R.string.perm_media_title),
                statusLabel = stringResource(R.string.perm_media_zero_perm),
                actionLabel = stringResource(R.string.perm_open_app_settings),
                onAction = { RuntimePermissionEvaluator.openAppPermissionSettings(context) },
            )
        }

        NeuronCard {
            Text("Active Safeguards", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Text("• Android Keystore AES-256-GCM credential vault\n• Auto-backup & device-transfer exclude vault/ and DB\n• Cleartext HTTP blocked globally (HTTPS enforced)\n• Hardened MCP SSRF/DNS/redirect/size protection\n• Secret redaction on logs, errors, and diagnostics\n• Zero MANAGE_EXTERNAL_STORAGE & zero first-launch prompts", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    dialogRationalePerm?.let { perm ->
        val isMic = perm == Manifest.permission.RECORD_AUDIO
        NeuronPermissionRationaleDialog(
            icon = if (isMic) Icons.Rounded.Mic else Icons.Rounded.NotificationsActive,
            title = stringResource(if (isMic) R.string.perm_mic_title else R.string.perm_notif_title),
            explanation = stringResource(if (isMic) R.string.perm_mic_rationale else R.string.perm_notif_rationale),
            onContinueToOsDialog = {
                dialogRationalePerm = null
                pendingRationale = perm
                permLauncher.launch(perm)
            },
            onDismiss = {
                dialogRationalePerm = null
                permPrefs.markPermissionRequested(perm)
            },
        )
    }

    blockedPermission?.let { perm ->
        val isMic = perm == Manifest.permission.RECORD_AUDIO
        NeuronPermissionBlockedDialog(
            title = stringResource(if (isMic) R.string.perm_mic_title else R.string.perm_notif_title),
            explanation = stringResource(if (isMic) R.string.perm_mic_permanently_denied else R.string.perm_notif_permanently_denied),
            onOpenSettings = {
                blockedPermission = null
                RuntimePermissionEvaluator.openAppPermissionSettings(context)
            },
            onDismiss = { blockedPermission = null },
        )
    }
}

@Composable
private fun PermissionStatusRow(
    label: String,
    statusLabel: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(statusLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun permissionStatusText(status: RuntimePermissionStatus): String = when (status) {
    RuntimePermissionStatus.GRANTED -> stringResource(R.string.perm_status_granted)
    RuntimePermissionStatus.NOT_REQUESTED -> stringResource(R.string.perm_status_not_requested)
    RuntimePermissionStatus.DENIED_CAN_RETRY -> stringResource(R.string.perm_status_denied)
    RuntimePermissionStatus.PERMANENTLY_DENIED -> stringResource(R.string.perm_status_permanently_denied)
    RuntimePermissionStatus.NOT_REQUIRED_ON_API -> stringResource(R.string.perm_status_auto_api)
}

@Composable
fun AboutScreen(viewModel: NeuronViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ManageSubTopBar(title = stringResource(R.string.manage_about), onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) })
        AppIdentityAndSigningCards(viewModel)
    }
}
