package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.core.security.UrlValidator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.feature.ArtifactItem
import com.example.feature.ArtifactSupport
import com.example.feature.ArtifactViewport
import com.example.feature.ConsoleLevel
import com.example.feature.PlaygroundConsoleEntry
import com.example.ui.components.NeuronStatusPill
import com.example.ui.theme.LocalNeuronColors
import com.example.ui.theme.MonoCodeStyle
import java.util.Locale

private enum class PlaygroundTab { PREVIEW, CODE, CONSOLE }

/**
 * Full-screen Claude Artifacts-style interactive Code Playground.
 * Uses a strictly sandboxed Android WebView with ZERO addJavascriptInterface bridges,
 * disabled file/content access, safe console forwarding via WebChromeClient.onConsoleMessage,
 * live editable Code tab with Apply & Re-run, viewport switcher, version history, and Iterate/Fix in Chat.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeuronPlaygroundDialog(
    initialArtifact: ArtifactItem,
    allVersions: List<ArtifactItem>,
    localOnly: Boolean,
    onDismiss: () -> Unit,
    onSaveCode: (language: String, title: String, code: String) -> Unit,
    onIterateInChat: (prompt: String) -> Unit,
    onCopied: (String) -> Unit,
) {
    val context = LocalContext.current
    val ext = LocalNeuronColors.current

    var selectedArtifact by remember(initialArtifact.id) { mutableStateOf(initialArtifact) }
    var activeTab by remember {
        mutableStateOf(if (initialArtifact.isRunnable) PlaygroundTab.PREVIEW else PlaygroundTab.CODE)
    }
    var editedCode by remember(selectedArtifact.id) { mutableStateOf(selectedArtifact.code) }
    var activeCode by remember(selectedArtifact.id) { mutableStateOf(selectedArtifact.code) }
    var viewport by remember { mutableStateOf(ArtifactViewport.DESKTOP) }
    var wrapCode by remember { mutableStateOf(false) }
    var runNonce by remember { mutableIntStateOf(0) }
    val consoleLogs = remember { mutableStateListOf<PlaygroundConsoleEntry>() }
    var showVersionMenu by remember { mutableStateOf(false) }

    val errorCount by remember {
        derivedStateOf { consoleLogs.count { it.level == ConsoleLevel.ERROR } }
    }
    val hasUnappliedChanges = editedCode != activeCode
    val isDark = ext.isDark

    val renderedHtml = remember(selectedArtifact.language, activeCode, isDark, localOnly) {
        ArtifactSupport.buildSandboxHtml(
            language = selectedArtifact.language,
            code = activeCode,
            isDark = isDark,
            localOnly = localOnly,
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("playground_dialog"),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("playground_close_button"),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_back))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedArtifact.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    NeuronStatusPill(
                                        label = selectedArtifact.language.uppercase(Locale.US),
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    if (allVersions.size > 1) {
                                        Box {
                                            Surface(
                                                onClick = { showVersionMenu = true },
                                                shape = RoundedCornerShape(999.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("playground_version_picker"),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        "v${selectedArtifact.version}/${allVersions.size}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    )
                                                    Icon(
                                                        Icons.Rounded.ArrowDropDown,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                            }
                                            DropdownMenu(
                                                expanded = showVersionMenu,
                                                onDismissRequest = { showVersionMenu = false },
                                            ) {
                                                allVersions.forEach { ver ->
                                                    DropdownMenuItem(
                                                        text = { Text("v${ver.version} · ${ver.title} (${ver.lineCount} lines)") },
                                                        leadingIcon = {
                                                            if (ver.id == selectedArtifact.id) {
                                                                Icon(Icons.Rounded.Check, contentDescription = null)
                                                            }
                                                        },
                                                        onClick = {
                                                            selectedArtifact = ver
                                                            consoleLogs.clear()
                                                            runNonce++
                                                            showVersionMenu = false
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = "v${selectedArtifact.version} · ${activeCode.lines().size} lines",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = {
                                    putPlainClip(context, editedCode)
                                    onCopied("Code copied")
                                },
                                modifier = Modifier.testTag("playground_copy_button"),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.playground_copy), modifier = Modifier.size(19.dp))
                            }
                            IconButton(
                                onClick = {
                                    onSaveCode(selectedArtifact.language, selectedArtifact.title, editedCode)
                                },
                                modifier = Modifier.testTag("playground_save_button"),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.playground_save), modifier = Modifier.size(19.dp))
                            }
                            IconButton(
                                onClick = {
                                    runCatching {
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, selectedArtifact.title)
                                            putExtra(Intent.EXTRA_TEXT, editedCode)
                                        }
                                        context.startActivity(Intent.createChooser(share, selectedArtifact.title))
                                    }
                                },
                                modifier = Modifier.testTag("playground_share_button"),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.playground_share), modifier = Modifier.size(19.dp))
                            }
                        }

                        // Segmented tabs: Preview | Code | Console
                        PrimaryTabRow(
                            selectedTabIndex = activeTab.ordinal,
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            Tab(
                                selected = activeTab == PlaygroundTab.PREVIEW,
                                onClick = { activeTab = PlaygroundTab.PREVIEW },
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(stringResource(R.string.playground_tab_preview))
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("playground_tab_preview"),
                            )
                            Tab(
                                selected = activeTab == PlaygroundTab.CODE,
                                onClick = { activeTab = PlaygroundTab.CODE },
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(stringResource(R.string.playground_tab_code) + if (hasUnappliedChanges) " •" else "")
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("playground_tab_code"),
                            )
                            Tab(
                                selected = activeTab == PlaygroundTab.CONSOLE,
                                onClick = { activeTab = PlaygroundTab.CONSOLE },
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                                        val label = if (consoleLogs.isNotEmpty()) {
                                            "${stringResource(R.string.playground_tab_console)} (${consoleLogs.size})"
                                        } else {
                                            stringResource(R.string.playground_tab_console)
                                        }
                                        Text(
                                            text = label,
                                            color = if (errorCount > 0) MaterialTheme.colorScheme.error else LocalContentColor.current,
                                        )
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("playground_tab_console"),
                            )
                        }
                    }
                }

                // Body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (activeTab) {
                        PlaygroundTab.PREVIEW -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Viewport toolbar
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        ArtifactViewport.entries.forEach { vp ->
                                            FilterChip(
                                                selected = viewport == vp,
                                                onClick = { viewport = vp },
                                                label = { Text(vp.label, style = MaterialTheme.typography.labelSmall) },
                                                leadingIcon = {
                                                    Icon(
                                                        when (vp) {
                                                            ArtifactViewport.MOBILE -> Icons.Rounded.Smartphone
                                                            ArtifactViewport.TABLET -> Icons.Rounded.TabletMac
                                                            ArtifactViewport.DESKTOP -> Icons.Rounded.DesktopWindows
                                                        },
                                                        contentDescription = null,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("playground_vp_${vp.name.lowercase()}"),
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            consoleLogs.clear()
                                            runNonce++
                                        },
                                        modifier = Modifier.testTag("playground_reload_button"),
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.playground_reload), modifier = Modifier.size(18.dp))
                                    }
                                }

                                if (localOnly && ArtifactSupport.requiresOnlineRuntime(selectedArtifact.language)) {
                                    Surface(
                                        color = ext.warningContainer,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.playground_local_only_cdn_note),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    val frameMod = if (viewport.widthDp != null) {
                                        Modifier
                                            .fillMaxHeight()
                                            .widthIn(max = viewport.widthDp!!.dp)
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                    } else {
                                        Modifier.fillMaxSize()
                                    }
                                    Surface(
                                        modifier = frameMod,
                                        shape = if (viewport.widthDp != null) RoundedCornerShape(14.dp) else RoundedCornerShape(0.dp),
                                        border = if (viewport.widthDp != null) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                                    ) {
                                        SandboxedPreviewWebView(
                                            html = renderedHtml,
                                            runNonce = runNonce,
                                            localOnly = localOnly,
                                            onConsoleMessage = { level, text ->
                                                if (consoleLogs.size > 200) consoleLogs.removeAt(0)
                                                consoleLogs.add(PlaygroundConsoleEntry(level, text))
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        PlaygroundTab.CODE -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        FilterChip(
                                            selected = wrapCode,
                                            onClick = { wrapCode = !wrapCode },
                                            label = { Text(stringResource(R.string.code_wrap_toggle), style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.code_line_count, editedCode.lines().size),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            consoleLogs.clear()
                                            activeCode = editedCode
                                            runNonce++
                                            activeTab = PlaygroundTab.PREVIEW
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("playground_apply_rerun_button"),
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.playground_apply_rerun))
                                    }
                                }

                                val lineNumbers = remember(editedCode) {
                                    val count = editedCode.lines().size.coerceAtLeast(1)
                                    (1..count).joinToString("\n")
                                }
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .background(MaterialTheme.colorScheme.surface),
                                ) {
                                    Text(
                                        text = lineNumbers,
                                        style = MonoCodeStyle.copy(
                                            lineHeight = 20.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        ),
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                            .padding(horizontal = 10.dp, vertical = 12.dp),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .then(
                                                if (wrapCode) Modifier else Modifier.horizontalScroll(rememberScrollState()),
                                            )
                                            .padding(12.dp),
                                    ) {
                                        BasicTextField(
                                            value = editedCode,
                                            onValueChange = { editedCode = it },
                                            textStyle = MonoCodeStyle.copy(
                                                lineHeight = 20.sp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 320.dp)
                                                .testTag("playground_code_editor"),
                                        )
                                    }
                                }
                            }
                        }

                        PlaygroundTab.CONSOLE -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.playground_console_summary, consoleLogs.size, errorCount),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (errorCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(
                                            onClick = {
                                                val text = consoleLogs.joinToString("\n") { "[${it.level}] ${it.message}" }
                                                putPlainClip(context, text)
                                                onCopied("Console log copied")
                                            },
                                            enabled = consoleLogs.isNotEmpty(),
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.playground_copy))
                                        }
                                        TextButton(
                                            onClick = { consoleLogs.clear() },
                                            enabled = consoleLogs.isNotEmpty(),
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.playground_clear_console))
                                        }
                                    }
                                }
                                if (consoleLogs.isEmpty()) {
                                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
                                            Text(
                                                stringResource(R.string.playground_console_empty),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        contentPadding = PaddingValues(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        itemsIndexed(consoleLogs) { _, entry ->
                                            val tint = when (entry.level) {
                                                ConsoleLevel.ERROR -> MaterialTheme.colorScheme.error
                                                ConsoleLevel.WARN -> ext.warning
                                                ConsoleLevel.LOG -> MaterialTheme.colorScheme.onSurface
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(10.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.Top,
                                                ) {
                                                    Text(
                                                        entry.level.name,
                                                        style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                                        color = tint,
                                                    )
                                                    Text(
                                                        entry.message,
                                                        style = MonoCodeStyle,
                                                        color = tint,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom action bar: Iterate / Fix in Chat
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (errorCount > 0) {
                            FilledTonalButton(
                                onClick = {
                                    val errs = consoleLogs.filter { it.level == ConsoleLevel.ERROR }
                                        .takeLast(5).joinToString("\n") { "- ${it.message}" }
                                    onIterateInChat(
                                        "Perbaiki error berikut pada artefak **${selectedArtifact.title}** (${selectedArtifact.language}):\n$errs\n\nBerikan versi lengkap yang sudah diperbaiki.",
                                    )
                                    onDismiss()
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("playground_fix_errors_button"),
                            ) {
                                Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.playground_fix_in_chat))
                            }
                        }
                        Button(
                            onClick = {
                                onIterateInChat(
                                    "Lanjutkan pengembangan artefak **${selectedArtifact.title}** (${selectedArtifact.language}): ",
                                )
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("playground_iterate_button"),
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.playground_iterate_in_chat))
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SandboxedPreviewWebView(
    html: String,
    runNonce: Int,
    localOnly: Boolean,
    onConsoleMessage: (ConsoleLevel, String) -> Unit,
) {
    val latestCallback by rememberUpdatedState(onConsoleMessage)
    val latestLocalOnly by rememberUpdatedState(localOnly)
    AndroidView(
        modifier = Modifier.fillMaxSize().testTag("playground_webview"),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    blockNetworkLoads = latestLocalOnly
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    builtInZoomControls = true
                    displayZoomControls = false
                }
                // Strictly NO addJavascriptInterface bridges!
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                        if (consoleMessage != null) {
                            val level = when (consoleMessage.messageLevel()) {
                                ConsoleMessage.MessageLevel.ERROR -> ConsoleLevel.ERROR
                                ConsoleMessage.MessageLevel.WARNING -> ConsoleLevel.WARN
                                else -> ConsoleLevel.LOG
                            }
                            latestCallback(level, consoleMessage.message().orEmpty())
                        }
                        return true
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val url = request?.url?.toString().orEmpty()
                        return !(url.startsWith("about:blank") || url.startsWith("data:"))
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): android.webkit.WebResourceResponse? {
                        val urlStr = request?.url?.toString().orEmpty()
                        if (!isSandboxSubresourceAllowed(urlStr, latestLocalOnly)) {
                            return android.webkit.WebResourceResponse(
                                "text/plain",
                                "UTF-8",
                                403,
                                if (latestLocalOnly) "Blocked in Local-Only mode" else "Blocked insecure or internal sandbox request",
                                emptyMap(),
                                java.io.ByteArrayInputStream(ByteArray(0)),
                            )
                        }
                        return super.shouldInterceptRequest(view, request)
                    }
                }
                tag = Triple(null, -1, latestLocalOnly)
            }
        },
        update = { webView ->
            webView.settings.blockNetworkLoads = latestLocalOnly
            val currentTag = webView.tag
            val desiredTag = Triple(html, runNonce, latestLocalOnly)
            if (currentTag != desiredTag) {
                webView.tag = desiredTag
                webView.loadDataWithBaseURL("https://neuron-sandbox.local/", html, "text/html", "UTF-8", null)
            }
        },
        onRelease = { webView ->
            runCatching {
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.destroy()
            }
        },
    )
}

internal fun isSandboxSubresourceAllowed(rawUrl: String, localOnly: Boolean): Boolean {
    val clean = rawUrl.trim()
    if (clean.isEmpty()) return false
    val lower = clean.lowercase(Locale.US)
    if (lower.startsWith("about:blank") || lower.startsWith("data:") || lower.startsWith("blob:")) {
        return true
    }
    val uri = runCatching { java.net.URI(clean) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
    val host = uri.host?.lowercase(Locale.US).orEmpty()
    if (scheme == "https" && host == "neuron-sandbox.local") {
        return true
    }
    if (localOnly) return false
    return UrlValidator.validatePublicHttpsEndpoint(clean).isSuccess
}
