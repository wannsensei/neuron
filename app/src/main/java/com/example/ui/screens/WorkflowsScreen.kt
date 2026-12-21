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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.database.WorkflowEntity
import com.example.core.database.WorkflowStepEntity
import com.example.feature.*
import com.example.ui.components.*
import com.example.ui.theme.LocalNeuronColors
import com.example.ui.theme.MonoCodeStyle
import org.json.JSONObject

import kotlinx.coroutines.launch

@Composable
fun WorkflowsScreen(viewModel: NeuronViewModel) {
    val workflows by viewModel.workflows.collectAsStateWithLifecycle()
    val runs by viewModel.workflowRuns.collectAsStateWithLifecycle()
    val kbs by viewModel.knowledgeBases.collectAsStateWithLifecycle()
    val agents by viewModel.agents.collectAsStateWithLifecycle()
    val ext = LocalNeuronColors.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val permPrefs = remember(context) { PermissionPreferenceStore(context) }

    var showCreator by remember { mutableStateOf(false) }
    var editingWorkflow by remember { mutableStateOf<WorkflowEntity?>(null) }
    var initialSteps by remember { mutableStateOf<List<WorkflowStepEntity>>(emptyList()) }
    var runTarget by remember { mutableStateOf<WorkflowEntity?>(null) }
    var runInput by remember { mutableStateOf("") }
    var notifyEnabled by remember(context) { mutableStateOf(permPrefs.isWorkflowNotificationsEnabled()) }
    var showNotifRationale by remember { mutableStateOf(false) }
    var showNotifBlocked by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permPrefs.markPermissionRequested(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (granted) {
            permPrefs.setWorkflowNotificationsEnabled(true)
            notifyEnabled = true
        } else {
            permPrefs.setWorkflowNotificationsEnabled(false)
            notifyEnabled = false
            val status = RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.POST_NOTIFICATIONS)
            if (status == RuntimePermissionStatus.PERMANENTLY_DENIED) {
                showNotifBlocked = true
            } else {
                viewModel.notify(context.getString(R.string.perm_notif_denied))
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(stringResource(R.string.nav_workflows), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.workflows_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalIconButton(
                    onClick = {
                        editingWorkflow = null
                        initialSteps = emptyList()
                        showCreator = true
                    },
                    modifier = Modifier.testTag("workflow_create_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.workflows_create))
                }
            }
        }

        if (workflows.isEmpty()) {
            item {
                NeuronEmptyState(
                    icon = Icons.Rounded.AccountTree,
                    title = stringResource(R.string.workflows_empty_title),
                    description = stringResource(R.string.workflows_empty_body),
                    actionLabel = stringResource(R.string.workflows_create),
                    onAction = { showCreator = true },
                    testTag = "workflows_empty_create_button",
                )
            }
        } else {
            items(workflows, key = { it.id }) { wf ->
                NeuronCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wf.name, style = MaterialTheme.typography.titleMedium)
                            if (wf.description.isNotBlank()) {
                                Text(wf.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = { viewModel.deleteWorkflow(wf) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NeuronStatusPill(label = wf.triggerType)
                        wf.scheduleIntervalMinutes?.let { NeuronStatusPill(label = "every ${it}m (WorkManager)") }
                        NeuronStatusPill(label = "max ${wf.maxSteps} steps")
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = { runTarget = wf; runInput = "" },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("workflow_run_${wf.id}"),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.workflows_run_now))
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    initialSteps = viewModel.loadWorkflowSteps(wf.id)
                                    editingWorkflow = wf
                                    showCreator = true
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("workflow_edit_${wf.id}"),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Edit")
                        }
                        IconButton(
                            onClick = { viewModel.duplicateWorkflow(wf) },
                            modifier = Modifier.testTag("workflow_duplicate_${wf.id}"),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.workflow_duplicate), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        if (runs.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.workflows_history_title), style = MaterialTheme.typography.titleLarge)
            }
            items(runs, key = { it.id }) { run ->
                NeuronCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(run.workflowName, style = MaterialTheme.typography.titleSmall)
                        NeuronStatusPill(
                            label = run.status,
                            containerColor = when (run.status) {
                                "SUCCEEDED" -> ext.successContainer
                                "FAILED" -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.secondaryContainer
                            },
                            contentColor = when (run.status) {
                                "SUCCEEDED" -> ext.success
                                "FAILED" -> MaterialTheme.colorScheme.onErrorContainer
                                else -> MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                    }
                    if (!run.finalOutput.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(run.finalOutput.take(260), style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!run.errorMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(run.errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (showCreator) {
        val editing = editingWorkflow
        var name by remember(editing) { mutableStateOf(editing?.name ?: "") }
        var desc by remember(editing) { mutableStateOf(editing?.description ?: "") }
        var stepType by remember { mutableStateOf("TOOL") }
        var condExpr by remember { mutableStateOf("") }
        var scheduleEnabled by remember(editing) { mutableStateOf(editing?.scheduleIntervalMinutes != null) }
        var steps by remember(editing, initialSteps) { mutableStateOf(initialSteps) }

        AlertDialog(
            onDismissRequest = { showCreator = false },
            title = { Text(if (editing == null) stringResource(R.string.workflows_create) else "Edit '${editing.name}'") },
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
                        modifier = Modifier.fillMaxWidth().testTag("workflow_name_input"),
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text(stringResource(R.string.label_description)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Add step (${steps.size} added)", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("TOOL", "CONDITION", "RAG_RETRIEVE").forEach { t ->
                            FilterChip(
                                selected = stepType == t,
                                onClick = { stepType = t },
                                label = { Text(t.take(6)) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    if (stepType == "CONDITION") {
                        OutlinedTextField(
                            value = condExpr,
                            onValueChange = { condExpr = it },
                            label = { Text("Continue if text contains") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (stepType == "RAG_RETRIEVE" && kbs.isEmpty()) {
                        Text(
                            "Create a Knowledge Base first before adding a RAG step.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val cfg = when (stepType) {
                                "RAG_RETRIEVE" -> JSONObject().put("knowledgeBaseId", kbs.firstOrNull()?.id.orEmpty()).toString()
                                "AGENT" -> JSONObject().put("agentId", agents.firstOrNull()?.id.orEmpty()).toString()
                                else -> JSONObject().put("toolId", "builtin_text_stats").toString()
                            }
                            steps = steps + WorkflowStepEntity(
                                workflowId = "",
                                orderIndex = steps.size,
                                name = "$stepType #${steps.size + 1}",
                                stepType = stepType,
                                configJson = cfg,
                                conditionExpression = condExpr.takeIf { it.isNotBlank() },
                            )
                            condExpr = ""
                        },
                        enabled = !(stepType == "RAG_RETRIEVE" && kbs.isEmpty()),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Append step")
                    }
                    steps.forEachIndexed { idx, s ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                                Text("${idx + 1}. ${s.name} (${s.stepType})", style = MonoCodeStyle)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(
                                        onClick = { steps = WorkflowStepHelper.moveStep(steps, idx, idx - 1) },
                                        enabled = idx > 0,
                                    ) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { steps = WorkflowStepHelper.moveStep(steps, idx, idx + 1) },
                                        enabled = idx < steps.lastIndex,
                                    ) {
                                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { steps = WorkflowStepHelper.duplicateStep(steps, idx) },
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate step", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            steps = steps.filterIndexed { i, _ -> i != idx }
                                                .mapIndexed { i, item -> item.copy(orderIndex = i) }
                                        },
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove step", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Schedule every 60m (WorkManager)", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = scheduleEnabled, onCheckedChange = { scheduleEnabled = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            stringResource(R.string.perm_notif_workflow_toggle),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = notifyEnabled,
                            onCheckedChange = { wantEnable ->
                                if (!wantEnable) {
                                    permPrefs.setWorkflowNotificationsEnabled(false)
                                    notifyEnabled = false
                                } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                    permPrefs.setWorkflowNotificationsEnabled(true)
                                    notifyEnabled = true
                                } else {
                                    when (RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.POST_NOTIFICATIONS)) {
                                        RuntimePermissionStatus.GRANTED,
                                        RuntimePermissionStatus.NOT_REQUIRED_ON_API -> {
                                            permPrefs.setWorkflowNotificationsEnabled(true)
                                            notifyEnabled = true
                                        }
                                        RuntimePermissionStatus.NOT_REQUESTED,
                                        RuntimePermissionStatus.DENIED_CAN_RETRY -> showNotifRationale = true
                                        RuntimePermissionStatus.PERMANENTLY_DENIED -> showNotifBlocked = true
                                    }
                                }
                            },
                            modifier = Modifier.testTag("workflow_notifications_switch"),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val sched = if (scheduleEnabled) 60 else null
                        if (editing == null) {
                            viewModel.createWorkflow(name, desc, steps, sched)
                        } else {
                            viewModel.updateWorkflow(editing, name, desc, steps, sched)
                        }
                        showCreator = false
                    },
                    enabled = name.isNotBlank() && steps.isNotEmpty(),
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { showCreator = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    runTarget?.let { wf ->
        AlertDialog(
            onDismissRequest = { runTarget = null },
            title = { Text("Run '${wf.name}'") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = runInput,
                        onValueChange = { runInput = it },
                        label = { Text("Input text") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.runWorkflowNow(wf, runInput)
                    runTarget = null
                }) { Text(stringResource(R.string.workflows_run_now)) }
            },
            dismissButton = { TextButton(onClick = { runTarget = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (showNotifRationale && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        NeuronPermissionRationaleDialog(
            icon = Icons.Rounded.NotificationsActive,
            title = stringResource(R.string.perm_notif_title),
            explanation = stringResource(R.string.perm_notif_rationale),
            onContinueToOsDialog = {
                showNotifRationale = false
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            onDismiss = {
                showNotifRationale = false
                permPrefs.markPermissionRequested(Manifest.permission.POST_NOTIFICATIONS)
                permPrefs.setWorkflowNotificationsEnabled(false)
                notifyEnabled = false
            },
        )
    }

    if (showNotifBlocked) {
        NeuronPermissionBlockedDialog(
            title = stringResource(R.string.perm_notif_title),
            explanation = stringResource(R.string.perm_notif_permanently_denied),
            onOpenSettings = {
                showNotifBlocked = false
                RuntimePermissionEvaluator.openAppPermissionSettings(context)
            },
            onDismiss = { showNotifBlocked = false },
        )
    }
}
