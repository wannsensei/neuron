package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.feature.ManageRoute
import com.example.feature.PermissionPreferenceStore
import com.example.feature.RuntimePermissionEvaluator
import com.example.feature.RuntimePermissionStatus
import com.example.ui.components.NeuronCard
import com.example.ui.components.NeuronPermissionBlockedDialog
import com.example.ui.components.NeuronPermissionRationaleDialog
import com.example.ui.components.NeuronStatusPill

@Composable
fun OnboardingScreen(
    currentLanguage: com.example.feature.AppLanguage = com.example.feature.AppLanguage.SYSTEM,
    localOnlyEnabled: Boolean = false,
    onSelectLanguage: (com.example.feature.AppLanguage) -> Unit = {},
    onToggleLocalOnly: (Boolean) -> Unit = {},
    onFinish: (openRoute: ManageRoute?, launchTour: Boolean) -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    val totalSteps = 3

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar with Skip
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(totalSteps) { idx ->
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(if (idx == step) 28.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx == step) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                        )
                    }
                }
                TextButton(
                    onClick = { onFinish(null, false) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("onboarding_skip_button"),
                ) {
                    Text(stringResource(R.string.action_skip))
                }
            }

            // Content body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AnimatedContent(targetState = step, label = "onboarding_step") { current ->
                    when (current) {
                        0 -> WelcomeStep()
                        1 -> PrivacyByokStep()
                        else -> RuntimeChoiceStep(
                            currentLanguage = currentLanguage,
                            localOnlyEnabled = localOnlyEnabled,
                            onSelectLanguage = onSelectLanguage,
                            onToggleLocalOnly = onToggleLocalOnly,
                            onChoose = { route -> onFinish(route, true) },
                        )
                    }
                }
            }

            // Bottom Navigation
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > 0) {
                    OutlinedButton(
                        onClick = { step-- },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_back))
                    }
                } else {
                    Spacer(Modifier.width(8.dp))
                }
                if (step < totalSteps - 1) {
                    Button(
                        onClick = { step++ },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("onboarding_next_button"),
                    ) {
                        Text(stringResource(R.string.action_next))
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Button(
                        onClick = { onFinish(null, true) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("onboarding_finish_button"),
                    ) {
                        Text(stringResource(R.string.onboarding_open_workspace))
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(22.dp)),
        ) {
            Image(
                painter = painterResource(R.drawable.neuron_hero_banner_1797699922553),
                contentDescription = stringResource(R.string.onboarding_hero_desc),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.58f)),
                        ),
                    ),
            )
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(18.dp),
            ) {
                NeuronStatusPill(
                    label = "NEURON v${com.example.feature.AppVersionMetadata.versionName} · LOCAL-FIRST",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White,
                )
                Text(
                    text = stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.9f),
                )
            }
        }

        Text(
            text = stringResource(R.string.onboarding_welcome_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.onboarding_welcome_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OnboardingFeatureRow(
            Icons.Rounded.Hub,
            stringResource(R.string.onboarding_feat_providers_title),
            stringResource(R.string.onboarding_feat_providers_body),
        )
        OnboardingFeatureRow(
            Icons.Rounded.MenuBook,
            stringResource(R.string.onboarding_feat_rag_title),
            stringResource(R.string.onboarding_feat_rag_body),
        )
        OnboardingFeatureRow(
            Icons.Rounded.AccountTree,
            stringResource(R.string.onboarding_feat_agents_title),
            stringResource(R.string.onboarding_feat_agents_body),
        )
    }
}

@Composable
private fun PrivacyByokStep() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.onboarding_privacy_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = stringResource(R.string.onboarding_privacy_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        NeuronCard {
            OnboardingFeatureRow(
                Icons.Rounded.Key,
                stringResource(R.string.onboarding_byok_title),
                stringResource(R.string.onboarding_byok_body),
            )
            Spacer(Modifier.height(14.dp))
            OnboardingFeatureRow(
                Icons.Rounded.EnhancedEncryption,
                stringResource(R.string.onboarding_vault_title),
                stringResource(R.string.onboarding_vault_body),
            )
            Spacer(Modifier.height(14.dp))
            OnboardingFeatureRow(
                Icons.Rounded.WifiOff,
                stringResource(R.string.onboarding_nofallback_title),
                stringResource(R.string.onboarding_nofallback_body),
            )
        }
    }
}

@Composable
private fun RuntimeChoiceStep(
    currentLanguage: com.example.feature.AppLanguage,
    localOnlyEnabled: Boolean,
    onSelectLanguage: (com.example.feature.AppLanguage) -> Unit,
    onToggleLocalOnly: (Boolean) -> Unit,
    onChoose: (ManageRoute?) -> Unit,
) {
    val context = LocalContext.current
    val permPrefs = remember(context) { PermissionPreferenceStore(context) }
    var micStatus by remember(context) {
        mutableStateOf(RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.RECORD_AUDIO))
    }
    var notifStatus by remember(context) {
        mutableStateOf(RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.POST_NOTIFICATIONS))
    }
    var pendingRationale by remember { mutableStateOf<String?>(null) }
    var pendingBlocked by remember { mutableStateOf<String?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                micStatus = RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.RECORD_AUDIO)
                notifStatus = RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permPrefs.markPermissionRequested(Manifest.permission.RECORD_AUDIO)
        micStatus = RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.RECORD_AUDIO)
        if (!granted && micStatus == RuntimePermissionStatus.PERMANENTLY_DENIED) {
            pendingBlocked = Manifest.permission.RECORD_AUDIO
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permPrefs.markPermissionRequested(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (granted) permPrefs.setWorkflowNotificationsEnabled(true)
        notifStatus = RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.POST_NOTIFICATIONS)
        if (!granted && notifStatus == RuntimePermissionStatus.PERMANENTLY_DENIED) {
            pendingBlocked = Manifest.permission.POST_NOTIFICATIONS
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.onboarding_setup_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = stringResource(R.string.onboarding_setup_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        NeuronCard(modifier = Modifier.testTag("onboarding_quick_checklist")) {
            Text(stringResource(R.string.setup_checklist_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = currentLanguage == com.example.feature.AppLanguage.SYSTEM,
                    onClick = { onSelectLanguage(com.example.feature.AppLanguage.SYSTEM) },
                    label = { Text(stringResource(R.string.lang_system)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = currentLanguage == com.example.feature.AppLanguage.INDONESIAN,
                    onClick = { onSelectLanguage(com.example.feature.AppLanguage.INDONESIAN) },
                    label = { Text("ID") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = currentLanguage == com.example.feature.AppLanguage.ENGLISH,
                    onClick = { onSelectLanguage(com.example.feature.AppLanguage.ENGLISH) },
                    label = { Text("EN") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.privacy_local_only), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = localOnlyEnabled, onCheckedChange = onToggleLocalOnly)
            }
        }

        NeuronCard(modifier = Modifier.testTag("onboarding_permissions_card")) {
            Text(
                stringResource(R.string.onboarding_perms_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.onboarding_perms_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OnboardingPermissionRow(
                title = stringResource(R.string.perm_mic_title),
                status = micStatus,
                buttonTag = "onboarding_perm_mic_btn",
                onAction = {
                    when (micStatus) {
                        RuntimePermissionStatus.NOT_REQUESTED,
                        RuntimePermissionStatus.DENIED_CAN_RETRY -> pendingRationale = Manifest.permission.RECORD_AUDIO
                        RuntimePermissionStatus.PERMANENTLY_DENIED -> pendingBlocked = Manifest.permission.RECORD_AUDIO
                        else -> Unit
                    }
                },
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            OnboardingPermissionRow(
                title = stringResource(R.string.perm_notif_title),
                status = notifStatus,
                buttonTag = "onboarding_perm_notif_btn",
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        when (notifStatus) {
                            RuntimePermissionStatus.NOT_REQUESTED,
                            RuntimePermissionStatus.DENIED_CAN_RETRY -> pendingRationale = Manifest.permission.POST_NOTIFICATIONS
                            RuntimePermissionStatus.PERMANENTLY_DENIED -> pendingBlocked = Manifest.permission.POST_NOTIFICATIONS
                            else -> Unit
                        }
                    }
                },
            )
        }

        NeuronCard(
            onClick = { onChoose(ManageRoute.PROVIDERS) },
            modifier = Modifier.testTag("onboarding_add_provider_card"),
        ) {
            OnboardingFeatureRow(
                Icons.Rounded.CloudQueue,
                stringResource(R.string.onboarding_choice_cloud_title),
                stringResource(R.string.onboarding_choice_cloud_body),
            )
        }

        NeuronCard(
            onClick = { onChoose(ManageRoute.LOCAL_AI) },
            modifier = Modifier.testTag("onboarding_local_ai_card"),
        ) {
            OnboardingFeatureRow(
                Icons.Rounded.Memory,
                stringResource(R.string.onboarding_choice_local_title),
                stringResource(R.string.onboarding_choice_local_body),
            )
        }

        NeuronCard(
            onClick = { onChoose(null) },
            modifier = Modifier.testTag("onboarding_explore_first_card"),
        ) {
            OnboardingFeatureRow(
                Icons.Rounded.Forum,
                stringResource(R.string.onboarding_choice_skip_title),
                stringResource(R.string.onboarding_choice_skip_body),
            )
        }
    }

    pendingRationale?.let { perm ->
        val isMic = perm == Manifest.permission.RECORD_AUDIO
        NeuronPermissionRationaleDialog(
            icon = if (isMic) Icons.Rounded.Mic else Icons.Rounded.NotificationsActive,
            title = stringResource(if (isMic) R.string.perm_mic_title else R.string.perm_notif_title),
            explanation = stringResource(if (isMic) R.string.perm_mic_rationale else R.string.perm_notif_rationale),
            onContinueToOsDialog = {
                pendingRationale = null
                if (isMic) micLauncher.launch(perm)
                else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notifLauncher.launch(perm)
            },
            onDismiss = {
                pendingRationale = null
                permPrefs.markPermissionRequested(perm)
                if (isMic) micStatus = RuntimePermissionEvaluator.evaluateForContext(context, perm)
                else notifStatus = RuntimePermissionEvaluator.evaluateForContext(context, perm)
            },
        )
    }

    pendingBlocked?.let { perm ->
        val isMic = perm == Manifest.permission.RECORD_AUDIO
        NeuronPermissionBlockedDialog(
            title = stringResource(if (isMic) R.string.perm_mic_title else R.string.perm_notif_title),
            explanation = stringResource(if (isMic) R.string.perm_mic_permanently_denied else R.string.perm_notif_permanently_denied),
            onOpenSettings = {
                pendingBlocked = null
                RuntimePermissionEvaluator.openAppPermissionSettings(context)
            },
            onDismiss = { pendingBlocked = null },
        )
    }
}

@Composable
private fun OnboardingPermissionRow(
    title: String,
    status: RuntimePermissionStatus,
    buttonTag: String,
    onAction: () -> Unit,
) {
    val allowed = status == RuntimePermissionStatus.GRANTED || status == RuntimePermissionStatus.NOT_REQUIRED_ON_API
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            val statusRes = when (status) {
                RuntimePermissionStatus.GRANTED -> R.string.perm_status_granted
                RuntimePermissionStatus.NOT_REQUIRED_ON_API -> R.string.perm_status_auto_api
                RuntimePermissionStatus.NOT_REQUESTED -> R.string.perm_status_not_requested
                RuntimePermissionStatus.DENIED_CAN_RETRY -> R.string.perm_status_denied
                RuntimePermissionStatus.PERMANENTLY_DENIED -> R.string.perm_status_permanently_denied
            }
            Text(stringResource(statusRes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (allowed) {
            NeuronStatusPill(
                label = stringResource(R.string.perm_status_granted),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        } else {
            OutlinedButton(
                onClick = onAction,
                modifier = Modifier.heightIn(min = 48.dp).testTag(buttonTag),
            ) {
                Text(
                    stringResource(
                        if (status == RuntimePermissionStatus.PERMANENTLY_DENIED) R.string.perm_manage_btn
                        else R.string.perm_grant_btn,
                    ),
                )
            }
        }
    }
}

@Composable
private fun OnboardingFeatureRow(icon: ImageVector, title: String, body: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
