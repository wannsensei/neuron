package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.feature.*
import com.example.ui.components.MarkdownMessageText
import com.example.ui.components.NeuronCard
import com.example.ui.components.NeuronStatusPill
import com.example.ui.theme.LocalNeuronColors
import com.example.ui.theme.MonoCodeStyle

@Composable
fun UpgradeNoticeBanner(
    notice: UpgradeNoticeState,
    onDismiss: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag("upgrade_notice_banner"),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        stringResource(R.string.update_banner_title, notice.currentVersionName),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("upgrade_banner_dismiss")) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel), modifier = Modifier.size(18.dp))
                }
            }
            val dbNote = if (notice.isDbUpgraded) {
                stringResource(R.string.update_banner_db_upgraded, notice.previousDbVersion, notice.currentDbVersion)
            } else {
                stringResource(R.string.update_banner_body, notice.previousVersionName ?: "v${notice.previousVersionCode}")
            }
            Text(dbNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenAbout()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.update_check_button))
                }
            }
        }
    }
}

@Composable
fun AppIdentityAndSigningCards(viewModel: NeuronViewModel) {
    val context = LocalContext.current
    val ext = LocalNeuronColors.current
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val installedSha = remember(context) { AppVersionMetadata.readInstalledSigningSha256(context) }
    val signatureMatchesPin = installedSha != null && installedSha.equals(AppVersionMetadata.EXPECTED_DEBUG_SHA256, ignoreCase = true)
    val computeEngineLabel = remember(appLanguage) {
        com.example.integrations.rust.NeuronRustBridge.runtimeStatusLabel(appLanguage.isIndonesianActive())
    }

    NeuronCard(modifier = Modifier.testTag("about_version_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("NEURON ${AppVersionMetadata.displayLabel}", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.app_tagline), style = MaterialTheme.typography.bodyMedium)
            }
            NeuronStatusPill(label = stringResource(R.string.db_schema_pill, AppVersionMetadata.DB_SCHEMA_VERSION))
        }
        Spacer(Modifier.height(8.dp))
        Text("Native Kotlin · Jetpack Compose · Material 3 · Room · WorkManager · OkHttp · Android Keystore · Hybrid Rust Core", style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        NeuronStatusPill(
            label = computeEngineLabel,
            containerColor = if (com.example.integrations.rust.NeuronRustBridge.isNativeLoaded) ext.successContainer else MaterialTheme.colorScheme.secondaryContainer,
            contentColor = if (com.example.integrations.rust.NeuronRustBridge.isNativeLoaded) ext.success else MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Spacer(Modifier.height(6.dp))
        Text("Fonts bundled locally: Plus Jakarta Sans, Space Grotesk, Newsreader & JetBrains Mono.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    NeuronCard(modifier = Modifier.testTag("about_signing_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.update_signing_title), style = MaterialTheme.typography.titleSmall)
            if (installedSha != null) {
                NeuronStatusPill(
                    label = if (signatureMatchesPin) stringResource(R.string.update_sig_verified) else stringResource(R.string.update_sig_custom),
                    containerColor = if (signatureMatchesPin) ext.successContainer else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (signatureMatchesPin) ext.success else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.update_signing_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                installedSha ?: AppVersionMetadata.EXPECTED_DEBUG_SHA256,
                style = MonoCodeStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    putPlainClip(context, installedSha ?: AppVersionMetadata.EXPECTED_DEBUG_SHA256)
                    viewModel.notify("Signing Certificate SHA-256 Fingerprint copied.")
                },
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Signing Certificate SHA-256", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun AppUpdateActionCard(viewModel: NeuronViewModel) {
    val context = LocalContext.current
    val ext = LocalNeuronColors.current
    val updateState by viewModel.updateCheckState.collectAsStateWithLifecycle()
    val downloadState by viewModel.apkDownloadState.collectAsStateWithLifecycle()
    val needsInstallPerm by viewModel.needsInstallPermission.collectAsStateWithLifecycle()

    NeuronCard(modifier = Modifier.testTag("about_update_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.update_section_title), style = MaterialTheme.typography.titleMedium)
            if (updateState is UpdateCheckState.Checking) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.update_section_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { viewModel.checkForAppUpdates() },
                enabled = updateState !is UpdateCheckState.Checking &&
                    downloadState !is ApkDownloadState.Downloading &&
                    downloadState !is ApkDownloadState.Verifying,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("check_updates_button"),
            ) {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.update_check_button), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = { viewModel.exportBackup(password = null) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("quick_backup_button"),
            ) {
                Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.update_quick_backup), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        AnimatedVisibility(visible = updateState !is UpdateCheckState.Idle && updateState !is UpdateCheckState.Checking) {
            Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (val s = updateState) {
                    is UpdateCheckState.UpToDate -> {
                        NeuronStatusPill(
                            label = stringResource(R.string.update_up_to_date, s.currentVersion),
                            containerColor = ext.successContainer,
                            contentColor = ext.success,
                        )
                    }
                    is UpdateCheckState.NoReleaseYet -> {
                        NeuronStatusPill(label = stringResource(R.string.update_no_release_yet))
                        TextButton(
                            onClick = { AppVersionMetadata.openReleasePage(context, AppVersionMetadata.RELEASES_PAGE_URL) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.update_open_releases))
                        }
                    }
                    is UpdateCheckState.BlockedByPrivacy -> {
                        Text(
                            stringResource(R.string.update_blocked_local_only),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is UpdateCheckState.Error -> {
                        Text(
                            stringResource(R.string.update_check_error, s.message),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    is UpdateCheckState.UpdateAvailable -> {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    stringResource(R.string.update_available_title, s.release.tagName),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                if (s.release.notesPreview.isNotBlank()) {
                                    MarkdownMessageText(
                                        content = s.release.notesPreview,
                                        textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        onCopied = { viewModel.notify(it) },
                                    )
                                }
                                ApkDownloadProgressBlock(
                                    release = s.release,
                                    downloadState = downloadState,
                                    needsInstallPermission = needsInstallPerm,
                                    onDownload = { viewModel.downloadAndPrepareUpdate(s.release) },
                                    onCancel = { viewModel.cancelApkDownload() },
                                    onInstallNow = { viewModel.installDownloadedApk() },
                                    onOpenPermissionSettings = { viewModel.openInstallPermissionSettings() },
                                    onOpenReleasePage = { AppVersionMetadata.openReleasePage(context, s.release.htmlUrl) },
                                )
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
fun ApkDownloadProgressBlock(
    release: GitHubReleaseInfo,
    downloadState: ApkDownloadState,
    needsInstallPermission: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onInstallNow: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onOpenReleasePage: (() -> Unit)? = null,
) {
    val ext = LocalNeuronColors.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (release.apkAssetName != null) {
            val sizeLabel = if (release.apkSizeBytes > 0L) {
                " · ${AppExternalStorageHelper.formatBytes(release.apkSizeBytes)}"
            } else {
                ""
            }
            Text(
                text = "${release.apkAssetName}$sizeLabel",
                style = MonoCodeStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        when (downloadState) {
            is ApkDownloadState.Idle -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (release.apkDownloadUrl != null) {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("download_install_apk_button"),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.update_download_install))
                        }
                    }
                    if (onOpenReleasePage != null) {
                        OutlinedButton(
                            onClick = onOpenReleasePage,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_release_page_button"),
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.update_open_releases))
                        }
                    }
                }
            }
            is ApkDownloadState.Downloading -> {
                val downloadedLabel = buildString {
                    append(AppExternalStorageHelper.formatBytes(downloadState.downloadedBytes))
                    if (downloadState.totalBytes > 0L) {
                        append(" / ")
                        append(AppExternalStorageHelper.formatBytes(downloadState.totalBytes))
                    }
                }
                if (downloadState.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { (downloadState.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Text(
                    text = stringResource(R.string.update_downloading_progress, downloadState.progressPercent, downloadedLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("cancel_apk_download_button"),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_cancel))
                }
            }
            is ApkDownloadState.Verifying -> {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(R.string.update_verifying_apk),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            is ApkDownloadState.ReadyToInstall -> {
                NeuronStatusPill(
                    label = stringResource(R.string.update_verified_ready),
                    containerColor = ext.successContainer,
                    contentColor = ext.success,
                )
                Text(
                    text = "v${downloadState.versionName} (${downloadState.versionCode}) · ${downloadState.sha256.take(23)}…",
                    style = MonoCodeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (needsInstallPermission) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                stringResource(R.string.update_allow_install_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                stringResource(R.string.update_allow_install_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = onOpenPermissionSettings,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_install_permission_button"),
                                ) {
                                    Text(stringResource(R.string.update_allow_install_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = onInstallNow,
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("install_verified_apk_button"),
                                ) {
                                    Text(stringResource(R.string.update_install_now))
                                }
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = onInstallNow,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("install_verified_apk_button"),
                    ) {
                        Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.update_install_now))
                    }
                }
            }
            is ApkDownloadState.Error -> {
                Text(
                    text = downloadState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (release.apkDownloadUrl != null) {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("download_install_apk_button"),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.update_download_install), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (onOpenReleasePage != null) {
                        OutlinedButton(
                            onClick = onOpenReleasePage,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("open_release_page_button"),
                        ) {
                            Text(stringResource(R.string.update_open_releases))
                        }
                    }
                }
            }
        }
    }
}
