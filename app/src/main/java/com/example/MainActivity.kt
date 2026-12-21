package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.domain.PrivacyMode
import com.example.feature.*
import com.example.ui.components.LocalSpotlightRegistry
import com.example.ui.components.SpotlightCoachOverlay
import com.example.ui.components.SpotlightRegistry
import com.example.ui.components.spotlightTarget
import com.example.ui.screens.*
import com.example.ui.theme.NeuronTheme

class MainActivity : ComponentActivity() {
    private val latestIntentFlow = kotlinx.coroutines.flow.MutableStateFlow<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        latestIntentFlow.value = intent
        val app = application as NeuronApplication

        setContent {
            val viewModel: NeuronViewModel = viewModel(factory = NeuronViewModel.factory(app.container))
            val themeConfig by viewModel.themeConfig.collectAsStateWithLifecycle()
            val onboardingCompleted by viewModel.onboardingCompleted.collectAsStateWithLifecycle()
            val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
            val policy by viewModel.routingPolicy.collectAsStateWithLifecycle()
            val activeIntent by latestIntentFlow.collectAsStateWithLifecycle()
            val baseContext = LocalContext.current
            val localizedContext = remember(baseContext, appLanguage) {
                appLanguage.wrapContext(baseContext)
            }

            LaunchedEffect(activeIntent) {
                dispatchIncomingIntent(activeIntent, baseContext, viewModel)
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity,
            ) {
                NeuronTheme(themeConfig = themeConfig) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        when (onboardingCompleted) {
                            null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                            false -> OnboardingScreen(
                                currentLanguage = appLanguage,
                                localOnlyEnabled = policy?.privacyMode == "LOCAL_ONLY",
                                onSelectLanguage = { viewModel.setAppLanguage(it) },
                                onToggleLocalOnly = { viewModel.setGlobalPrivacyMode(if (it) PrivacyMode.LOCAL_ONLY else PrivacyMode.STANDARD) },
                                onFinish = { route, launchTour -> viewModel.completeOnboarding(route, launchTour) },
                            )
                            true -> NeuronWorkspaceScaffold(viewModel)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        latestIntentFlow.value = intent
    }
}

@Suppress("DEPRECATION")
internal fun dispatchIncomingIntent(
    intent: Intent?,
    context: android.content.Context,
    viewModel: NeuronViewModel,
) {
    val action = intent?.action ?: return
    when (action) {
        Intent.ACTION_SEND -> {
            val mime = intent.type.orEmpty().lowercase()
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            val sharedStream = intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
            when {
                mime.startsWith("text/") && !sharedText.isNullOrBlank() -> {
                    viewModel.handleIncomingSharedText(sharedText)
                }
                (mime.startsWith("text/") || mime == "application/pdf") && sharedStream != null -> {
                    viewModel.selectTab(MainTab.CHAT)
                    viewModel.attachFileFromUri(context, sharedStream)
                }
                !sharedText.isNullOrBlank() -> {
                    viewModel.handleIncomingSharedText(sharedText)
                }
            }
        }
        "com.aistudio.neuron.ACTION_NEW_CHAT" -> viewModel.createConversation()
        "com.aistudio.neuron.ACTION_OPEN_KNOWLEDGE" -> viewModel.selectTab(MainTab.KNOWLEDGE)
        com.example.background.AppUpdateNotifier.ACTION_SHOW_UPDATE -> viewModel.forceShowRemoteUpdatePopup()
    }
}

@Composable
private fun NeuronWorkspaceScaffold(viewModel: NeuronViewModel) {
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val activeConvId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val activeTeamRoomId by viewModel.activeTeamRoomId.collectAsStateWithLifecycle()
    val modules by viewModel.modules.collectAsStateWithLifecycle()
    val busyOp by viewModel.busyOperation.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val pendingTool by viewModel.pendingToolConfirmation.collectAsStateWithLifecycle()
    val autoUpdatePopup by viewModel.autoUpdatePopup.collectAsStateWithLifecycle()
    val apkDownloadState by viewModel.apkDownloadState.collectAsStateWithLifecycle()
    val needsInstallPerm by viewModel.needsInstallPermission.collectAsStateWithLifecycle()
    val showTour by viewModel.showFeatureTour.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val spotlightRegistry = remember { SpotlightRegistry() }

    LaunchedEffect(settings.isNotEmpty()) {
        if (settings.isNotEmpty()) viewModel.checkAutoUpdateIfDue()
    }

    LaunchedEffect(snackbarMsg) {
        snackbarMsg?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeSnackbar()
        }
    }

    fun isEnabled(key: String) = modules.firstOrNull { it.moduleKey == key }?.isEnabled ?: true

    val visibleTabs = remember(modules) {
        buildList {
            add(MainTab.CHAT)
            if (isEnabled("knowledge")) add(MainTab.KNOWLEDGE)
            if (isEnabled("agents")) add(MainTab.AGENTS)
            if (isEnabled("workflows") && isEnabled("agents")) add(MainTab.WORKFLOWS)
            add(MainTab.MANAGE)
        }
    }

    val safeTab = if (currentTab in visibleTabs) currentTab else MainTab.CHAT
    val inFullScreenRoom = (safeTab == MainTab.CHAT && activeConvId != null) ||
        (safeTab == MainTab.AGENTS && activeTeamRoomId != null)

    CompositionLocalProvider(LocalSpotlightRegistry provides spotlightRegistry) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail && !inFullScreenRoom) {
                        NavigationBar(windowInsets = WindowInsets.navigationBars) {
                            visibleTabs.forEach { tab ->
                                val (icon, labelRes, tag) = tabMeta(tab)
                                NavigationBarItem(
                                    selected = safeTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = stringResource(labelRes)) },
                                    label = { Text(stringResource(labelRes), maxLines = 1) },
                                    modifier = Modifier.spotlightTarget(tag).testTag(tag),
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding),
                ) {
                    if (useRail && !inFullScreenRoom) {
                        NavigationRail {
                            visibleTabs.forEach { tab ->
                                val (icon, labelRes, tag) = tabMeta(tab)
                                NavigationRailItem(
                                    selected = safeTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = stringResource(labelRes)) },
                                    label = { Text(stringResource(labelRes)) },
                                    modifier = Modifier.spotlightTarget(tag).testTag(tag),
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        if (busyOp != null) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        when (safeTab) {
                            MainTab.CHAT -> ChatScreen(viewModel)
                            MainTab.KNOWLEDGE -> KnowledgeScreen(viewModel)
                            MainTab.AGENTS -> AgentsScreen(viewModel)
                            MainTab.WORKFLOWS -> WorkflowsScreen(viewModel)
                            MainTab.MANAGE -> ManageScreen(viewModel)
                        }
                    }
                }
            }

            if (showTour) {
                SpotlightCoachOverlay(
                    registry = spotlightRegistry,
                    isIndonesian = appLanguage.isIndonesianActive(),
                    onNavigateTab = { targetTab ->
                        if (targetTab == MainTab.CHAT) viewModel.openConversation(null)
                        if (targetTab == MainTab.AGENTS) viewModel.openTeamRoom(null)
                        viewModel.selectTab(targetTab)
                    },
                    onFinish = { viewModel.completeFeatureTour() },
                )
            }
        }
    }

    pendingTool?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissToolConfirmation() },
            title = { Text("Confirm Tool Action") },
            text = { Text(pending.actionSummary) },
            confirmButton = {
                Button(onClick = {
                    viewModel.dismissToolConfirmation()
                    viewModel.invokeTool(pending.tool, pending.inputJson, confirmed = true)
                }) { Text("Allow Once") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissToolConfirmation() }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    autoUpdatePopup?.let { popup ->
        AutoUpdateChangelogDialog(
            popup = popup,
            downloadState = apkDownloadState,
            needsInstallPermission = needsInstallPerm,
            onDismiss = { viewModel.dismissAutoUpdatePopup() },
            onDontShowToday = { viewModel.suppressAutoUpdatePopupToday() },
            onBackup = { viewModel.exportBackup(password = null) },
            onOpenRelease = { url -> AppVersionMetadata.openReleasePage(context, url) },
            onDownloadApk = { release -> viewModel.downloadAndPrepareUpdate(release) },
            onCancelDownload = { viewModel.cancelApkDownload() },
            onInstallNow = { viewModel.installDownloadedApk() },
            onOpenPermissionSettings = { viewModel.openInstallPermissionSettings() },
        )
    }
}

private fun tabMeta(tab: MainTab) = when (tab) {
    MainTab.CHAT -> Triple(Icons.Rounded.Forum, R.string.nav_chat, "nav_chat")
    MainTab.KNOWLEDGE -> Triple(Icons.Rounded.MenuBook, R.string.nav_knowledge, "nav_knowledge")
    MainTab.AGENTS -> Triple(Icons.Rounded.SmartToy, R.string.nav_agents, "nav_agents")
    MainTab.WORKFLOWS -> Triple(Icons.Rounded.AccountTree, R.string.nav_workflows, "nav_workflows")
    MainTab.MANAGE -> Triple(Icons.Rounded.Tune, R.string.nav_manage, "nav_manage")
}
