package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.core.content.ContextCompat
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.common.DurationFormatter
import com.example.core.database.ConversationEntity
import com.example.core.database.MessageEntity
import com.example.core.database.MessagePartEntity
import com.example.core.domain.PrivacyMode
import com.example.feature.ArtifactItem
import com.example.feature.ArtifactSupport
import com.example.feature.ManageRoute
import com.example.feature.NeuronTtsCodec
import com.example.feature.NeuronViewModel
import com.example.feature.PromptLibraryCodec
import com.example.feature.ResolvedBranchNode
import com.example.feature.setDefaultChatModel
import com.example.integrations.providers.StreamRecoveryHelper
import com.example.ui.components.*
import com.example.ui.theme.BubbleStyle
import com.example.ui.theme.LocalBubbleStyle
import com.example.ui.theme.LocalNeuronColors
import com.example.ui.theme.MonoCodeStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

@Composable
fun ChatScreen(viewModel: NeuronViewModel) {
    val activeConvId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val activeConv = conversations.firstOrNull { it.id == activeConvId }

    if (activeConv != null) {
        BackHandler { viewModel.openConversation(null) }
        ChatDetailPane(viewModel = viewModel, conversation = activeConv)
    } else {
        ConversationListPane(viewModel = viewModel, conversations = conversations)
    }
}

@Composable
private fun ConversationListPane(
    viewModel: NeuronViewModel,
    conversations: List<ConversationEntity>,
) {
    val models by viewModel.models.collectAsStateWithLifecycle()
    val policy by viewModel.routingPolicy.collectAsStateWithLifecycle()
    val query by viewModel.chatSearchQuery.collectAsStateWithLifecycle()
    val hits by viewModel.globalSearchResults.collectAsStateWithLifecycle()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.nav_chat), style = MaterialTheme.typography.headlineMedium)
                    val statusLabel = if (policy?.privacyMode == "LOCAL_ONLY") {
                        stringResource(R.string.mode_local_only)
                    } else {
                        stringResource(R.string.mode_hybrid_ready, models.size)
                    }
                    Text(statusLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { viewModel.replayFeatureTour() },
                        modifier = Modifier.testTag("chat_help_tour_button"),
                    ) {
                        Icon(Icons.Rounded.HelpOutline, contentDescription = stringResource(R.string.tour_replay))
                    }
                    IconButton(
                        onClick = { viewModel.openTeamsSection() },
                        modifier = Modifier.spotlightTarget("chat_open_teams_button").testTag("chat_open_teams_button"),
                    ) {
                        Icon(Icons.Rounded.Groups, contentDescription = stringResource(R.string.manage_teams))
                    }
                    FilledTonalIconButton(
                        onClick = { viewModel.createConversation() },
                        modifier = Modifier.testTag("new_chat_button"),
                    ) {
                        Icon(Icons.Rounded.AddComment, contentDescription = stringResource(R.string.chat_new))
                    }
                }
            }

            if (models.isEmpty()) {
                Spacer(Modifier.height(10.dp))
                NeuronBanner(
                    icon = Icons.Rounded.Key,
                    title = stringResource(R.string.chat_no_model_banner_title),
                    body = stringResource(R.string.chat_no_model_banner_body),
                )
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = { viewModel.openManageRoute(ManageRoute.PROVIDERS) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("chat_configure_provider_btn"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_configure_provider))
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::updateChatSearchQuery,
                placeholder = { Text(stringResource(R.string.chat_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateChatSearchQuery("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().testTag("chat_search_input"),
            )
            Spacer(Modifier.height(12.dp))

            if (hits.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center,
                ) {
                    NeuronEmptyState(
                        icon = Icons.Rounded.Forum,
                        title = stringResource(R.string.chat_empty_title),
                        description = stringResource(R.string.chat_empty_body),
                        actionLabel = stringResource(R.string.chat_new),
                        onAction = { viewModel.createConversation() },
                        testTag = "empty_new_chat_button",
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    items(hits, key = { it.conversation.id }) { hit ->
                        val conv = hit.conversation
                        val modelName = models.firstOrNull { it.id == conv.modelId }?.displayName
                            ?: stringResource(R.string.chat_default_model)
                        NeuronCard(
                            onClick = { viewModel.openConversation(conv.id) },
                            modifier = Modifier.testTag("conversation_card_${conv.id}"),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = conv.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { viewModel.deleteConversation(conv.id) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.action_delete),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            if (!hit.snippet.isNullOrBlank()) {
                                Text(
                                    text = hit.snippet,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                NeuronStatusPill(label = modelName)
                                if (hit.matchCount > 0 && query.isNotBlank()) {
                                    NeuronStatusPill(
                                        label = stringResource(R.string.chat_search_matches, hit.matchCount),
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                                if (conv.privacyMode == "LOCAL_ONLY") {
                                    NeuronStatusPill(
                                        label = "LOCAL",
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                if (conv.useRag) {
                                    NeuronStatusPill(label = "RAG")
                                }
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { viewModel.createConversation() },
            icon = { Icon(Icons.Rounded.AddComment, contentDescription = null) },
            text = { Text(stringResource(R.string.chat_new)) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp)
                .spotlightTarget("new_chat_fab")
                .testTag("new_chat_fab"),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatDetailPane(
    viewModel: NeuronViewModel,
    conversation: ConversationEntity,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val threadNodes by viewModel.activeThreadNodes.collectAsStateWithLifecycle()
    val messageParts by viewModel.activeMessageParts.collectAsStateWithLifecycle()
    val promptTemplates by viewModel.promptTemplates.collectAsStateWithLifecycle()
    val draft by viewModel.chatDraft.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val kbs by viewModel.knowledgeBases.collectAsStateWithLifecycle()
    val pendingAttachment by viewModel.pendingAttachment.collectAsStateWithLifecycle()
    val thinkModeEnabled by viewModel.thinkModeEnabled.collectAsStateWithLifecycle()
    val activeMcpServerIds by viewModel.activeMcpServerIds.collectAsStateWithLifecycle()
    val mcpServers by viewModel.mcpServers.collectAsStateWithLifecycle()
    val allTools by viewModel.tools.collectAsStateWithLifecycle()
    val ttsPrefs by viewModel.ttsPrefs.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    val reasoningByMessage = remember(messageParts) {
        messageParts
            .filter { it.partType == "REASONING" }
            .associateBy { it.messageId }
    }
    val artifacts = remember(threadNodes) {
        ArtifactSupport.extractArtifactsFromNodes(threadNodes)
    }

    var showConfigSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showTtsSettingsSheet by remember { mutableStateOf(false) }
    var showArtifactsListSheet by remember { mutableStateOf(false) }
    var activePlaygroundArtifact by remember { mutableStateOf<ArtifactItem?>(null) }
    var editingMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var editBuffer by remember { mutableStateOf("") }

    // SAF Save Code/Artifact state
    var pendingSaveCode by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    val saveDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val payload = pendingSaveCode
        pendingSaveCode = null
        if (uri != null && payload != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(payload.third.toByteArray(Charsets.UTF_8))
                        } ?: error("Cannot open destination stream")
                    }.isSuccess
                }
                viewModel.notify(if (ok) "Saved ${payload.second}" else "Failed to save file")
            }
        }
    }
    val requestSaveCode: (String, String, String) -> Unit = { lang, title, code ->
        val meta = ArtifactSupport.suggestedFileMeta(lang, title)
        pendingSaveCode = Triple(lang, meta.fileName, code)
        saveDocLauncher.launch(meta.fileName)
    }

    val voiceState = rememberDeviceVoiceInput(
        context = context,
        onFinalText = { spoken ->
            val merged = if (draft.isBlank()) spoken else "${draft.trimEnd()} $spoken"
            viewModel.updateChatDraft(merged)
        },
        onNotice = { viewModel.notify(it) },
    )

    val ttsController = rememberNeuronTtsController(context)
    var wasGenerating by remember { mutableStateOf(false) }
    LaunchedEffect(isGenerating) {
        if (wasGenerating && !isGenerating && ttsPrefs.autoReadReplies) {
            val latest = threadNodes.lastOrNull()?.message
            if (latest != null && latest.role == "ASSISTANT" && latest.status == "COMPLETED" && latest.content.isNotBlank()) {
                ttsController.speak(
                    messageId = latest.id,
                    rawMarkdown = latest.content,
                    prefs = ttsPrefs,
                    requestCloudAudio = { txt, voice, pid -> viewModel.requestCloudTtsAudio(txt, voice, pid) },
                    onNotice = { viewModel.notify(it) },
                )
            }
        }
        wasGenerating = isGenerating
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.attachFileFromUri(context, uri)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.attachFileFromUri(context, uri)
    }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraCaptureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (saved && uri != null) {
            viewModel.attachFileFromUri(context, uri)
        }
    }
    val cameraDeniedMsg = stringResource(R.string.chat_camera_denied)
    val cameraUnavailableMsg = stringResource(R.string.chat_camera_unavailable)
    fun launchCameraCapture() {
        val uri = createTempCameraCaptureUri(context)
        if (uri == null) {
            viewModel.notify(cameraUnavailableMsg)
            return
        }
        pendingCameraUri = uri
        runCatching { cameraCaptureLauncher.launch(uri) }
            .onFailure {
                pendingCameraUri = null
                viewModel.notify(cameraUnavailableMsg)
            }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            viewModel.notify(cameraDeniedMsg)
        }
    }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showMcpSheet by remember { mutableStateOf(false) }

    // Non-fighting smart stick-to-bottom scroll tracking
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    val isAtBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            if (info.totalItemsCount == 0 || lastVisible == null) {
                true
            } else {
                lastVisible.index >= info.totalItemsCount - 1 &&
                    (lastVisible.offset + lastVisible.size) <= info.viewportEndOffset + 96
            }
        }
    }
    var stickToBottom by remember(conversation.id) { mutableStateOf(true) }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to isAtBottom }
            .distinctUntilChanged()
            .collect { (scrolling, atBottom) ->
                if (scrolling && !atBottom) {
                    stickToBottom = false
                } else if (!scrolling && atBottom) {
                    stickToBottom = true
                }
            }
    }

    suspend fun scrollToTrueBottom() {
        val lastIdx = threadNodes.lastIndex
        if (lastIdx < 0) return
        val info = listState.layoutInfo
        val lastVisible = info.visibleItemsInfo.lastOrNull { it.index == lastIdx }
        if (lastVisible != null) {
            val overflow = (lastVisible.offset + lastVisible.size) - info.viewportEndOffset
            if (overflow > 0) {
                listState.scrollBy(overflow.toFloat())
            }
        } else {
            listState.scrollToItem(lastIdx, 100_000)
        }
    }

    val lastNode = threadNodes.lastOrNull()
    val lastContentLen = lastNode?.message?.content?.length ?: 0
    val lastReasoningLen = lastNode?.message?.id?.let { reasoningByMessage[it]?.content?.length } ?: 0

    // Force stick when user sends a brand-new message
    LaunchedEffect(threadNodes.size) {
        if (lastNode?.message?.role == "USER") {
            stickToBottom = true
            scrollToTrueBottom()
        } else if (stickToBottom && !listState.isScrollInProgress) {
            scrollToTrueBottom()
        }
    }

    // Gentle follow ONLY when user has not scrolled away
    LaunchedEffect(lastContentLen, lastReasoningLen, imeVisible) {
        if (stickToBottom && !listState.isScrollInProgress && threadNodes.isNotEmpty()) {
            scrollToTrueBottom()
        }
    }

    val selectedModel = models.firstOrNull { it.id == conversation.modelId }
        ?: models.firstOrNull { it.isDefaultChat }
    val currentModelName = selectedModel?.displayName
        ?: stringResource(R.string.chat_no_model_selected)

    val openArtifactForCode: (String, String) -> Unit = { lang, code ->
        val norm = ArtifactSupport.normalizeLanguage(lang)
        val matched = artifacts.lastOrNull {
            it.language == norm && it.code.trim() == code.trim()
        }
        activePlaygroundArtifact = matched ?: ArtifactItem(
            id = "ad_hoc_${code.hashCode()}",
            groupKey = "$norm:adhoc",
            version = 1,
            title = ArtifactSupport.inferTitle(norm, code, 1),
            language = norm,
            code = code,
            messageId = "",
            createdAt = System.currentTimeMillis(),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        // Editorial Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            border = null,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                ) {
                    IconButton(onClick = { viewModel.openConversation(null) }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = conversation.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = { showModelSheet = true },
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(top = 2.dp)
                                .testTag("chat_model_pill"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = currentModelName + if (conversation.privacyMode == "LOCAL_ONLY") " · LOCAL" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Icon(
                                    Icons.Rounded.ExpandMore,
                                    contentDescription = stringResource(R.string.chat_select_model),
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        if (artifacts.isNotEmpty()) {
                            Surface(
                                onClick = {
                                    if (artifacts.size == 1) {
                                        activePlaygroundArtifact = artifacts.first()
                                    } else {
                                        showArtifactsListSheet = true
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(top = 2.dp)
                                    .testTag("chat_artifacts_pill"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.PlayCircleOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Text(
                                        text = "${artifacts.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
                // Notes-inspired floating pill capsule grouping secondary header actions
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showTtsSettingsSheet = true },
                            modifier = Modifier.testTag("chat_tts_settings_button"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = stringResource(R.string.tts_settings_title),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IconButton(
                            onClick = { viewModel.openManageRoute(ManageRoute.PROMPT_LIBRARY) },
                            modifier = Modifier.testTag("chat_prompts_button"),
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = stringResource(R.string.manage_prompts),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                val md = viewModel.exportConversationMarkdown(conversation, currentModelName)
                                launchMarkdownShare(context, conversation.title, md)
                            },
                            enabled = threadNodes.isNotEmpty(),
                            modifier = Modifier.testTag("chat_export_button"),
                        ) {
                            Icon(
                                Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.chat_export_markdown),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IconButton(
                            onClick = { showConfigSheet = true },
                            modifier = Modifier.testTag("chat_settings_button"),
                        ) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.chat_settings),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }

        // Messages area with floating Jump to latest pill
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp),
            ) {
                if (threadNodes.isEmpty()) {
                    item {
                        EditorialStarterView(
                            onPickPrompt = { prompt -> viewModel.updateChatDraft(prompt) },
                        )
                    }
                } else {
                    items(threadNodes, key = { it.message.id }) { node ->
                        val msg = node.message
                        val reasoningPart = reasoningByMessage[msg.id]
                        val msgArtifacts = artifacts.filter { it.messageId == msg.id }
                        val reading = ttsController.activeMessageId == msg.id && (ttsController.isPlaying || ttsController.isLoadingCloud)
                        MessageBubble(
                            node = node,
                            reasoningPart = reasoningPart,
                            messageArtifacts = msgArtifacts,
                            isSpeaking = reading,
                            onCopy = {
                                putPlainClip(context, msg.content)
                                viewModel.notify("Message copied.")
                            },
                            onSpeak = {
                                ttsController.speak(
                                    messageId = msg.id,
                                    rawMarkdown = msg.content,
                                    prefs = ttsPrefs,
                                    requestCloudAudio = { txt, voice, pid -> viewModel.requestCloudTtsAudio(txt, voice, pid) },
                                    onNotice = { viewModel.notify(it) },
                                )
                            },
                            onRetry = { viewModel.retryMessage(msg) },
                            onRetryNoThink = { viewModel.retryWithoutThinking(msg) },
                            onEdit = {
                                editingMessage = msg
                                editBuffer = msg.content
                            },
                            onSwitchBranch = { delta -> viewModel.switchBranch(node, delta) },
                            onCodeCopied = { viewModel.notify(it) },
                            onRunCode = openArtifactForCode,
                            onSaveCode = { lang, code ->
                                requestSaveCode(lang, ArtifactSupport.inferTitle(lang, code), code)
                            },
                            onOpenArtifact = { art -> activePlaygroundArtifact = art },
                        )
                    }
                }
            }

            // Floating "Jump to latest ↓" pill when user scrolled away
            androidx.compose.animation.AnimatedVisibility(
                visible = !isAtBottom && threadNodes.isNotEmpty(),
                enter = fadeIn() + scaleIn(initialScale = 0.85f),
                exit = fadeOut() + scaleOut(targetScale = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
            ) {
                Surface(
                    onClick = {
                        stickToBottom = true
                        scope.launch { scrollToTrueBottom() }
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("chat_jump_to_latest_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (isGenerating) {
                                stringResource(R.string.chat_jump_streaming)
                            } else {
                                stringResource(R.string.chat_jump_latest)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                        )
                        Icon(
                            Icons.Rounded.ArrowDownward,
                            contentDescription = stringResource(R.string.chat_jump_latest),
                            tint = MaterialTheme.colorScheme.inverseOnSurface,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // Attachment chip preview
        pendingAttachment?.let { att ->
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                shape = MaterialTheme.shapes.small,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${att.name} (${att.mimeType})",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.clearPendingAttachment() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove attachment", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        val slashMatches = remember(draft, promptTemplates) {
            PromptLibraryCodec.matchSlashQuery(draft, promptTemplates)
        }
        NeuronTtsPlayerBar(
            controller = ttsController,
            onCycleSpeed = {
                val nextSpeed = NeuronTtsCodec.nextSpeed(ttsPrefs.speechRate)
                viewModel.updateTtsPrefs { it.copy(speechRate = nextSpeed) }
                ttsController.updatePlaybackSpeed(nextSpeed)
            },
            onOpenSettings = { showTtsSettingsSheet = true },
        )
        AnimatedVisibility(visible = voiceState.isListening) {
            VoiceCaptureBanner(
                transcript = voiceState.partialText,
                onFinish = voiceState.stop,
            )
        }
        AnimatedVisibility(visible = slashMatches.isNotEmpty()) {
            CommandSuggestionCard(
                items = slashMatches,
                onSelect = { tpl -> viewModel.updateChatDraft(tpl.content) },
                onOpenLibrary = { viewModel.openManageRoute(ManageRoute.PROMPT_LIBRARY) },
            )
        }

        // Compact active mode chips above composer (Think Off / Active MCP Plugins)
        if (!thinkModeEnabled || activeMcpServerIds.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!thinkModeEnabled) {
                    Surface(
                        onClick = { viewModel.setThinkModeEnabled(true) },
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("chat_think_off_status_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.chat_think_off_pill),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
                if (activeMcpServerIds.isNotEmpty()) {
                    Surface(
                        onClick = { showMcpSheet = true },
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("chat_mcp_active_status_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Extension,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.chat_mcp_active_pill, activeMcpServerIds.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }

        // Editorial Composer
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box {
                    IconButton(
                        onClick = { showAttachMenu = true },
                        modifier = Modifier.testTag("chat_attach_button"),
                    ) {
                        Icon(Icons.Rounded.AddCircleOutline, contentDescription = stringResource(R.string.chat_attach))
                    }
                    ChatFloatingAttachmentMenu(
                        expanded = showAttachMenu,
                        onDismiss = { showAttachMenu = false },
                        thinkEnabled = thinkModeEnabled,
                        activeMcpCount = activeMcpServerIds.size,
                        onCameraClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                launchCameraCapture()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        onPhotosClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onFilesClick = {
                            filePicker.launch(
                                arrayOf(
                                    "text/*",
                                    "application/pdf",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                ),
                            )
                        },
                        onPluginsClick = { showMcpSheet = true },
                        onToggleThink = { viewModel.toggleThinkMode() },
                    )
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = viewModel::updateChatDraft,
                    placeholder = { Text(stringResource(R.string.chat_input_hint)) },
                    maxLines = 5,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.weight(1f).testTag("chat_input_field"),
                )
                IconButton(
                    onClick = voiceState.toggle,
                    modifier = Modifier.testTag("chat_voice_button"),
                ) {
                    Icon(
                        imageVector = if (voiceState.isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = stringResource(R.string.chat_voice_input),
                        tint = if (voiceState.isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isGenerating) {
                    FilledIconButton(
                        onClick = { viewModel.cancelGeneration() },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier.testTag("chat_stop_button"),
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.action_cancel))
                    }
                } else {
                    FilledIconButton(
                        onClick = {
                            stickToBottom = true
                            viewModel.sendMessage(draft)
                        },
                        enabled = draft.isNotBlank(),
                        modifier = Modifier.testTag("chat_send_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.chat_send))
                    }
                }
            }
        }
    }

    activePlaygroundArtifact?.let { art ->
        val versions = remember(art.groupKey, artifacts) {
            artifacts.filter { it.groupKey == art.groupKey }.ifEmpty { listOf(art) }
        }
        NeuronPlaygroundDialog(
            initialArtifact = art,
            allVersions = versions,
            localOnly = conversation.privacyMode == "LOCAL_ONLY",
            onDismiss = { activePlaygroundArtifact = null },
            onSaveCode = requestSaveCode,
            onIterateInChat = { prompt -> viewModel.updateChatDraft(prompt) },
            onCopied = { viewModel.notify(it) },
        )
    }

    if (showArtifactsListSheet) {
        ModalBottomSheet(
            onDismissRequest = { showArtifactsListSheet = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.playground_artifacts_title, artifacts.size),
                    style = MaterialTheme.typography.titleMedium,
                )
                artifacts.reversed().forEach { art ->
                    Surface(
                        onClick = {
                            showArtifactsListSheet = false
                            activePlaygroundArtifact = art
                        },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(art.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${art.language.uppercase(Locale.US)} · v${art.version} · ${art.lineCount} lines",
                                    style = MonoCodeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Open Playground", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    if (showModelSheet) {
        ModelSelectorBottomSheet(
            models = models,
            providers = providers,
            selectedModelId = conversation.modelId,
            onSelectModel = { m ->
                viewModel.updateConversationConfig(conversation.id, modelId = m.id, updateModel = true)
            },
            onSetDefaultModel = { m ->
                viewModel.setDefaultChatModel(m)
                viewModel.updateConversationConfig(conversation.id, modelId = m.id, updateModel = true)
            },
            onOpenProviders = { viewModel.openManageRoute(ManageRoute.PROVIDERS) },
            onDismiss = { showModelSheet = false },
        )
    }

    if (showTtsSettingsSheet) {
        TtsSettingsBottomSheet(
            prefs = ttsPrefs,
            providers = providers,
            localOnlyActive = conversation.privacyMode == "LOCAL_ONLY",
            onUpdatePrefs = { transform -> viewModel.updateTtsPrefs(transform) },
            onDismiss = { showTtsSettingsSheet = false },
        )
    }

    if (showMcpSheet) {
        McpPluginsPickerSheet(
            servers = mcpServers,
            tools = allTools,
            activeServerIds = activeMcpServerIds,
            onToggleServer = { id -> viewModel.toggleMcpServerForChat(id) },
            onClearAll = { viewModel.clearActiveMcpServers() },
            onOpenManageMcp = { viewModel.openManageRoute(ManageRoute.TOOLS_MCP) },
            onDismiss = { showMcpSheet = false },
        )
    }

    // Per-conversation configuration dialog
    if (showConfigSheet) {
        AlertDialog(
            onDismissRequest = { showConfigSheet = false },
            title = { Text(stringResource(R.string.chat_settings)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.chat_select_model), style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(
                        onClick = {
                            showConfigSheet = false
                            showModelSheet = true
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(currentModelName, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.privacy_local_only), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = conversation.privacyMode == "LOCAL_ONLY",
                            onCheckedChange = { checked ->
                                viewModel.updateConversationConfig(
                                    conversation.id,
                                    privacyMode = if (checked) PrivacyMode.LOCAL_ONLY else PrivacyMode.STANDARD,
                                )
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.chat_use_memory), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = conversation.useMemory,
                            onCheckedChange = { viewModel.updateConversationConfig(conversation.id, useMemory = it) },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.chat_use_rag), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = conversation.useRag,
                            onCheckedChange = { checked ->
                                val fallbackKb = conversation.knowledgeBaseId ?: kbs.firstOrNull()?.id
                                viewModel.updateConversationConfig(
                                    conversation.id,
                                    useRag = checked,
                                    knowledgeBaseId = fallbackKb,
                                    updateKb = true,
                                )
                            },
                        )
                    }
                    if (conversation.useRag && kbs.isNotEmpty()) {
                        kbs.forEach { kb ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                RadioButton(
                                    selected = conversation.knowledgeBaseId == kb.id,
                                    onClick = {
                                        viewModel.updateConversationConfig(
                                            conversation.id,
                                            knowledgeBaseId = kb.id,
                                            updateKb = true,
                                        )
                                    },
                                )
                                Text(kb.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showConfigSheet = false }) { Text(stringResource(R.string.action_done)) }
            },
        )
    }

    editingMessage?.let { target ->
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text(stringResource(R.string.chat_edit_regenerate)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = editBuffer,
                        onValueChange = { editBuffer = it },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.editUserMessageAndRegenerate(target, editBuffer)
                    editingMessage = null
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun EditorialStarterView(
    onPickPrompt: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Text(
            text = stringResource(R.string.chat_ready_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.chat_ready_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 340.dp),
        )
        Spacer(Modifier.height(6.dp))
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StarterCard(
                icon = Icons.Rounded.Web,
                title = stringResource(R.string.starter_portfolio_title),
                subtitle = stringResource(R.string.starter_portfolio_subtitle),
                onClick = { onPickPrompt("Buatkan satu file web portfolio modern & responsif (HTML + CSS + JS) dengan mode gelap/terang dan animasi halus.") },
                testTag = "starter_portfolio_card",
            )
            StarterCard(
                icon = Icons.Rounded.Calculate,
                title = stringResource(R.string.starter_calc_title),
                subtitle = stringResource(R.string.starter_calc_subtitle),
                onClick = { onPickPrompt("Buatkan kalkulator bunga majemuk interaktif satu file HTML + CSS + JS lengkap dengan slider dan ringkasan visual.") },
                testTag = "starter_calc_card",
            )
            StarterCard(
                icon = Icons.Rounded.Draw,
                title = stringResource(R.string.starter_svg_title),
                subtitle = stringResource(R.string.starter_svg_subtitle),
                onClick = { onPickPrompt("Gambarkan diagram SVG arsitektur modern untuk alur RAG lokal-first (Dokumen → Chunk → Retrieval → LLM).") },
                testTag = "starter_svg_card",
            )
        }
    }
}

@Composable
private fun StarterCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ThinkingTraceCard(
    reasoningPart: MessagePartEntity?,
    message: MessageEntity,
) {
    val parsed = remember(reasoningPart?.metadataJson) {
        runCatching {
            val o = JSONObject(reasoningPart?.metadataJson.orEmpty())
            o.optLong("durationMs", 0L) to o.optBoolean("isThinking", false)
        }.getOrDefault(0L to false)
    }
    val persistedDurationMs = parsed.first
    val isActivelyThinking = message.status == "STREAMING" && (parsed.second || (reasoningPart == null && message.content.isBlank()))

    var liveElapsedMs by remember(message.id, isActivelyThinking) { mutableLongStateOf(persistedDurationMs) }
    LaunchedEffect(isActivelyThinking, message.createdAt) {
        if (isActivelyThinking) {
            while (true) {
                liveElapsedMs = (System.currentTimeMillis() - message.createdAt).coerceAtLeast(0L)
                delay(100L)
            }
        } else {
            liveElapsedMs = persistedDurationMs
        }
    }

    val autoExpandEmpty = reasoningPart != null && message.status != "STREAMING" && message.content.isBlank()
    var expanded by remember(message.id) { mutableStateOf(autoExpandEmpty) }
    LaunchedEffect(autoExpandEmpty) {
        if (autoExpandEmpty) expanded = true
    }

    val chevronAngle by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "thinking_chevron")
    val hasTraceText = !reasoningPart?.content.isNullOrBlank()
    val durationLabel = DurationFormatter.formatLatency(liveElapsedMs)

    val headerText = when {
        isActivelyThinking -> stringResource(R.string.thinking_in_progress, durationLabel)
        message.status == "TIMEOUT" -> stringResource(R.string.chat_thinking_stopped, durationLabel)
        else -> stringResource(R.string.thinking_completed, durationLabel)
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isActivelyThinking) 0.72f else 0.45f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActivelyThinking) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("thinking_trace_card_${message.id}"),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(enabled = hasTraceText) { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isActivelyThinking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Icon(
                        Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = headerText,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isActivelyThinking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (hasTraceText) {
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse thinking" else "Expand thinking",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp).rotate(chevronAngle),
                    )
                }
            }
            AnimatedVisibility(visible = expanded && hasTraceText) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    ) {
                        Text(
                            text = reasoningPart?.content.orEmpty(),
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    node: ResolvedBranchNode,
    reasoningPart: MessagePartEntity?,
    messageArtifacts: List<ArtifactItem>,
    isSpeaking: Boolean,
    onCopy: () -> Unit,
    onSpeak: () -> Unit,
    onRetry: () -> Unit,
    onRetryNoThink: () -> Unit,
    onEdit: () -> Unit,
    onSwitchBranch: (Int) -> Unit,
    onCodeCopied: (String) -> Unit,
    onRunCode: (String, String) -> Unit,
    onSaveCode: (String, String) -> Unit,
    onOpenArtifact: (ArtifactItem) -> Unit,
) {
    val message = node.message
    val isUser = message.role == "USER"
    val ext = LocalNeuronColors.current
    val bubbleStyle = LocalBubbleStyle.current

    val showThinkingCard = !isUser && (
        reasoningPart != null && reasoningPart.content.isNotBlank() ||
            (message.status == "STREAMING" && message.content.isBlank())
        )

    if (isUser) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                border = if (bubbleStyle == BubbleStyle.OUTLINED_CARD) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                } else null,
                modifier = Modifier.widthIn(max = 460.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    MarkdownMessageText(
                        content = message.content,
                        textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        onCopied = onCodeCopied,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 1.dp),
            ) {
                if (node.siblingIds.size > 1) {
                    BranchPagerBar(
                        current = node.activeSiblingIndex,
                        total = node.siblingIds.size,
                        onStep = onSwitchBranch,
                    )
                }
                IconButton(onClick = onCopy) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = "Copy",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "Edit",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (message.status == "FAILED") {
                    IconButton(onClick = onRetry) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "Retry",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    } else {
        // Editorial Modern Assistant Surface
        val containerColor = when (bubbleStyle) {
            BubbleStyle.EDITORIAL_FLAT -> MaterialTheme.colorScheme.background
            BubbleStyle.TINTED_SOFT -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
            BubbleStyle.OUTLINED_CARD -> MaterialTheme.colorScheme.surface
        }
        val border = when (bubbleStyle) {
            BubbleStyle.OUTLINED_CARD -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            else -> null
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start,
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = containerColor,
                border = border,
                modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = if (bubbleStyle == BubbleStyle.EDITORIAL_FLAT) 2.dp else 14.dp,
                        vertical = if (bubbleStyle == BubbleStyle.EDITORIAL_FLAT) 4.dp else 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Compact model header chip
                    if (!message.modelId.isNullOrBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                modifier = Modifier.size(22.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                            Text(
                                text = "${message.providerName.orEmpty()} · ${message.modelId}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (message.status == "STREAMING") {
                                CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                            }
                        }
                    }

                    // Live Thinking / Reasoning card
                    if (showThinkingCard) {
                        ThinkingTraceCard(
                            reasoningPart = reasoningPart,
                            message = message,
                        )
                    }

                    // Main reply content
                    if (message.content.isNotEmpty()) {
                        MarkdownMessageText(
                            content = message.content,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopied = onCodeCopied,
                            onRunCode = onRunCode,
                            onSaveCode = onSaveCode,
                        )
                    }

                    // Artifact quick-open cards (Claude Artifacts feel)
                    if (messageArtifacts.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            messageArtifacts.forEach { art ->
                                Surface(
                                    onClick = { onOpenArtifact(art) },
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .testTag("artifact_card_${art.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Rounded.PlayArrow,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = art.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${art.language.uppercase(Locale.US)} · v${art.version} · ${art.lineCount} lines · Tap to open Playground",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Icon(
                                            Icons.Rounded.OpenInNew,
                                            contentDescription = "Open Playground",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Error / diagnostic notice (calm surface for soft PARTIAL/TIMEOUT relay stops)
                    if (!message.errorMessage.isNullOrBlank()) {
                        val isSoftNotice = message.status == "PARTIAL" || message.status == "TIMEOUT"
                        val noticeBg = if (isSoftNotice) {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        }
                        val noticeFg = if (isSoftNotice) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        }
                        val noticeIconTint = if (isSoftNotice) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        }
                        Surface(
                            color = noticeBg,
                            shape = MaterialTheme.shapes.medium,
                            border = if (isSoftNotice) {
                                BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = if (isSoftNotice) Icons.Rounded.HourglassBottom else Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = noticeIconTint,
                                        modifier = Modifier.size(16.dp).padding(top = 2.dp),
                                    )
                                    Text(
                                        text = message.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = noticeFg,
                                    )
                                }
                                if (StreamRecoveryHelper.shouldShowRecoveryActions(message.status, message.errorMessage)) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        FilledTonalButton(
                                            onClick = onRetry,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("message_recovery_retry_${message.id}"),
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(stringResource(R.string.chat_retry), style = MaterialTheme.typography.labelMedium)
                                        }
                                        OutlinedButton(
                                            onClick = onRetryNoThink,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("message_recovery_retry_no_think_${message.id}"),
                                        ) {
                                            Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(stringResource(R.string.chat_retry_no_think), style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!message.citationsJson.isNullOrBlank()) {
                        Text(
                            text = "Sources attached (RAG)",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.success,
                        )
                    }

                    // Clean grouped action bar + subtle telemetry
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (node.siblingIds.size > 1) {
                                BranchPagerBar(
                                    current = node.activeSiblingIndex,
                                    total = node.siblingIds.size,
                                    onStep = onSwitchBranch,
                                )
                            }
                            if (message.content.isNotEmpty()) {
                                IconButton(onClick = onCopy) {
                                    Icon(
                                        Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                IconButton(onClick = onSpeak) {
                                    Icon(
                                        imageVector = if (isSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = stringResource(if (isSpeaking) R.string.chat_stop_speaking else R.string.chat_read_aloud),
                                        tint = if (isSpeaking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                            IconButton(onClick = onRetry) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = "Retry",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                        if (message.completionTokens != null || message.latencyMs != null) {
                            val estLabel = if (message.isTokensEstimated) "~" else ""
                            val latencyLabel = DurationFormatter.formatLatency(message.latencyMs)
                            Text(
                                text = "$latencyLabel · ${estLabel}${message.completionTokens ?: 0} tok · ${message.status}",
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (bubbleStyle == BubbleStyle.EDITORIAL_FLAT) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}
