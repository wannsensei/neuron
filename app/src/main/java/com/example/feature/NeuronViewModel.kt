package com.example.feature

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.background.NeuronWorkScheduler
import com.example.core.common.PricingCatalog
import com.example.core.common.TokenEstimator
import com.example.core.common.newId
import com.example.core.common.nowMillis
import com.example.core.database.*
import com.example.core.di.AppContainer
import com.example.core.domain.*
import com.example.core.security.SecretRedactor
import com.example.core.security.UrlValidator
import com.example.engine.memory.MemoryContextEngine
import com.example.engine.rag.DocumentTextExtractor
import com.example.engine.rag.RetrievedCitation
import com.example.engine.rag.buildChunkEntities
import com.example.engine.router.ModelRouter
import com.example.engine.router.RoutingDecision
import com.example.engine.tool.ToolRunResult
import com.example.engine.workflow.BackupPreview
import com.example.integrations.llama.DeviceResourceInspector
import com.example.integrations.llama.DeviceResourceSnapshot
import com.example.integrations.llama.GgufInspector
import com.example.integrations.llama.LlamaNativeBridge
import com.example.integrations.mcp.McpHttpClient
import com.example.integrations.mcp.McpResult
import com.example.integrations.providers.ProviderFactory
import com.example.integrations.providers.StreamRecoveryHelper
import com.example.integrations.sync.*
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.NeuronThemeConfig
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.UiDensity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

enum class MainTab { CHAT, KNOWLEDGE, AGENTS, WORKFLOWS, MANAGE }

enum class ManageRoute {
    DASHBOARD,
    PROVIDERS,
    MODELS,
    LOCAL_AI,
    MEMORY,
    TOOLS_MCP,
    SYNC,
    BACKUP,
    OBSERVABILITY,
    PROMPT_LIBRARY,
    MODULES,
    APPEARANCE,
    SECURITY,
    ABOUT,
    UPDATES,
    LICENSES,
    PRIVACY_POLICY,
    FAQ_HELP,
    EXTERNAL_STORAGE,
}

data class AutoUpdatePopupState(
    val versionName: String,
    val title: String,
    val highlights: List<String>,
    val releaseUrl: String? = null,
    val isRemoteUpdate: Boolean = false,
    val remoteRelease: GitHubReleaseInfo? = null,
)

data class PendingToolConfirmation(
    val tool: ToolDefinitionEntity,
    val inputJson: String,
    val actionSummary: String,
    val agentId: String? = null,
)

class NeuronViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val db = container.database
    private val providerDao = db.providerDao()
    private val chatDao = db.chatDao()
    private val knowledgeDao = db.knowledgeDao()
    private val memoryDao = db.memoryDao()
    private val agentDao = db.agentDao()
    private val toolDao = db.toolWorkflowDao()
    private val systemDao = db.systemDao()

    // Reactive DB streams
    val providers = providerDao.observeProviders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val models = providerDao.observeAllModels().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val routingPolicy = providerDao.observeRoutingPolicy().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val conversations = chatDao.observeConversations().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val knowledgeBases = knowledgeDao.observeKnowledgeBases().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allDocuments = knowledgeDao.observeAllDocuments().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val retrievalRecords = knowledgeDao.observeRetrievalRecords().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val memories = memoryDao.observeMemories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val agents = agentDao.observeAgents().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val agentKnowledgeLinks = agentDao.observeAllKnowledgeLinks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val agentToolPermissions = agentDao.observeAllToolPermissions().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tools = toolDao.observeTools().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val mcpServers = toolDao.observeMcpServers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val toolExecutions = toolDao.observeToolExecutions().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val workflows = toolDao.observeWorkflows().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val workflowRuns = toolDao.observeWorkflowRuns().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val usageRecords = systemDao.observeUsageRecords().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val requestLogs = systemDao.observeRequestLogs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val diagnostics = systemDao.observeDiagnostics().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val modules = systemDao.observeModules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val workspaces = systemDao.observeWorkspaces().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val settings = systemDao.observeSettings().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val syncProfiles = systemDao.observeSyncProfiles().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val syncConflicts = systemDao.observeSyncConflicts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val backupRecords = systemDao.observeBackupRecords().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Navigation & UI state
    private val _currentTab = MutableStateFlow(MainTab.CHAT)
    val currentTab: StateFlow<MainTab> = _currentTab.asStateFlow()

    private val _manageRoute = MutableStateFlow(ManageRoute.DASHBOARD)
    val manageRoute: StateFlow<ManageRoute> = _manageRoute.asStateFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeMessages: StateFlow<List<MessageEntity>> = _activeConversationId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chatDao.observeMessages(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeBranches: StateFlow<List<MessageBranchEntity>> = _activeConversationId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chatDao.observeMessageBranches(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeMessageParts: StateFlow<List<MessagePartEntity>> = _activeConversationId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chatDao.observeMessagePartsForConversation(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeThreadNodes: StateFlow<List<ResolvedBranchNode>> = combine(activeMessages, activeBranches) { msgs, branches ->
        ChatBranchResolver.resolveActivePath(msgs, branches)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _chatSearchQuery = MutableStateFlow("")
    val chatSearchQuery: StateFlow<String> = _chatSearchQuery.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val globalSearchResults: StateFlow<List<ConversationSearchHit>> = combine(conversations, _chatSearchQuery) { convs, q ->
        convs to q
    }.mapLatest { (convs, q) ->
        if (q.isBlank()) {
            convs.map { ConversationSearchHit(it, 0, null) }
        } else {
            withContext(Dispatchers.IO) {
                GlobalChatSearcher.search(convs, chatDao.getAllMessages(), q)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeKnowledgeBaseId = MutableStateFlow<String?>(null)
    val activeKnowledgeBaseId: StateFlow<String?> = _activeKnowledgeBaseId.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _busyOperation = MutableStateFlow<String?>(null)
    val busyOperation: StateFlow<String?> = _busyOperation.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _chatDraft = MutableStateFlow("")
    val chatDraft: StateFlow<String> = _chatDraft.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<ChatAttachmentPayload?>(null)
    val pendingAttachment: StateFlow<ChatAttachmentPayload?> = _pendingAttachment.asStateFlow()

    private val _thinkModeEnabled = MutableStateFlow(true)
    val thinkModeEnabled: StateFlow<Boolean> = _thinkModeEnabled.asStateFlow()

    private val _activeMcpServerIds = MutableStateFlow<Set<String>>(emptySet())
    val activeMcpServerIds: StateFlow<Set<String>> = _activeMcpServerIds.asStateFlow()

    fun toggleThinkMode() {
        _thinkModeEnabled.value = !_thinkModeEnabled.value
    }

    fun setThinkModeEnabled(enabled: Boolean) {
        _thinkModeEnabled.value = enabled
    }

    fun toggleMcpServerForChat(serverId: String) {
        val current = _activeMcpServerIds.value
        _activeMcpServerIds.value = if (serverId in current) current - serverId else current + serverId
    }

    fun clearActiveMcpServers() {
        _activeMcpServerIds.value = emptySet()
    }

    private val _retrievalResults = MutableStateFlow<List<RetrievedCitation>>(emptyList())
    val retrievalResults: StateFlow<List<RetrievedCitation>> = _retrievalResults.asStateFlow()

    private val _pendingToolConfirmation = MutableStateFlow<PendingToolConfirmation?>(null)
    val pendingToolConfirmation: StateFlow<PendingToolConfirmation?> = _pendingToolConfirmation.asStateFlow()

    private val _backupPreview = MutableStateFlow<Pair<BackupPreview, JSONObject>?>(null)
    val backupPreview: StateFlow<Pair<BackupPreview, JSONObject>?> = _backupPreview.asStateFlow()

    private val _deviceResources = MutableStateFlow<DeviceResourceSnapshot?>(null)
    val deviceResources: StateFlow<DeviceResourceSnapshot?> = _deviceResources.asStateFlow()

    private val _loadedLocalModelId = MutableStateFlow<String?>(null)
    val loadedLocalModelId: StateFlow<String?> = _loadedLocalModelId.asStateFlow()

    private var streamingJob: Job? = null
    @Volatile private var activeCancelAction: (() -> Unit)? = null
    @Volatile private var sendInFlight: Boolean = false

    // Derived settings
    val themeConfig: StateFlow<NeuronThemeConfig> = settings.map { list ->
        val raw = list.firstOrNull { it.key == NeuronThemeConfig.SETTINGS_KEY }?.value
        val mode = list.firstOrNull { it.key == "theme_mode" }?.value
        val accent = list.firstOrNull { it.key == "accent_preset" }?.value
        val density = list.firstOrNull { it.key == "density" }?.value
        NeuronThemeConfig.decode(raw, mode, accent, density)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NeuronThemeConfig())

    val themeMode: StateFlow<ThemeMode> = themeConfig.map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val accentPreset: StateFlow<AccentPreset> = themeConfig.map { it.accentPreset }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AccentPreset.TEAL)

    val uiDensity: StateFlow<UiDensity> = themeConfig.map { it.density }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiDensity.COMFORTABLE)

    val onboardingCompleted: StateFlow<Boolean?> = settings.map { list ->
        if (list.isEmpty()) null else (list.firstOrNull { it.key == "onboarding_completed" }?.value == "true")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val appLanguage: StateFlow<AppLanguage> = settings.map { list ->
        AppLanguage.fromCode(list.firstOrNull { it.key == AppLanguage.SETTINGS_KEY }?.value)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppLanguage.SYSTEM)

    val featureTourCompleted: StateFlow<Boolean> = settings.map { list ->
        list.firstOrNull { it.key == UpdateThrottleTracker.KEY_FEATURE_TOUR_COMPLETED }?.value == "true"
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val _showFeatureTour = MutableStateFlow(false)
    val showFeatureTour: StateFlow<Boolean> = _showFeatureTour.asStateFlow()

    private val _externalStorage = MutableStateFlow<ExternalStorageSnapshot?>(null)
    val externalStorage: StateFlow<ExternalStorageSnapshot?> = _externalStorage.asStateFlow()

    private val _autoUpdatePopup = MutableStateFlow<AutoUpdatePopupState?>(null)
    val autoUpdatePopup: StateFlow<AutoUpdatePopupState?> = _autoUpdatePopup.asStateFlow()

    private var autoCheckAttemptedThisSession = false

    val promptTemplates: StateFlow<List<PromptTemplate>> = settings.map { list ->
        val raw = list.firstOrNull { it.key == PromptLibraryCodec.SETTINGS_KEY }?.value
        PromptLibraryCodec.decode(raw)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PromptLibraryCodec.defaultTemplates)

    val agentTeams: StateFlow<List<TeamConfig>> = settings.map { list ->
        val raw = list.firstOrNull { it.key == TeamGuardrails.TEAMS_KEY }?.value
        MultiAgentCodec.decodeTeams(raw)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val teamSessions: StateFlow<List<TeamSessionRecord>> = settings.map { list ->
        val raw = list.firstOrNull { it.key == TeamGuardrails.SESSIONS_KEY }?.value
        MultiAgentCodec.decodeSessions(raw)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ttsPrefs: StateFlow<TtsPrefs> = settings.map { list ->
        val raw = list.firstOrNull { it.key == NeuronTtsCodec.SETTINGS_KEY }?.value
        NeuronTtsCodec.decode(raw)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TtsPrefs())

    internal val _agentsSection = MutableStateFlow(0)
    val agentsSection: StateFlow<Int> = _agentsSection.asStateFlow()

    internal val _activeTeamRoomId = MutableStateFlow<String?>(null)
    val activeTeamRoomId: StateFlow<String?> = _activeTeamRoomId.asStateFlow()

    internal val _activeTeamRun = MutableStateFlow(ActiveTeamRunState())
    val activeTeamRun: StateFlow<ActiveTeamRunState> = _activeTeamRun.asStateFlow()

    internal var teamRunJob: Job? = null
    internal var teamCancelCall: (() -> Unit)? = null

    private val _updateCheckState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateCheckState: StateFlow<UpdateCheckState> = _updateCheckState.asStateFlow()

    private val _apkDownloadState = MutableStateFlow<ApkDownloadState>(ApkDownloadState.Idle)
    val apkDownloadState: StateFlow<ApkDownloadState> = _apkDownloadState.asStateFlow()

    private val _needsInstallPermission = MutableStateFlow(false)
    val needsInstallPermission: StateFlow<Boolean> = _needsInstallPermission.asStateFlow()

    private var apkDownloadJob: Job? = null
    @Volatile private var activeApkCall: okhttp3.Call? = null

    val upgradeNotice: StateFlow<UpgradeNoticeState?> = settings.map { list ->
        val seenCode = list.firstOrNull { it.key == AppVersionMetadata.KEY_LAST_SEEN_VERSION_CODE }?.value?.toIntOrNull()
        val seenName = list.firstOrNull { it.key == AppVersionMetadata.KEY_LAST_SEEN_VERSION_NAME }?.value
        val seenDb = list.firstOrNull { it.key == AppVersionMetadata.KEY_LAST_SEEN_DB_VERSION }?.value?.toIntOrNull()
        val seededBefore = list.any { it.key == "workspace_seeded" }
        val effectiveSeenCode = when {
            seenCode != null -> seenCode
            seededBefore && list.any { it.key == "onboarding_completed" && it.value == "true" } -> 1
            else -> null
        }
        UpgradeNoticeEvaluator.evaluate(
            lastSeenVersionCode = effectiveSeenCode,
            lastSeenVersionName = seenName ?: if (effectiveSeenCode == 1) "1.0" else null,
            lastSeenDbVersion = seenDb ?: if (effectiveSeenCode != null) 1 else null,
            currentVersionCode = AppVersionMetadata.versionCode,
            currentVersionName = AppVersionMetadata.versionName,
            currentDbVersion = AppVersionMetadata.DB_SCHEMA_VERSION,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        refreshDeviceResources()
        refreshExternalStorage()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { NeuronDatabase.ensureDefaultsSeeded(db) }
        }
    }

    fun checkForAppUpdates() = viewModelScope.launch {
        val privacy = routingPolicy.value?.privacyMode ?: "STANDARD"
        if (privacy == "LOCAL_ONLY") {
            _updateCheckState.value = UpdateCheckState.BlockedByPrivacy
            return@launch
        }
        if (_apkDownloadState.value is ApkDownloadState.Error) {
            _apkDownloadState.value = ApkDownloadState.Idle
        }
        _updateCheckState.value = UpdateCheckState.Checking
        _updateCheckState.value = AppUpdateChecker.checkLatestRelease(AppVersionMetadata.versionName)
    }

    fun downloadAndPrepareUpdate(release: GitHubReleaseInfo) {
        val privacy = routingPolicy.value?.privacyMode ?: "STANDARD"
        val isId = appLanguage.value.isIndonesianActive()
        if (privacy == "LOCAL_ONLY") {
            val msg = if (isId) {
                "Unduhan APK diblokir karena mode Local-Only aktif."
            } else {
                "APK download blocked because Local-Only privacy mode is active."
            }
            _apkDownloadState.value = ApkDownloadState.Error(msg)
            notify(msg)
            return
        }
        activeApkCall?.cancel()
        activeApkCall = null
        apkDownloadJob?.cancel()
        _needsInstallPermission.value = false

        apkDownloadJob = viewModelScope.launch {
            AppApkUpdater.downloadAndVerifyApk(
                context = container.context,
                release = release,
                onState = { state ->
                    _apkDownloadState.value = state
                    if (state is ApkDownloadState.ReadyToInstall) {
                        refreshExternalStorage()
                        if (AppApkUpdater.canRequestPackageInstalls(container.context)) {
                            _needsInstallPermission.value = false
                            AppApkUpdater.launchApkInstaller(container.context, File(state.apkFilePath))
                        } else {
                            _needsInstallPermission.value = true
                        }
                    }
                },
                onRegisterCall = { call -> activeApkCall = call },
            )
        }
    }

    fun cancelApkDownload() {
        activeApkCall?.cancel()
        activeApkCall = null
        apkDownloadJob?.cancel()
        apkDownloadJob = null
        _needsInstallPermission.value = false
        _apkDownloadState.value = ApkDownloadState.Idle
        val isId = appLanguage.value.isIndonesianActive()
        notify(if (isId) "Unduhan APK dibatalkan." else "APK download cancelled.")
    }

    fun installDownloadedApk() {
        val ready = _apkDownloadState.value as? ApkDownloadState.ReadyToInstall ?: return
        val isId = appLanguage.value.isIndonesianActive()
        if (!AppApkUpdater.canRequestPackageInstalls(container.context)) {
            _needsInstallPermission.value = true
            notify(
                if (isId) {
                    "Aktifkan izin pasang aplikasi untuk NEURON, lalu ketuk Pasang Sekarang."
                } else {
                    "Enable 'Allow from this source' for NEURON, then tap Install Now."
                },
            )
            return
        }
        _needsInstallPermission.value = false
        val launched = AppApkUpdater.launchApkInstaller(container.context, File(ready.apkFilePath))
        if (!launched) {
            notify(if (isId) "Gagal membuka installer Android." else "Could not open the Android installer.")
        }
    }

    fun openInstallPermissionSettings() {
        _needsInstallPermission.value = false
        AppApkUpdater.openUnknownAppSourcesSettings(container.context)
    }

    fun dismissAutoUpdateError() {
        if (_apkDownloadState.value is ApkDownloadState.Error) {
            _apkDownloadState.value = ApkDownloadState.Idle
        }
    }

    fun dismissUpgradeNotice() = viewModelScope.launch {
        systemDao.upsertSetting(UserSettingEntity(AppVersionMetadata.KEY_LAST_SEEN_VERSION_CODE, AppVersionMetadata.versionCode.toString()))
        systemDao.upsertSetting(UserSettingEntity(AppVersionMetadata.KEY_LAST_SEEN_VERSION_NAME, AppVersionMetadata.versionName))
        systemDao.upsertSetting(UserSettingEntity(AppVersionMetadata.KEY_LAST_SEEN_DB_VERSION, AppVersionMetadata.DB_SCHEMA_VERSION.toString()))
    }

    fun checkAutoUpdateIfDue(forceShowPopup: Boolean = false) {
        if (!forceShowPopup && autoCheckAttemptedThisSession) return
        val currentSettings = settings.value
        if (currentSettings.isEmpty()) return
        if (onboardingCompleted.value != true) return
        autoCheckAttemptedThisSession = true

        viewModelScope.launch {
            val nowMs = System.currentTimeMillis()
            val todayDate = UpdateThrottleTracker.currentLocalDateString(nowMs)
            val suppressedDate = currentSettings.firstOrNull {
                it.key == UpdateThrottleTracker.KEY_SUPPRESSED_UPDATE_DATE
            }?.value
            val lastNotifiedTag = currentSettings.firstOrNull {
                it.key == UpdateThrottleTracker.KEY_LAST_NOTIFIED_RELEASE_TAG
            }?.value
            val isId = appLanguage.value.isIndonesianActive()

            // First check local just-upgraded changelog popup (unless muted today or explicitly forcing remote view)
            val localNotice = upgradeNotice.value
            if (!forceShowPopup &&
                localNotice != null &&
                UpdateThrottleTracker.shouldShowDailyUpdatePopup(
                    suppressedDate = suppressedDate,
                    todayDate = todayDate,
                    hasNewRemoteRelease = false,
                    justUpgradedLocally = true,
                )
            ) {
                val entry = AppChangelogRegistry.forVersion(AppVersionMetadata.versionName) ?: AppChangelogRegistry.latest
                _autoUpdatePopup.value = AutoUpdatePopupState(
                    versionName = entry.versionName,
                    title = if (isId) "NEURON diperbarui ke v${entry.versionName}" else "NEURON updated to v${entry.versionName}",
                    highlights = entry.highlights(isId),
                    releaseUrl = AppVersionMetadata.RELEASES_PAGE_URL,
                    isRemoteUpdate = false,
                )
                systemDao.upsertSetting(UserSettingEntity(UpdateThrottleTracker.KEY_LAST_POPUP_AT_MS, nowMs.toString()))
                systemDao.upsertSetting(UserSettingEntity(AppVersionMetadata.KEY_LAST_SEEN_VERSION_CODE, AppVersionMetadata.versionCode.toString()))
                systemDao.upsertSetting(UserSettingEntity(AppVersionMetadata.KEY_LAST_SEEN_VERSION_NAME, AppVersionMetadata.versionName))
                systemDao.upsertSetting(UserSettingEntity(AppVersionMetadata.KEY_LAST_SEEN_DB_VERSION, AppVersionMetadata.DB_SCHEMA_VERSION.toString()))
            }

            // Real-time GitHub Releases check on every cold start (respects LOCAL_ONLY privacy mode)
            val privacy = routingPolicy.value?.privacyMode ?: "STANDARD"
            if (!UpdateThrottleTracker.shouldRunAutoCheck(privacy)) return@launch

            systemDao.upsertSetting(UserSettingEntity(UpdateThrottleTracker.KEY_LAST_AUTO_CHECK_MS, nowMs.toString()))
            val result = AppUpdateChecker.checkLatestRelease(AppVersionMetadata.versionName)
            _updateCheckState.value = result
            if (result is UpdateCheckState.UpdateAvailable) {
                if (UpdateThrottleTracker.shouldSendUpdateNotification(lastNotifiedTag, result.release.tagName)) {
                    val posted = com.example.background.AppUpdateNotifier.notifyUpdateAvailable(
                        container.context,
                        result.release,
                        isId,
                    )
                    if (posted) {
                        systemDao.upsertSetting(
                            UserSettingEntity(
                                UpdateThrottleTracker.KEY_LAST_NOTIFIED_RELEASE_TAG,
                                result.release.tagName,
                            ),
                        )
                    }
                }
                val canShowPopup = forceShowPopup || UpdateThrottleTracker.shouldShowDailyUpdatePopup(
                    suppressedDate = suppressedDate,
                    todayDate = todayDate,
                    hasNewRemoteRelease = true,
                    justUpgradedLocally = false,
                )
                if (canShowPopup) {
                    val previewLines = result.release.notesPreview
                        .lines()
                        .map { it.trim().removePrefix("-").removePrefix("*").trim() }
                        .filter { it.isNotBlank() }
                        .take(6)
                        .ifEmpty {
                            listOf(
                                if (isId) "Rilis terbaru tersedia di GitHub Releases." else "A newer release is available on GitHub Releases.",
                            )
                        }
                    _autoUpdatePopup.value = AutoUpdatePopupState(
                        versionName = result.release.tagName.removePrefix("v"),
                        title = result.release.title,
                        highlights = previewLines,
                        releaseUrl = result.release.htmlUrl,
                        isRemoteUpdate = true,
                        remoteRelease = result.release,
                    )
                    systemDao.upsertSetting(UserSettingEntity(UpdateThrottleTracker.KEY_LAST_POPUP_AT_MS, nowMs.toString()))
                }
            }
        }
    }

    fun dismissAutoUpdatePopup() {
        _autoUpdatePopup.value = null
    }

    fun suppressAutoUpdatePopupToday() {
        _autoUpdatePopup.value = null
        viewModelScope.launch {
            val today = UpdateThrottleTracker.currentLocalDateString()
            systemDao.upsertSetting(
                UserSettingEntity(UpdateThrottleTracker.KEY_SUPPRESSED_UPDATE_DATE, today),
            )
        }
    }

    fun forceShowRemoteUpdatePopup() {
        checkAutoUpdateIfDue(forceShowPopup = true)
    }

    fun setAppLanguage(language: AppLanguage) = viewModelScope.launch {
        systemDao.upsertSetting(UserSettingEntity(AppLanguage.SETTINGS_KEY, language.code))
    }

    fun refreshExternalStorage() {
        viewModelScope.launch(Dispatchers.IO) {
            _externalStorage.value = AppExternalStorageHelper.ensureAndInspect(container.context)
        }
    }

    fun completeFeatureTour() = viewModelScope.launch {
        _showFeatureTour.value = false
        systemDao.upsertSetting(UserSettingEntity(UpdateThrottleTracker.KEY_FEATURE_TOUR_COMPLETED, "true"))
    }

    fun replayFeatureTour() {
        _showFeatureTour.value = true
    }

    fun updateTtsPrefs(transform: (TtsPrefs) -> TtsPrefs) = viewModelScope.launch {
        val next = transform(ttsPrefs.value)
        systemDao.upsertSetting(UserSettingEntity(NeuronTtsCodec.SETTINGS_KEY, NeuronTtsCodec.encode(next)))
    }

    suspend fun requestCloudTtsAudio(
        text: String,
        voice: String,
        preferredProviderId: String?,
    ): Result<File> {
        val isId = appLanguage.value.isIndonesianActive()
        val policy = providerDao.getRoutingPolicy() ?: RoutingPolicyEntity()
        if (policy.privacyMode == "LOCAL_ONLY") {
            return Result.failure(
                IllegalStateException(
                    if (isId) "Suara Cloud diblokir karena mode privasi Local-Only aktif."
                    else "Cloud TTS is blocked because Local-Only privacy mode is active.",
                ),
            )
        }
        val allProviders = providerDao.getAllProviders().filter { it.isEnabled }
        val chosen = preferredProviderId?.let { id -> allProviders.firstOrNull { it.id == id } }
            ?: allProviders.firstOrNull { it.type == ProviderType.OPENAI.name }
            ?: allProviders.firstOrNull { it.type == ProviderType.OPENAI_COMPATIBLE.name || it.type == ProviderType.CUSTOM.name }
        if (chosen == null) {
            return Result.failure(
                IllegalStateException(
                    if (isId) "Tambahkan provider OpenAI / OpenAI-compatible di Pengaturan → Provider untuk memakai Suara Cloud."
                    else "Add an OpenAI / OpenAI-compatible provider in Settings → Providers to use Cloud Voice.",
                ),
            )
        }
        val credId = chosen.credentialRefId
        val apiKey = if (credId != null) {
            runCatching { container.credentialVault.retrieve(credId)?.toString(Charsets.UTF_8) }.getOrNull()
        } else null
        if (credId != null && apiKey == null) {
            return Result.failure(
                IllegalStateException(
                    if (isId) "Kunci API untuk ${chosen.name} tidak dapat didekripsi."
                    else "Could not decrypt the stored API key for ${chosen.name}.",
                ),
            )
        }
        val startMs = System.currentTimeMillis()
        val outFile = File(container.context.cacheDir, "neuron_tts_${nowMillis()}.mp3")
        val res = CloudTtsClient.synthesizeOpenAiSpeech(
            baseUrl = chosen.baseUrl,
            apiKey = apiKey,
            allowLocalHttp = chosen.allowLocalHttp,
            voice = voice,
            input = text,
            speed = ttsPrefs.value.speechRate,
            outputFile = outFile,
        )
        val latency = System.currentTimeMillis() - startMs
        logRequest(
            category = "TTS",
            providerName = chosen.name,
            modelName = "tts-1 ($voice)",
            runtimeKind = "CLOUD_API",
            status = if (res.isSuccess) "SUCCESS" else "FAILED",
            httpCode = null,
            latencyMs = latency,
            errorCategory = if (res.isSuccess) null else "TTS_ERROR",
            message = SecretRedactor.redact(
                res.exceptionOrNull()?.message ?: "Synthesized speech (${outFile.length()} bytes)",
                listOfNotNull(apiKey),
            ),
        )
        return res
    }

    fun selectAgentsSection(index: Int) {
        _agentsSection.value = index.coerceIn(0, 1)
    }

    fun openTeamsSection() {
        _currentTab.value = MainTab.AGENTS
        _agentsSection.value = 1
    }

    fun openTeamRoom(teamId: String?) {
        _activeTeamRoomId.value = teamId
        if (teamId != null) {
            val team = agentTeams.value.firstOrNull { it.id == teamId }
            if (team != null && !_activeTeamRun.value.isRunning && _activeTeamRun.value.teamId != teamId) {
                _activeTeamRun.value = ActiveTeamRunState(
                    teamId = team.id,
                    teamName = team.name,
                    mode = team.mode,
                    maxSteps = team.maxTotalCalls,
                )
            }
        }
    }

    fun openSavedTeamSession(session: TeamSessionRecord) {
        if (_activeTeamRun.value.isRunning) {
            notify("Stop the active team run first.")
            return
        }
        _activeTeamRun.value = ActiveTeamRunState(
            sessionId = session.id,
            teamId = session.teamId,
            teamName = session.teamName,
            mode = session.mode,
            mission = session.mission,
            isRunning = false,
            currentStep = session.turns.size,
            maxSteps = session.turns.size,
            status = session.status,
            turns = session.turns,
            finalSummary = session.finalSummary,
        )
        _activeTeamRoomId.value = session.teamId.ifBlank { "session_${session.id}" }
    }

    fun isModuleEnabled(key: String): Boolean {
        return modules.value.firstOrNull { it.moduleKey == key }?.isEnabled ?: true
    }

    fun selectTab(tab: MainTab) {
        _currentTab.value = tab
    }

    fun openManageRoute(route: ManageRoute) {
        _currentTab.value = MainTab.MANAGE
        _manageRoute.value = route
        if (route == ManageRoute.LOCAL_AI) refreshDeviceResources()
        if (route == ManageRoute.EXTERNAL_STORAGE) refreshExternalStorage()
    }

    fun openConversation(id: String?) {
        _activeConversationId.value = id
    }

    fun selectKnowledgeBase(id: String?) {
        _activeKnowledgeBaseId.value = id
    }

    fun updateChatDraft(text: String) {
        _chatDraft.value = text
    }

    fun updateChatSearchQuery(query: String) {
        _chatSearchQuery.value = query
    }

    fun savePromptTemplate(template: PromptTemplate) = viewModelScope.launch {
        val cleanCmd = PromptLibraryCodec.sanitizeCommand(template.command)
        if (cleanCmd.isEmpty() || template.content.isBlank()) {
            notify("Command and prompt text cannot be empty.")
            return@launch
        }
        val current = promptTemplates.value.toMutableList()
        val normalized = template.copy(
            command = cleanCmd,
            title = template.title.trim().ifBlank { "/$cleanCmd" },
        )
        val existingIdx = current.indexOfFirst { it.id == normalized.id }
        if (existingIdx >= 0) current[existingIdx] = normalized else current.add(0, normalized)
        systemDao.upsertSetting(UserSettingEntity(PromptLibraryCodec.SETTINGS_KEY, PromptLibraryCodec.encode(current)))
        notify("Saved prompt '/$cleanCmd'.")
    }

    fun deletePromptTemplate(id: String) = viewModelScope.launch {
        val updated = promptTemplates.value.filterNot { it.id == id }
        systemDao.upsertSetting(UserSettingEntity(PromptLibraryCodec.SETTINGS_KEY, PromptLibraryCodec.encode(updated)))
        notify("Prompt template deleted.")
    }

    fun togglePinPrompt(template: PromptTemplate) = viewModelScope.launch {
        savePromptTemplate(template.copy(isPinned = !template.isPinned))
    }

    fun resetPromptLibrary() = viewModelScope.launch {
        systemDao.upsertSetting(
            UserSettingEntity(PromptLibraryCodec.SETTINGS_KEY, PromptLibraryCodec.encode(PromptLibraryCodec.defaultTemplates)),
        )
        notify("Prompt library reset to defaults.")
    }

    fun exportConversationMarkdown(conversation: ConversationEntity, modelDisplayName: String?): String {
        val activeMsgs = activeThreadNodes.value.map { it.message }
        return ChatMarkdownExporter.formatConversation(conversation, activeMsgs, modelDisplayName)
    }

    fun clearPendingAttachment() {
        _pendingAttachment.value = null
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun notify(msg: String) {
        _snackbarMessage.value = msg
    }

    fun completeOnboarding(openRoute: ManageRoute? = null, launchTour: Boolean = true) = viewModelScope.launch {
        systemDao.upsertSetting(UserSettingEntity("onboarding_completed", "true"))
        systemDao.upsertSetting(UserSettingEntity(AppVersionMetadata.KEY_LAST_SEEN_VERSION_CODE, AppVersionMetadata.versionCode.toString()))
        systemDao.upsertSetting(UserSettingEntity(AppVersionMetadata.KEY_LAST_SEEN_VERSION_NAME, AppVersionMetadata.versionName))
        systemDao.upsertSetting(UserSettingEntity(AppVersionMetadata.KEY_LAST_SEEN_DB_VERSION, AppVersionMetadata.DB_SCHEMA_VERSION.toString()))
        if (launchTour) {
            _showFeatureTour.value = true
        } else {
            systemDao.upsertSetting(UserSettingEntity(UpdateThrottleTracker.KEY_FEATURE_TOUR_COMPLETED, "true"))
        }
        if (openRoute != null) {
            _currentTab.value = MainTab.MANAGE
            _manageRoute.value = openRoute
        } else {
            _currentTab.value = MainTab.CHAT
        }
    }

    fun handleIncomingSharedText(text: String) {
        _chatDraft.value = text
        _currentTab.value = MainTab.CHAT
        notify("Shared text loaded into chat composer.")
    }

    fun refreshDeviceResources() {
        _deviceResources.value = DeviceResourceInspector.capture(container.context)
    }

    // --- Settings & Modules ---
    fun updateThemeConfig(transform: (NeuronThemeConfig) -> NeuronThemeConfig) = viewModelScope.launch {
        val next = transform(themeConfig.value)
        systemDao.upsertSetting(UserSettingEntity(NeuronThemeConfig.SETTINGS_KEY, NeuronThemeConfig.encode(next)))
        systemDao.upsertSetting(UserSettingEntity("theme_mode", next.themeMode.name))
        systemDao.upsertSetting(UserSettingEntity("accent_preset", next.accentPreset.name))
        systemDao.upsertSetting(UserSettingEntity("density", next.density.name))
    }

    fun resetThemeDefaults() = viewModelScope.launch {
        val def = NeuronThemeConfig()
        systemDao.upsertSetting(UserSettingEntity(NeuronThemeConfig.SETTINGS_KEY, NeuronThemeConfig.encode(def)))
        systemDao.upsertSetting(UserSettingEntity("theme_mode", def.themeMode.name))
        systemDao.upsertSetting(UserSettingEntity("accent_preset", def.accentPreset.name))
        systemDao.upsertSetting(UserSettingEntity("density", def.density.name))
    }

    fun setThemeMode(mode: ThemeMode) = updateThemeConfig { it.copy(themeMode = mode) }

    fun setAccentPreset(accent: AccentPreset) = updateThemeConfig { it.copy(accentPreset = accent, customAccentHex = null) }

    fun setUiDensity(density: UiDensity) = updateThemeConfig { it.copy(density = density) }

    fun setGlobalPrivacyMode(mode: PrivacyMode) = viewModelScope.launch {
        val current = providerDao.getRoutingPolicy() ?: RoutingPolicyEntity()
        providerDao.upsertRoutingPolicy(current.copy(privacyMode = mode.name, updatedAt = nowMillis()))
        systemDao.upsertSetting(UserSettingEntity("privacy_mode", mode.name))
        notify(if (mode == PrivacyMode.LOCAL_ONLY) "Local-Only mode enabled. Cloud requests are blocked." else "Standard hybrid routing enabled.")
    }

    fun toggleModule(moduleKey: String, enabled: Boolean) = viewModelScope.launch {
        val all = systemDao.getAllModules()
        val target = all.firstOrNull { it.moduleKey == moduleKey } ?: return@launch
        if (target.isCore && !enabled) {
            notify("Core module '${target.displayName}' cannot be disabled.")
            return@launch
        }
        if (enabled && target.dependsOnKey != null) {
            val dep = all.firstOrNull { it.moduleKey == target.dependsOnKey }
            if (dep != null && !dep.isEnabled) {
                notify("Enable '${dep.displayName}' first (required dependency).")
                return@launch
            }
        }
        if (!enabled) {
            val dependents = all.filter { it.dependsOnKey == moduleKey && it.isEnabled }
            if (dependents.isNotEmpty()) {
                notify("Disable ${dependents.joinToString { it.displayName }} first.")
                return@launch
            }
        }
        systemDao.upsertModule(target.copy(isEnabled = enabled, updatedAt = nowMillis()))
        notify("${target.displayName} ${if (enabled) "enabled" else "disabled"}. Existing data is preserved.")
    }

    fun resetWorkspaceDefaults() = viewModelScope.launch {
        systemDao.getAllModules().forEach {
            systemDao.upsertModule(it.copy(isEnabled = true, updatedAt = nowMillis()))
        }
        setThemeMode(ThemeMode.SYSTEM)
        setAccentPreset(AccentPreset.TEAL)
        setUiDensity(UiDensity.COMFORTABLE)
        notify("Workspace layout & modules reset to defaults.")
    }

    // --- Conversations & Streaming Chat ---
    fun createConversation(
        title: String = "New conversation",
        agentId: String? = null,
        privacyMode: PrivacyMode = PrivacyMode.STANDARD,
    ) = viewModelScope.launch {
        val agent = agentId?.let { agentDao.getAgentById(it) }
        val policy = providerDao.getRoutingPolicy() ?: RoutingPolicyEntity()
        val defaultModelId = agent?.modelId ?: policy.defaultChatModelId
        val linkedKb = agentId?.let { agentDao.getKnowledgeIdsForAgent(it).firstOrNull() }
        val conv = ConversationEntity(
            id = newId(),
            title = if (agent != null) agent.name else title,
            modelId = defaultModelId,
            agentId = agentId,
            knowledgeBaseId = linkedKb,
            useRag = linkedKb != null,
            useMemory = agent?.useMemory ?: true,
            privacyMode = if (policy.privacyMode == "LOCAL_ONLY") "LOCAL_ONLY" else privacyMode.name,
        )
        chatDao.upsertConversation(conv)
        _activeConversationId.value = conv.id
        _currentTab.value = MainTab.CHAT
    }

    fun deleteConversation(id: String) = viewModelScope.launch {
        chatDao.deleteConversation(id)
        if (_activeConversationId.value == id) _activeConversationId.value = null
        notify("Conversation deleted.")
    }

    fun updateConversationConfig(
        convId: String,
        modelId: String? = null,
        updateModel: Boolean = false,
        privacyMode: PrivacyMode? = null,
        useRag: Boolean? = null,
        knowledgeBaseId: String? = null,
        updateKb: Boolean = false,
        useMemory: Boolean? = null,
        title: String? = null,
    ) = viewModelScope.launch {
        val existing = chatDao.getConversationById(convId) ?: return@launch
        chatDao.upsertConversation(
            existing.copy(
                modelId = if (updateModel) modelId else existing.modelId,
                privacyMode = privacyMode?.name ?: existing.privacyMode,
                useRag = useRag ?: existing.useRag,
                knowledgeBaseId = if (updateKb) knowledgeBaseId else existing.knowledgeBaseId,
                useMemory = useMemory ?: existing.useMemory,
                title = title ?: existing.title,
                updatedAt = nowMillis(),
                version = existing.version + 1,
            ),
        )
    }

    fun cancelGeneration() {
        activeCancelAction?.invoke()
        activeCancelAction = null
        streamingJob?.cancel()
        streamingJob = null
        _isGenerating.value = false
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _isGenerating.value || sendInFlight) return
        sendInFlight = true
        viewModelScope.launch {
            try {
                var convId = _activeConversationId.value
                if (convId == null) {
                    val policy = providerDao.getRoutingPolicy() ?: RoutingPolicyEntity()
                    val conv = ConversationEntity(
                        id = newId(),
                        title = text.take(42),
                        modelId = policy.defaultChatModelId,
                        privacyMode = policy.privacyMode,
                    )
                    chatDao.upsertConversation(conv)
                    convId = conv.id
                    _activeConversationId.value = convId
                }
                var conv = chatDao.getConversationById(convId) ?: return@launch
                val existingMsgs = chatDao.getMessages(convId)
                if (existingMsgs.isEmpty() && conv.title == "New conversation") {
                    conv = conv.copy(title = text.take(42), updatedAt = nowMillis())
                    chatDao.upsertConversation(conv)
                }
                val linkedMsgs = ensureLegacyLinearChainLinked(convId, existingMsgs)
                val branches = chatDao.getMessageBranches(convId)
                val lastVisibleId = ChatBranchResolver.resolveActivePath(linkedMsgs, branches).lastOrNull()?.message?.id

                val attachment = _pendingAttachment.value
                _pendingAttachment.value = null
                _chatDraft.value = ""

                val userMsg = MessageEntity(
                    id = newId(),
                    conversationId = convId,
                    parentMessageId = lastVisibleId,
                    branchIndex = 0,
                    role = "USER",
                    content = text,
                    status = "COMPLETED",
                )
                chatDao.upsertMessage(userMsg)
                chatDao.upsertMessageBranch(
                    MessageBranchEntity(
                        id = "${convId}_${lastVisibleId ?: ChatBranchResolver.ROOT_KEY}",
                        conversationId = convId,
                        parentMessageId = lastVisibleId ?: ChatBranchResolver.ROOT_KEY,
                        activeChildMessageId = userMsg.id,
                    ),
                )
                chatDao.upsertConversation(conv.copy(updatedAt = nowMillis()))

                runAssistantGeneration(convId, parentMessageId = userMsg.id, attachment = attachment)
            } finally {
                sendInFlight = false
            }
        }
    }

    fun retryMessage(message: MessageEntity) = retryMessageInternal(message, thinkEnabledOverride = null)

    fun retryWithoutThinking(message: MessageEntity) = retryMessageInternal(message, thinkEnabledOverride = false)

    private fun retryMessageInternal(message: MessageEntity, thinkEnabledOverride: Boolean?) {
        if (_isGenerating.value || sendInFlight) return
        sendInFlight = true
        viewModelScope.launch {
            try {
                val convId = message.conversationId
                val linkedMsgs = ensureLegacyLinearChainLinked(convId, chatDao.getMessages(convId))
                val currentMsg = linkedMsgs.firstOrNull { it.id == message.id } ?: message
                if (currentMsg.role == "USER") {
                    val nextIdx = linkedMsgs.count { it.parentMessageId == currentMsg.id }
                    runAssistantGeneration(
                        convId,
                        parentMessageId = currentMsg.id,
                        branchIndex = nextIdx,
                        attachment = null,
                        thinkEnabledOverride = thinkEnabledOverride,
                    )
                } else {
                    // Non-destructive regenerate: create a new sibling assistant reply branch
                    val pId = currentMsg.parentMessageId
                    val pKey = pId ?: ChatBranchResolver.ROOT_KEY
                    val nextIdx = linkedMsgs.count { (it.parentMessageId ?: ChatBranchResolver.ROOT_KEY) == pKey }
                    runAssistantGeneration(
                        convId,
                        parentMessageId = pId,
                        branchIndex = nextIdx,
                        attachment = null,
                        thinkEnabledOverride = thinkEnabledOverride,
                    )
                }
            } finally {
                sendInFlight = false
            }
        }
    }

    fun editUserMessageAndRegenerate(message: MessageEntity, newContent: String) {
        val clean = newContent.trim()
        if (clean.isEmpty() || _isGenerating.value || sendInFlight) return
        sendInFlight = true
        viewModelScope.launch {
            try {
                val convId = message.conversationId
                val linkedMsgs = ensureLegacyLinearChainLinked(convId, chatDao.getMessages(convId))
                val currentMsg = linkedMsgs.firstOrNull { it.id == message.id } ?: message
                val parentId = currentMsg.parentMessageId
                val parentKey = parentId ?: ChatBranchResolver.ROOT_KEY
                val nextIdx = linkedMsgs.count { (it.parentMessageId ?: ChatBranchResolver.ROOT_KEY) == parentKey }

                val newUserMsg = MessageEntity(
                    id = newId(),
                    conversationId = convId,
                    parentMessageId = parentId,
                    branchIndex = nextIdx,
                    role = "USER",
                    content = clean,
                    status = "COMPLETED",
                )
                chatDao.upsertMessage(newUserMsg)
                chatDao.upsertMessageBranch(
                    MessageBranchEntity(
                        id = "${convId}_$parentKey",
                        conversationId = convId,
                        parentMessageId = parentKey,
                        activeChildMessageId = newUserMsg.id,
                    ),
                )
                runAssistantGeneration(convId, parentMessageId = newUserMsg.id, branchIndex = 0, attachment = null)
            } finally {
                sendInFlight = false
            }
        }
    }

    fun switchBranch(node: ResolvedBranchNode, delta: Int) = viewModelScope.launch {
        if (node.siblingIds.size <= 1) return@launch
        val nextIdx = (node.activeSiblingIndex + delta).coerceIn(0, node.siblingIds.lastIndex)
        if (nextIdx == node.activeSiblingIndex) return@launch
        val convId = node.message.conversationId
        chatDao.upsertMessageBranch(
            MessageBranchEntity(
                id = "${convId}_${node.parentKey}",
                conversationId = convId,
                parentMessageId = node.parentKey,
                activeChildMessageId = node.siblingIds[nextIdx],
            ),
        )
    }

    private suspend fun ensureLegacyLinearChainLinked(
        convId: String,
        messages: List<MessageEntity>,
    ): List<MessageEntity> {
        if (messages.size <= 1) return messages
        val byId = messages.associateBy { it.id }
        val hasAnyParentLink = messages.any { it.parentMessageId != null && byId.containsKey(it.parentMessageId) }
        if (hasAnyParentLink) return messages
        val sorted = messages.sortedBy { it.createdAt }
        val updated = mutableListOf<MessageEntity>()
        for (i in sorted.indices) {
            val m = sorted[i]
            val fixed = if (i == 0) m else m.copy(parentMessageId = sorted[i - 1].id, branchIndex = 0)
            if (fixed != m) chatDao.upsertMessage(fixed)
            updated.add(fixed)
        }
        return updated
    }

    private fun runAssistantGeneration(
        convId: String,
        parentMessageId: String?,
        existingAssistantId: String? = null,
        branchIndex: Int = 0,
        attachment: ChatAttachmentPayload?,
        thinkEnabledOverride: Boolean? = null,
    ) {
        streamingJob?.cancel()
        streamingJob = viewModelScope.launch {
            _isGenerating.value = true
            val effectiveThinkEnabled = thinkEnabledOverride ?: _thinkModeEnabled.value
            val selectedMcpIds = _activeMcpServerIds.value
            val startMs = System.currentTimeMillis()
            val conv = chatDao.getConversationById(convId) ?: run {
                _isGenerating.value = false
                return@launch
            }
            val policy = providerDao.getRoutingPolicy() ?: RoutingPolicyEntity()
            val allModels = providerDao.getAllModels()
            val allProviders = providerDao.getAllProviders()

            val assistantMsgId = existingAssistantId ?: newId()
            var assistantMsg = MessageEntity(
                id = assistantMsgId,
                conversationId = convId,
                parentMessageId = parentMessageId,
                branchIndex = branchIndex,
                role = "ASSISTANT",
                content = "",
                status = "STREAMING",
            )
            val contentBuilder = StringBuilder()
            var resolvedApiKey: String? = null
            try {
                chatDao.upsertMessage(assistantMsg)
                val parentKey = parentMessageId ?: ChatBranchResolver.ROOT_KEY
                chatDao.upsertMessageBranch(
                    MessageBranchEntity(
                        id = "${convId}_$parentKey",
                        conversationId = convId,
                        parentMessageId = parentKey,
                        activeChildMessageId = assistantMsgId,
                    ),
                )

                val decision = ModelRouter.resolve(
                requestedModelId = conv.modelId,
                conversationPrivacy = runCatching { PrivacyMode.valueOf(conv.privacyMode) }.getOrDefault(PrivacyMode.STANDARD),
                policy = policy,
                models = allModels,
                providers = allProviders,
                hasImageAttachment = attachment?.mimeType?.startsWith("image/") == true,
                hasAudioAttachment = attachment?.mimeType?.startsWith("audio/") == true,
            )

                if (decision is RoutingDecision.Blocked) {
                    chatDao.upsertMessage(
                        assistantMsg.copy(
                            status = "FAILED",
                            errorMessage = decision.reason,
                            latencyMs = System.currentTimeMillis() - startMs,
                        ),
                    )
                    logRequest("CHAT", "Router", null, "CLOUD_API", "FAILED", null, 0L, decision.category, decision.reason)
                    return@launch
                }

                decision as RoutingDecision.Selected
                assistantMsg = assistantMsg.copy(
                    modelId = decision.model.externalId,
                    providerName = decision.provider.name,
                    runtimeKind = decision.runtimeKind.name,
                )
                chatDao.upsertMessage(assistantMsg)

                // Assemble optional RAG context using ONLY the active branch path
                val allConvMsgs = chatDao.getMessages(convId)
                val activeBranchesNow = chatDao.getMessageBranches(convId)
                val history = ChatBranchResolver.resolveActivePath(allConvMsgs, activeBranchesNow)
                    .map { it.message }
                    .filter { it.id != assistantMsgId }
                val latestQuery = history.lastOrNull { it.role == "USER" }?.content.orEmpty()
                var ragBlock: String? = null
                var citationsJson: String? = null
                if (conv.useRag && conv.knowledgeBaseId != null && isModuleEnabled("knowledge")) {
                    val hits = container.ragRetriever.retrieve(conv.knowledgeBaseId, latestQuery, convId, topK = 4)
                    if (hits.isNotEmpty()) {
                        ragBlock = container.ragRetriever.formatContextBlock(hits)
                        citationsJson = org.json.JSONArray(
                            hits.map { h ->
                                JSONObject()
                                    .put("doc", h.documentTitle)
                                    .put("page", h.pageNumber ?: 1)
                                    .put("chunk", h.chunkIndex + 1)
                                    .put("score", h.score)
                                    .put("mode", h.mode)
                            },
                        ).toString()
                    }
                }

                val agent = conv.agentId?.let { agentDao.getAgentById(it) }
                val allMemories = if (conv.useMemory && isModuleEnabled("memory")) memoryDao.getEnabledMemories() else emptyList()
                val assembled = MemoryContextEngine.assemble(
                    baseSystemInstruction = agent?.systemInstructions,
                    memories = allMemories,
                    ragContextBlock = ragBlock,
                    history = history,
                    workspaceId = conv.workspaceId,
                    agentId = conv.agentId,
                    conversationId = convId,
                    includeMemory = conv.useMemory && isModuleEnabled("memory"),
                    contextBudgetTokens = (decision.model.contextWindowTokens ?: 8000).coerceAtMost(12000),
                )

                val turnsWithAttachment = if (attachment != null && assembled.turns.isNotEmpty()) {
                    val last = assembled.turns.last()
                    assembled.turns.dropLast(1) + last.copy(attachments = listOf(attachment))
                } else {
                    assembled.turns
                }

                var usageMeta: UsageMetadata? = null

                if (decision.runtimeKind == RuntimeKind.LOCAL_GGUF) {
                    val promptStr = turnsWithAttachment.joinToString("\n\n") { "${it.role.name}: ${it.content}" }
                    activeCancelAction = {
                        viewModelScope.launch { container.localLlamaRuntime.cancel(assistantMsgId) }
                    }
                    var lastLocalFlushMs = 0L
                    container.localLlamaRuntime.generate(
                        InferenceRequest(
                            requestId = assistantMsgId,
                            modelPathOrId = decision.model.localFilePath.orEmpty(),
                            prompt = promptStr,
                            systemPrompt = assembled.systemInstruction,
                            contextLength = decision.model.contextWindowTokens ?: 2048,
                            maxTokens = decision.model.defaultMaxTokens,
                            temperature = decision.model.defaultTemperature.toFloat(),
                        ),
                    ).collect { ev ->
                        when (ev) {
                            is InferenceEvent.TokenDelta -> {
                                contentBuilder.append(ev.text)
                                val now = System.currentTimeMillis()
                                if (now - lastLocalFlushMs >= 65L) {
                                    lastLocalFlushMs = now
                                    chatDao.upsertMessage(assistantMsg.copy(content = contentBuilder.toString(), status = "STREAMING"))
                                }
                            }
                            is InferenceEvent.Completed -> {
                                val latency = System.currentTimeMillis() - startMs
                                chatDao.upsertMessage(
                                    assistantMsg.copy(
                                        content = contentBuilder.toString(),
                                        status = "COMPLETED",
                                        completionTokens = ev.generatedTokens,
                                        isTokensEstimated = false,
                                        latencyMs = latency,
                                        citationsJson = citationsJson,
                                        usedMemoryIdsJson = org.json.JSONArray(assembled.includedMemoryIds).toString(),
                                    ),
                                )
                            }
                            is InferenceEvent.Cancelled -> {
                                chatDao.upsertMessage(assistantMsg.copy(content = contentBuilder.toString(), status = "CANCELLED"))
                            }
                            is InferenceEvent.Failure -> {
                                val latency = System.currentTimeMillis() - startMs
                                chatDao.upsertMessage(
                                    assistantMsg.copy(
                                        content = contentBuilder.toString(),
                                        status = if (contentBuilder.isEmpty()) "FAILED" else "PARTIAL",
                                        errorMessage = ev.message,
                                        latencyMs = latency,
                                    ),
                                )
                                logRequest("LOCAL_AI", "llama.cpp", decision.model.displayName, "LOCAL_GGUF", "FAILED", null, latency, ev.category, ev.message)
                            }
                        }
                    }
                    return@launch
                }

                // Cloud API adapter
                val type = runCatching { ProviderType.valueOf(decision.provider.type) }.getOrNull()
                if (type == null) {
                    chatDao.upsertMessage(assistantMsg.copy(status = "FAILED", errorMessage = "Unknown provider type"))
                    return@launch
                }
                val credId = decision.provider.credentialRefId
                val apiKey = if (credId != null) {
                    val retrieved = runCatching { container.credentialVault.retrieve(credId)?.toString(Charsets.UTF_8) }
                    if (retrieved.isFailure || retrieved.getOrNull() == null) {
                        val msg = "Unable to decrypt stored API key for '${decision.provider.name}'. Re-enter the key in Manage → Providers."
                        chatDao.upsertMessage(assistantMsg.copy(status = "FAILED", errorMessage = msg))
                        logRequest("CHAT", decision.provider.name, decision.model.displayName, "CLOUD_API", "FAILED", null, 0L, "CREDENTIAL_ERROR", msg)
                        return@launch
                    }
                    retrieved.getOrNull()
                } else null
                resolvedApiKey = apiKey

                val adapter = ProviderFactory.create(type, decision.provider.baseUrl, apiKey)
                activeCancelAction = {
                    adapter.cancel(assistantMsgId)
                }
                var finalStatus = "COMPLETED"
                var finalFinishReason = "stop"
                var finalError: String? = null
                var httpCode: Int? = null
                var errorCat: String? = null
                val reasoningBuilder = StringBuilder()
                var thinkingStartedAtMs: Long? = null
                var thinkingEndedAtMs: Long? = null
                var lastReasoningFlushMs = 0L
                var lastContentFlushMs = 0L
                val reasoningPartId = "${assistantMsgId}_reasoning"

                suspend fun flushReasoning(isDone: Boolean) {
                    if (reasoningBuilder.isEmpty()) return
                    val started = thinkingStartedAtMs ?: startMs
                    val elapsed = ((if (isDone) (thinkingEndedAtMs ?: System.currentTimeMillis()) else System.currentTimeMillis()) - started).coerceAtLeast(0L)
                    val meta = JSONObject()
                        .put("durationMs", elapsed)
                        .put("isThinking", !isDone)
                        .toString()
                    chatDao.upsertMessagePart(
                        MessagePartEntity(
                            id = reasoningPartId,
                            messageId = assistantMsgId,
                            partType = "REASONING",
                            content = reasoningBuilder.toString(),
                            metadataJson = meta,
                            orderIndex = 0,
                        ),
                    )
                }

                val activeMcpToolSpecs = if (selectedMcpIds.isNotEmpty()) {
                    toolDao.getAllTools()
                        .filter { it.isEnabled && it.mcpServerId != null && it.mcpServerId in selectedMcpIds }
                        .map { t ->
                            ToolSpec(
                                name = t.name,
                                description = t.description,
                                inputSchemaJson = t.inputSchemaJson.ifBlank { "{\"type\":\"object\",\"properties\":{}}" },
                            )
                        }
                } else {
                    emptyList()
                }
                val directModeHint = if (!effectiveThinkEnabled) {
                    "Respond directly and concisely with the final answer only. Do not spend output tokens on extended internal reasoning."
                } else {
                    null
                }
                val effectiveSystemInstruction = listOfNotNull(
                    directModeHint,
                    assembled.systemInstruction?.takeIf { it.isNotBlank() },
                ).joinToString("\n\n").ifBlank { null }

                var capturedToolName: String? = null
                val timedOutByWatchdog = AtomicBoolean(false)
                val lastEventAtMs = AtomicLong(System.currentTimeMillis())
                val streamJob = coroutineContext[Job]
                val watchdogJob = viewModelScope.launch(Dispatchers.Default) {
                    while (!timedOutByWatchdog.get()) {
                        delay(1_000L)
                        val idleMs = System.currentTimeMillis() - lastEventAtMs.get()
                        if (idleMs >= StreamRecoveryHelper.STREAM_IDLE_TIMEOUT_MS) {
                            timedOutByWatchdog.set(true)
                            adapter.cancel(assistantMsgId)
                            streamJob?.cancel()
                            break
                        }
                    }
                }

                try {
                    adapter.streamChat(
                        ChatRequest(
                            requestId = assistantMsgId,
                            modelId = decision.model.externalId,
                            systemInstruction = effectiveSystemInstruction,
                            messages = turnsWithAttachment,
                            temperature = agent?.temperature ?: decision.model.defaultTemperature,
                            maxTokens = agent?.maxTokens ?: decision.model.defaultMaxTokens,
                            stream = decision.model.supportsStreaming != "UNSUPPORTED",
                            tools = activeMcpToolSpecs,
                            thinkEnabled = effectiveThinkEnabled,
                        ),
                    ).collect { ev ->
                        when (ev) {
                            is ChatStreamEvent.ReasoningDelta -> {
                                lastEventAtMs.set(System.currentTimeMillis())
                                if (thinkingStartedAtMs == null) thinkingStartedAtMs = System.currentTimeMillis()
                                reasoningBuilder.append(ev.delta)
                                val now = System.currentTimeMillis()
                                if (now - lastReasoningFlushMs >= 65L) {
                                    lastReasoningFlushMs = now
                                    flushReasoning(isDone = false)
                                }
                            }
                            is ChatStreamEvent.TextDelta -> {
                                lastEventAtMs.set(System.currentTimeMillis())
                                if (thinkingStartedAtMs != null && thinkingEndedAtMs == null) {
                                    thinkingEndedAtMs = System.currentTimeMillis()
                                    flushReasoning(isDone = true)
                                }
                                contentBuilder.append(ev.delta)
                                val now = System.currentTimeMillis()
                                if (now - lastContentFlushMs >= 65L) {
                                    lastContentFlushMs = now
                                    chatDao.upsertMessage(assistantMsg.copy(content = contentBuilder.toString(), status = "STREAMING"))
                                }
                            }
                            is ChatStreamEvent.ToolCallRequest -> {
                                lastEventAtMs.set(System.currentTimeMillis())
                                if (capturedToolName == null && ev.toolName.isNotBlank()) {
                                    capturedToolName = ev.toolName
                                }
                            }
                            is ChatStreamEvent.Usage -> {
                                lastEventAtMs.set(System.currentTimeMillis())
                                usageMeta = ev.metadata
                            }
                            is ChatStreamEvent.Completed -> finalFinishReason = ev.finishReason
                            is ChatStreamEvent.Cancelled -> finalStatus = if (timedOutByWatchdog.get()) "TIMEOUT" else "CANCELLED"
                            is ChatStreamEvent.Failure -> {
                                finalStatus = if (contentBuilder.isEmpty()) "FAILED" else "PARTIAL"
                                finalError = ev.message
                                httpCode = ev.httpCode
                                errorCat = ev.category
                            }
                            else -> Unit
                        }
                    }
                } catch (e: CancellationException) {
                    if (!timedOutByWatchdog.get()) throw e
                    finalStatus = if (contentBuilder.isEmpty()) "TIMEOUT" else "PARTIAL"
                } finally {
                    watchdogJob.cancel()
                }

                if (reasoningBuilder.isNotEmpty()) {
                    if (thinkingEndedAtMs == null) thinkingEndedAtMs = System.currentTimeMillis()
                    flushReasoning(isDone = true)
                }

                val latency = System.currentTimeMillis() - startMs
                val usageSnapshot = usageMeta
                val inTokens = usageSnapshot?.promptTokens ?: assembled.estimatedInputTokens
                val outTokens = usageSnapshot?.completionTokens ?: TokenEstimator.estimateTokens(contentBuilder.toString() + reasoningBuilder.toString())
                val isEst = usageSnapshot == null || usageSnapshot.isEstimated
                val costPair = PricingCatalog.estimateCostUsd(decision.model.externalId, inTokens, outTokens)

                val isId = appLanguage.value.isIndonesianActive()
                if (timedOutByWatchdog.get()) {
                    finalStatus = if (contentBuilder.isEmpty()) "TIMEOUT" else "PARTIAL"
                    errorCat = "IDLE_TIMEOUT"
                    finalError = StreamRecoveryHelper.formatIdleTimeoutMessage(
                        isIndonesian = isId,
                        hasPartialContent = contentBuilder.isNotEmpty(),
                    )
                } else if (finalStatus == "COMPLETED" && contentBuilder.isBlank()) {
                    val outcome = StreamRecoveryHelper.resolveEmptyContentOutcome(
                        finishReason = finalFinishReason,
                        outTokens = outTokens,
                        hasReasoning = reasoningBuilder.isNotEmpty(),
                        capturedToolName = capturedToolName,
                        isIndonesian = isId,
                    )
                    finalStatus = outcome.status
                    finalError = outcome.message
                    if (StreamRecoveryHelper.isToolCallFinish(finalFinishReason)) {
                        errorCat = "RELAY_TOOL_CALLS"
                    }
                }

                chatDao.upsertMessage(
                    assistantMsg.copy(
                        content = contentBuilder.toString(),
                        status = finalStatus,
                        promptTokens = inTokens,
                        completionTokens = outTokens,
                        isTokensEstimated = isEst,
                        latencyMs = latency,
                        errorMessage = finalError,
                        citationsJson = citationsJson,
                        usedMemoryIdsJson = if (assembled.includedMemoryIds.isNotEmpty()) org.json.JSONArray(assembled.includedMemoryIds).toString() else null,
                        updatedAt = nowMillis(),
                    ),
                )
                systemDao.insertUsageRecord(
                    UsageRecordEntity(
                        providerId = decision.provider.id,
                        providerName = decision.provider.name,
                        modelId = decision.model.id,
                        modelName = decision.model.displayName,
                        runtimeKind = "CLOUD_API",
                        inputTokens = inTokens,
                        outputTokens = outTokens,
                        isEstimatedTokens = isEst,
                        estimatedCostUsd = costPair?.first,
                        pricingAsOf = costPair?.second,
                        latencyMs = latency,
                    ),
                )
                logRequest(
                    category = "CHAT",
                    providerName = decision.provider.name,
                    modelName = decision.model.displayName,
                    runtimeKind = "CLOUD_API",
                    status = if (finalStatus == "COMPLETED") "SUCCESS" else finalStatus,
                    httpCode = httpCode,
                    latencyMs = latency,
                    errorCategory = errorCat,
                    message = SecretRedactor.redact(
                        finalError ?: "Completed ($outTokens ${if (isEst) "est." else "actual"} output tokens)",
                        listOfNotNull(apiKey),
                    ),
                )
            } catch (e: CancellationException) {
                chatDao.upsertMessage(assistantMsg.copy(content = contentBuilder.toString(), status = "CANCELLED", updatedAt = nowMillis()))
                throw e
            } catch (e: Exception) {
                val msg = SecretRedactor.redact(e.message ?: "Unexpected generation error", listOfNotNull(resolvedApiKey))
                chatDao.upsertMessage(
                    assistantMsg.copy(
                        content = contentBuilder.toString(),
                        status = if (contentBuilder.isEmpty()) "FAILED" else "PARTIAL",
                        errorMessage = msg,
                        latencyMs = System.currentTimeMillis() - startMs,
                        updatedAt = nowMillis(),
                    ),
                )
                logRequest("CHAT", "Workspace", null, "CLOUD_API", "FAILED", null, System.currentTimeMillis() - startMs, "INTERNAL_ERROR", msg)
            } finally {
                activeCancelAction = null
                _isGenerating.value = false
            }
        }
    }

    fun attachFileFromUri(context: Context, uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        runCatching {
            val name = queryFileName(context, uri) ?: "attachment"
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val bytes = readUriBytesBounded(context, uri, maxBytes = 8L * 1024L * 1024L)
                ?: error("Could not read attachment")
            if (mime.startsWith("image/")) {
                val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                _pendingAttachment.value = ChatAttachmentPayload(name, mime, base64Data = b64)
            } else {
                val extracted = DocumentTextExtractor.extract(name, mime, bytes)
                _pendingAttachment.value = ChatAttachmentPayload(name, mime, textContent = extracted.text.take(24_000))
                if (extracted.warning != null) notify(extracted.warning)
            }
            notify("Attached '$name'")
        }.onFailure { notify("Attachment failed: ${SecretRedactor.redact(it.message ?: "Unexpected error")}") }
    }

    // --- Helper delegated to NeuronActions.kt for clean file modularity ---
    internal fun getDeps() = NeuronDeps(
        container, providerDao, knowledgeDao, memoryDao, agentDao, toolDao, systemDao,
        viewModelScope, _busyOperation, _retrievalResults, _pendingToolConfirmation,
        _backupPreview, _loadedLocalModelId, ::notify, ::logRequest, ::refreshDeviceResources,
    )

    internal suspend fun logRequest(
        category: String,
        providerName: String,
        modelName: String?,
        runtimeKind: String,
        status: String,
        httpCode: Int?,
        latencyMs: Long,
        errorCategory: String?,
        message: String,
    ) {
        systemDao.insertRequestLog(
            RequestLogEntity(
                category = category,
                providerName = providerName,
                modelName = modelName,
                runtimeKind = runtimeKind,
                status = status,
                httpCode = httpCode,
                latencyMs = latencyMs,
                errorCategory = errorCategory,
                redactedMessage = SecretRedactor.redact(message),
            ),
        )
    }

    companion object {
        fun queryFileName(context: Context, uri: Uri): String? {
            return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && idx >= 0) cursor.getString(idx) else null
            }
        }

        fun queryFileSize(context: Context, uri: Uri): Long? {
            return runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst() && idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
                }
            }.getOrNull()
        }

        fun readUriBytesBounded(context: Context, uri: Uri, maxBytes: Long): ByteArray? {
            val declaredSize = queryFileSize(context, uri)
            if (declaredSize != null && declaredSize > maxBytes) {
                error("File exceeds ${maxBytes / (1024 * 1024)} MB safety limit.")
            }
            return context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        error("File exceeds ${maxBytes / (1024 * 1024)} MB safety limit.")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        }

        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return NeuronViewModel(container) as T
            }
        }
    }
}

internal data class NeuronDeps(
    val container: AppContainer,
    val providerDao: ProviderDao,
    val knowledgeDao: KnowledgeDao,
    val memoryDao: MemoryDao,
    val agentDao: AgentDao,
    val toolDao: ToolWorkflowDao,
    val systemDao: SystemDao,
    val scope: kotlinx.coroutines.CoroutineScope,
    val busyOperation: MutableStateFlow<String?>,
    val retrievalResults: MutableStateFlow<List<RetrievedCitation>>,
    val pendingToolConfirmation: MutableStateFlow<PendingToolConfirmation?>,
    val backupPreview: MutableStateFlow<Pair<BackupPreview, JSONObject>?>,
    val loadedLocalModelId: MutableStateFlow<String?>,
    val notify: (String) -> Unit,
    val logRequest: suspend (String, String, String?, String, String, Int?, Long, String?, String) -> Unit,
    val refreshResources: () -> Unit,
)
