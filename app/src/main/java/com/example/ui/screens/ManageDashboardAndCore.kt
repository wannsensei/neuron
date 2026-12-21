package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.database.ProviderEntity
import com.example.core.domain.ProviderType
import com.example.feature.*
import com.example.integrations.providers.ProviderPreset
import com.example.integrations.providers.ProviderPresetCatalog
import com.example.ui.components.*
import com.example.ui.theme.LocalNeuronColors
import com.example.ui.theme.MonoCodeStyle

@Composable
fun ManageScreen(viewModel: NeuronViewModel) {
    val route by viewModel.manageRoute.collectAsStateWithLifecycle()
    if (route != ManageRoute.DASHBOARD) {
        BackHandler { viewModel.openManageRoute(ManageRoute.DASHBOARD) }
    }
    when (route) {
        ManageRoute.DASHBOARD -> ManageDashboard(viewModel)
        ManageRoute.PROVIDERS -> ProvidersScreen(viewModel)
        ManageRoute.MODELS -> ModelsScreen(viewModel)
        ManageRoute.LOCAL_AI -> LocalAiScreen(viewModel)
        ManageRoute.MEMORY -> MemoryScreen(viewModel)
        ManageRoute.TOOLS_MCP -> ToolsMcpScreen(viewModel)
        ManageRoute.SYNC -> SyncScreen(viewModel)
        ManageRoute.BACKUP -> BackupScreen(viewModel)
        ManageRoute.OBSERVABILITY -> ObservabilityScreen(viewModel)
        ManageRoute.PROMPT_LIBRARY -> PromptLibraryScreen(viewModel)
        ManageRoute.MODULES -> ModulesScreen(viewModel)
        ManageRoute.APPEARANCE -> AppearanceScreen(viewModel)
        ManageRoute.SECURITY -> SecurityPrivacyScreen(viewModel)
        ManageRoute.ABOUT -> AboutScreen(viewModel)
        ManageRoute.UPDATES -> UpdatesChangelogScreen(viewModel)
        ManageRoute.LICENSES -> LicensesScreen(viewModel)
        ManageRoute.PRIVACY_POLICY -> PrivacyPolicyScreen(viewModel)
        ManageRoute.FAQ_HELP -> FaqHelpScreen(viewModel)
        ManageRoute.EXTERNAL_STORAGE -> ExternalStorageScreen(viewModel)
    }
}

@Composable
internal fun ManageSubTopBar(title: String, onBack: () -> Unit, trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun ManageDashboard(viewModel: NeuronViewModel) {
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val logs by viewModel.requestLogs.collectAsStateWithLifecycle()
    val policy by viewModel.routingPolicy.collectAsStateWithLifecycle()
    val upgradeNotice by viewModel.upgradeNotice.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val extStorage by viewModel.externalStorage.collectAsStateWithLifecycle()

    var expandedCat by remember { mutableStateOf("ai") }

    val langSummary = when (appLanguage) {
        AppLanguage.SYSTEM -> stringResource(R.string.lang_system)
        AppLanguage.INDONESIAN -> stringResource(R.string.lang_id)
        AppLanguage.ENGLISH -> stringResource(R.string.lang_en)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    ) {
        item {
            Text(stringResource(R.string.nav_manage), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.manage_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatChipCard("Providers", providers.size.toString(), Modifier.weight(1f))
                StatChipCard("Models", models.size.toString(), Modifier.weight(1f))
                StatChipCard("Memories", memories.size.toString(), Modifier.weight(1f))
            }
        }

        upgradeNotice?.let { notice ->
            item {
                UpgradeNoticeBanner(
                    notice = notice,
                    onDismiss = { viewModel.dismissUpgradeNotice() },
                    onOpenAbout = { viewModel.openManageRoute(ManageRoute.UPDATES) },
                )
            }
        }

        if (policy?.privacyMode == "LOCAL_ONLY") {
            item {
                NeuronBanner(
                    Icons.Rounded.WifiOff,
                    stringResource(R.string.privacy_local_only),
                    stringResource(R.string.privacy_local_only_desc),
                )
            }
        }

        item {
            SettingsCategoryCard(
                icon = Icons.Rounded.Hub,
                title = stringResource(R.string.settings_cat_ai),
                subtitle = "${providers.size} providers · ${models.size} models · GGUF",
                expanded = expandedCat == "ai",
                tag = "settings_cat_ai",
                onToggle = { expandedCat = if (expandedCat == "ai") "" else "ai" },
            ) {
                ManageMenuItem(Icons.Rounded.Hub, stringResource(R.string.manage_providers), "${providers.size} configured · BYOK vault", "menu_providers") { viewModel.openManageRoute(ManageRoute.PROVIDERS) }
                ManageMenuItem(Icons.Rounded.Tune, stringResource(R.string.manage_models), "${models.size} registered · routing & capabilities", "menu_models") { viewModel.openManageRoute(ManageRoute.MODELS) }
                ManageMenuItem(Icons.Rounded.Memory, stringResource(R.string.manage_local_ai), "GGUF inspector active · optional llama.cpp NDK", "menu_local_ai") { viewModel.openManageRoute(ManageRoute.LOCAL_AI) }
            }
        }

        item {
            SettingsCategoryCard(
                icon = Icons.Rounded.AutoAwesome,
                title = stringResource(R.string.settings_cat_agents),
                subtitle = "Prompts (/) · Teams · ${memories.size} memories · MCP",
                expanded = expandedCat == "agents",
                tag = "settings_cat_agents",
                onToggle = { expandedCat = if (expandedCat == "agents") "" else "agents" },
            ) {
                ManageMenuItem(Icons.Rounded.AutoAwesome, stringResource(R.string.manage_prompts), "Reusable slash (/) templates", "menu_prompts") { viewModel.openManageRoute(ManageRoute.PROMPT_LIBRARY) }
                ManageMenuItem(Icons.Rounded.Groups, stringResource(R.string.manage_teams), "Role-based multi-agent collaboration", "menu_teams") { viewModel.openTeamsSection() }
                ManageMenuItem(Icons.Rounded.Psychology, stringResource(R.string.manage_memory), "${memories.size} scoped memories", "menu_memory") { viewModel.openManageRoute(ManageRoute.MEMORY) }
                ManageMenuItem(Icons.Rounded.Build, stringResource(R.string.manage_tools), "Built-in tools & MCP servers", "menu_tools") { viewModel.openManageRoute(ManageRoute.TOOLS_MCP) }
            }
        }

        item {
            SettingsCategoryCard(
                icon = Icons.Rounded.Storage,
                title = stringResource(R.string.settings_cat_data),
                subtitle = "Sync · Backup · Android/data · ${logs.size} logs",
                expanded = expandedCat == "data",
                tag = "settings_cat_data",
                onToggle = { expandedCat = if (expandedCat == "data") "" else "data" },
            ) {
                ManageMenuItem(Icons.Rounded.Sync, stringResource(R.string.manage_sync), "WebDAV, S3, self-hosted & conflicts", "menu_sync") { viewModel.openManageRoute(ManageRoute.SYNC) }
                ManageMenuItem(Icons.Rounded.Backup, stringResource(R.string.manage_backup), "Standard & AES-256-GCM archives", "menu_backup") { viewModel.openManageRoute(ManageRoute.BACKUP) }
                ManageMenuItem(Icons.Rounded.FolderCopy, stringResource(R.string.manage_external_storage), "Android/data · ${extStorage?.totalFiles ?: 0} file(s)", "menu_external_storage") { viewModel.openManageRoute(ManageRoute.EXTERNAL_STORAGE) }
                ManageMenuItem(Icons.Rounded.Shield, stringResource(R.string.manage_security), "Keystore vault & Local-Only mode", "menu_security") { viewModel.openManageRoute(ManageRoute.SECURITY) }
                ManageMenuItem(Icons.Rounded.Analytics, stringResource(R.string.manage_observability), "${logs.size} redacted logs & usage", "menu_observability") { viewModel.openManageRoute(ManageRoute.OBSERVABILITY) }
            }
        }

        item {
            SettingsCategoryCard(
                icon = Icons.Rounded.Palette,
                title = stringResource(R.string.settings_cat_appearance),
                subtitle = "Theme · $langSummary · Modules",
                expanded = expandedCat == "appearance",
                tag = "settings_cat_appearance",
                onToggle = { expandedCat = if (expandedCat == "appearance") "" else "appearance" },
            ) {
                ManageMenuItem(Icons.Rounded.Palette, stringResource(R.string.manage_appearance), "Theme, accent, density & $langSummary", "menu_appearance") { viewModel.openManageRoute(ManageRoute.APPEARANCE) }
                ManageMenuItem(Icons.Rounded.Extension, stringResource(R.string.manage_modules), "Enable/disable optional modules", "menu_modules") { viewModel.openManageRoute(ManageRoute.MODULES) }
            }
        }

        item {
            SettingsCategoryCard(
                icon = Icons.Rounded.Info,
                title = stringResource(R.string.settings_cat_info),
                subtitle = "v${AppVersionMetadata.versionName} · Updates · Policy · FAQ",
                expanded = expandedCat == "info",
                tag = "settings_cat_info",
                onToggle = { expandedCat = if (expandedCat == "info") "" else "info" },
            ) {
                ManageMenuItem(Icons.Rounded.Info, stringResource(R.string.manage_about), "NEURON ${AppVersionMetadata.displayLabel} & signing", "menu_about") { viewModel.openManageRoute(ManageRoute.ABOUT) }
                ManageMenuItem(Icons.Rounded.SystemUpdate, stringResource(R.string.manage_updates), "Check GitHub Releases & changelog", "menu_updates") { viewModel.openManageRoute(ManageRoute.UPDATES) }
                ManageMenuItem(Icons.Rounded.Gavel, stringResource(R.string.manage_licenses), "Open-source libraries & fonts", "menu_licenses") { viewModel.openManageRoute(ManageRoute.LICENSES) }
                ManageMenuItem(Icons.Rounded.VerifiedUser, stringResource(R.string.manage_privacy_policy), "Local-first & BYOK commitments", "menu_privacy_policy") { viewModel.openManageRoute(ManageRoute.PRIVACY_POLICY) }
                ManageMenuItem(Icons.Rounded.HelpOutline, stringResource(R.string.manage_faq_help), "Play Protect, guides & replay tour", "menu_faq_help") { viewModel.openManageRoute(ManageRoute.FAQ_HELP) }
            }
        }
    }
}

@Composable
private fun SettingsCategoryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    tag: String,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    NeuronCard(modifier = Modifier.testTag(tag)) {
        Surface(
            onClick = onToggle,
            color = androidx.compose.ui.graphics.Color.Transparent,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        androidx.compose.animation.AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun StatChipCard(label: String, value: String, modifier: Modifier = Modifier) {
    NeuronCard(modifier = modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp),
    )
}

@Composable
private fun ManageMenuItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit,
) {
    NeuronCard(onClick = onClick, modifier = Modifier.testTag(tag)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProvidersScreen(viewModel: NeuronViewModel) {
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val ext = LocalNeuronColors.current
    var selectedPreset by remember { mutableStateOf<ProviderPreset?>(null) }
    var startCustomMode by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<ProviderEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_providers),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
                trailing = {
                    FilledTonalIconButton(
                        onClick = {
                            editingProvider = null
                            selectedPreset = ProviderPresetCatalog.presets.first()
                            startCustomMode = false
                            showAddDialog = true
                        },
                        modifier = Modifier.testTag("add_provider_button"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.provider_add_action))
                    }
                },
            )
            NeuronBanner(
                Icons.Rounded.EnhancedEncryption,
                "BYOK · Encrypted Vault",
                "API keys are encrypted with Android Keystore AES-256-GCM and excluded from logs and backups.",
            )
            Spacer(Modifier.height(10.dp))

            NeuronCard(modifier = Modifier.testTag("provider_quick_add_card")) {
                Text(stringResource(R.string.provider_quick_add_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.provider_quick_add_subtitle, ProviderPresetCatalog.presets.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            editingProvider = null
                            selectedPreset = ProviderPresetCatalog.presets.first()
                            startCustomMode = false
                            showAddDialog = true
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("provider_mode_preset_open_btn"),
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.provider_mode_preset), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            editingProvider = null
                            selectedPreset = null
                            startCustomMode = true
                            showAddDialog = true
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("provider_mode_custom_open_btn"),
                    ) {
                        Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.provider_mode_custom), maxLines = 1)
                    }
                }
            }
        }

        if (providers.isEmpty()) {
            item {
                NeuronEmptyState(
                    icon = Icons.Rounded.Hub,
                    title = stringResource(R.string.provider_empty_title),
                    description = stringResource(R.string.provider_empty_body),
                )
            }
        } else {
            item { SectionLabel(stringResource(R.string.provider_configured_section, providers.size)) }
            items(providers, key = { it.id }) { p ->
                NeuronCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(p.baseUrl, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = p.isEnabled, onCheckedChange = { viewModel.toggleProviderEnabled(p) })
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NeuronStatusPill(
                            label = p.status,
                            containerColor = when (p.status) {
                                "CONNECTED" -> ext.successContainer
                                "FAILED" -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.secondaryContainer
                            },
                            contentColor = when (p.status) {
                                "CONNECTED" -> ext.success
                                "FAILED" -> MaterialTheme.colorScheme.onErrorContainer
                                else -> MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                        if (p.credentialRefId != null) NeuronStatusPill(label = "KEY STORED")
                        if (p.allowLocalHttp) NeuronStatusPill(label = "LOCAL HTTP")
                    }
                    if (!p.lastStatusMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(p.lastStatusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (p.type != ProviderType.LOCAL_LLAMA_CPP.name) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.testProviderConnection(p) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Test") }
                            OutlinedButton(
                                onClick = { viewModel.discoverModels(p) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Discover") }
                            IconButton(onClick = { editingProvider = p; startCustomMode = p.type == ProviderType.CUSTOM.name; showAddDialog = true }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit key", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.deleteProvider(p) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        val init = editingProvider
        var isCustomMode by remember(init, startCustomMode) {
            mutableStateOf(init?.let { it.type == ProviderType.CUSTOM.name } ?: startCustomMode)
        }
        var activePreset by remember(init, selectedPreset) {
            mutableStateOf(selectedPreset ?: ProviderPresetCatalog.presets.first())
        }
        var name by remember(init, startCustomMode) {
            mutableStateOf(init?.name ?: if (startCustomMode) "" else activePreset.name)
        }
        var baseUrl by remember(init, startCustomMode) {
            mutableStateOf(init?.baseUrl ?: if (startCustomMode) "https://" else activePreset.defaultBaseUrl)
        }
        var apiKey by remember(init) { mutableStateOf("") }
        var allowLocal by remember(init, startCustomMode) {
            mutableStateOf(init?.allowLocalHttp ?: if (startCustomMode) false else activePreset.allowLocalHttp)
        }
        var presetSearch by remember { mutableStateOf("") }
        var showPresetPicker by remember { mutableStateOf(false) }

        val effectiveType = when {
            init != null -> runCatching { ProviderType.valueOf(init.type) }.getOrDefault(ProviderType.CUSTOM)
            isCustomMode -> ProviderType.CUSTOM
            else -> activePreset.type
        }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (init == null) stringResource(R.string.provider_add_action) else "Edit ${init.name}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (init == null) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = !isCustomMode,
                                onClick = {
                                    isCustomMode = false
                                    name = activePreset.name
                                    baseUrl = activePreset.defaultBaseUrl
                                    allowLocal = activePreset.allowLocalHttp
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("provider_dialog_tab_preset"),
                            ) { Text(stringResource(R.string.provider_mode_preset)) }
                            SegmentedButton(
                                selected = isCustomMode,
                                onClick = {
                                    isCustomMode = true
                                    if (name == activePreset.name) name = ""
                                    if (baseUrl == activePreset.defaultBaseUrl) baseUrl = "https://"
                                    allowLocal = false
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("provider_dialog_tab_custom"),
                            ) { Text(stringResource(R.string.provider_mode_custom)) }
                        }

                        if (!isCustomMode) {
                            OutlinedButton(
                                onClick = { showPresetPicker = true },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_preset_picker_btn"),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(activePreset.name, style = MaterialTheme.typography.titleSmall)
                                    Text(activePreset.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Profile Name") },
                        placeholder = { Text(if (isCustomMode) "e.g. Local Ollama / vLLM" else activePreset.name) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Endpoint URL") },
                        supportingText = {
                            if (effectiveType == ProviderType.OPENAI || effectiveType == ProviderType.OPENAI_COMPATIBLE || effectiveType == ProviderType.CUSTOM) {
                                Text("Base URL ending in /v1 (do not append /chat/completions)")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(if (init?.credentialRefId != null) "Rotate API Key (leave blank to keep)" else "API Key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("provider_api_key_input"),
                    )
                    if (isCustomMode || init?.allowLocalHttp == true) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                stringResource(R.string.provider_allow_local_http),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(checked = allowLocal, onCheckedChange = { allowLocal = it })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveProvider(init?.id, name, effectiveType, baseUrl, apiKey.takeIf { it.isNotBlank() }, allowLocal)
                        showAddDialog = false
                    },
                    enabled = name.isNotBlank() && baseUrl.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("provider_save_btn"),
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )

        if (showPresetPicker) {
            val filteredPresets = remember(presetSearch) {
                val q = presetSearch.trim()
                if (q.isEmpty()) ProviderPresetCatalog.presets
                else ProviderPresetCatalog.presets.filter {
                    it.name.contains(q, ignoreCase = true) ||
                        it.note.contains(q, ignoreCase = true) ||
                        it.defaultBaseUrl.contains(q, ignoreCase = true)
                }
            }
            AlertDialog(
                onDismissRequest = { showPresetPicker = false },
                title = { Text(stringResource(R.string.provider_select_preset_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = presetSearch,
                            onValueChange = { presetSearch = it },
                            placeholder = { Text(stringResource(R.string.provider_preset_search_hint)) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("provider_preset_search_input"),
                        )
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(filteredPresets, key = { it.id }) { preset ->
                                NeuronCard(
                                    onClick = {
                                        activePreset = preset
                                        name = preset.name
                                        baseUrl = preset.defaultBaseUrl
                                        allowLocal = preset.allowLocalHttp
                                        showPresetPicker = false
                                    },
                                    modifier = Modifier.testTag("preset_option_${preset.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(preset.name, style = MaterialTheme.typography.titleSmall)
                                            Text(preset.defaultBaseUrl, style = MonoCodeStyle, color = MaterialTheme.colorScheme.primary)
                                            Text(preset.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (preset.id == activePreset.id) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showPresetPicker = false }) { Text(stringResource(R.string.popup_close)) }
                },
            )
        }
    }
}

@Composable
private fun ModelsScreen(viewModel: NeuronViewModel) {
    val models by viewModel.models.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    var showAddManual by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_models),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
                trailing = {
                    if (providers.isNotEmpty()) {
                        FilledTonalIconButton(onClick = { showAddManual = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = "Manual model")
                        }
                    }
                },
            )
        }
        if (models.isEmpty()) {
            item {
                NeuronEmptyState(
                    icon = Icons.Rounded.Tune,
                    title = "No models registered",
                    description = "Add a provider and tap Discover, register a model ID manually, or import a local GGUF file.",
                )
            }
        } else {
            items(models, key = { it.id }) { m ->
                NeuronCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(m.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(m.externalId, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (m.isDefaultChat) {
                            NeuronStatusPill(
                                "DEFAULT",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NeuronStatusPill(m.runtimeKind)
                        NeuronStatusPill(m.verificationStatus)
                        if (m.supportsVision == "SUPPORTED") NeuronStatusPill("VISION")
                        if (m.supportsTools == "SUPPORTED") NeuronStatusPill("TOOLS")
                        if (m.supportsEmbeddings == "SUPPORTED") NeuronStatusPill("EMBED")
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!m.isDefaultChat) {
                            OutlinedButton(
                                onClick = { viewModel.setDefaultChatModel(m) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Set default") }
                        }
                        IconButton(onClick = { viewModel.deleteModel(m.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (showAddManual && providers.isNotEmpty()) {
        var providerId by remember { mutableStateOf(providers.first().id) }
        var extId by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var vision by remember { mutableStateOf(false) }
        var tools by remember { mutableStateOf(false) }
        var embed by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddManual = false },
            title = { Text("Register Model Manually") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    providers.forEach { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = providerId == p.id, onClick = { providerId = p.id })
                            Text(p.name, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(value = extId, onValueChange = { extId = it }, label = { Text("Model ID (e.g. gpt-4o-mini)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = vision, onCheckedChange = { vision = it }); Text("Supports Vision") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = tools, onCheckedChange = { tools = it }); Text("Supports Tool Calling") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = embed, onCheckedChange = { embed = it }); Text("Embeddings Model") }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.registerManualModel(providerId, extId, name, vision, tools, embed, null)
                        showAddManual = false
                    },
                    enabled = extId.isNotBlank(),
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { showAddManual = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun LocalAiScreen(viewModel: NeuronViewModel) {
    val context = LocalContext.current
    val resources by viewModel.deviceResources.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val loadedId by viewModel.loadedLocalModelId.collectAsStateWithLifecycle()
    val localModels = remember(models) { models.filter { it.runtimeKind == "LOCAL_GGUF" } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importGgufModel(context, uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_local_ai),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
            )
            resources?.let { snap ->
                NeuronBanner(
                    icon = if (snap.nativeBridgeAvailable) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                    title = if (snap.nativeBridgeAvailable) {
                        "Local Inference Active (libneuron_llama.so)"
                    } else {
                        "GGUF Inspector Active · Native Inference Not Bundled"
                    },
                    body = if (snap.nativeBridgeAvailable) {
                        "libneuron_llama.so is loaded and ready for offline GGUF token generation."
                    } else {
                        "Implemented in this APK: GGUF binary header inspection, quantization/RAM checks, and model registration. Not compiled in default APK: libneuron_llama.so native token generation (see docs/LOCAL_AI.md for optional NDK CMake build). Zero silent cloud fallback will occur."
                    },
                    isWarning = !snap.nativeBridgeAvailable,
                )
                Spacer(Modifier.height(10.dp))
                NeuronCard {
                    Text("Device Hardware Snapshot", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Text("RAM: ${snap.availableRamMb} MB free / ${snap.totalRamMb} MB total", style = MonoCodeStyle)
                    Text("Storage: ${snap.freeStorageMb} MB free", style = MonoCodeStyle)
                    Text("CPU Cores: ${snap.cpuCores} · ABIs: ${snap.supportedAbis.joinToString()}", style = MonoCodeStyle)
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { picker.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("import_gguf_button"),
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import & Inspect GGUF Model")
            }
        }

        if (localModels.isEmpty()) {
            item {
                NeuronEmptyState(
                    icon = Icons.Rounded.Memory,
                    title = "No local GGUF models",
                    description = "Select any .gguf model file via Storage Access Framework to inspect its binary header, quantization, and RAM fit.",
                )
            }
        } else {
            items(localModels, key = { it.id }) { m ->
                NeuronCard {
                    Text(m.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Arch: ${m.localArchitecture ?: "unknown"} · Quant: ${m.localQuantization ?: "unknown"} · ${(m.localFileSizeBytes ?: 0L) / (1024L * 1024L)} MB",
                        style = MonoCodeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (loadedId == m.id) {
                            OutlinedButton(onClick = { viewModel.unloadLocalModel() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Unload") }
                        } else {
                            OutlinedButton(onClick = { viewModel.loadLocalModel(m) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Load") }
                        }
                        IconButton(onClick = { viewModel.deleteModel(m.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
