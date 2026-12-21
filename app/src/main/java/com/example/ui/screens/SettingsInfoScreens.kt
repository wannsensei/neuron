package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.feature.*
import com.example.ui.components.NeuronBanner
import com.example.ui.components.NeuronCard
import com.example.ui.components.NeuronStatusPill
import com.example.ui.theme.MonoCodeStyle

@Composable
fun UpdatesChangelogScreen(viewModel: NeuronViewModel) {
    val lang by viewModel.appLanguage.collectAsStateWithLifecycle()
    val isId = remember(lang) { lang.isIndonesianActive() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_updates),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
            )
            AppUpdateActionCard(viewModel)
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isId) "Riwayat Perubahan (Changelog)" else "Version Changelog",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
        }
        items(AppChangelogRegistry.entries, key = { it.versionCode }) { entry ->
            val isCurrent = entry.versionName == AppVersionMetadata.versionName
            NeuronCard(modifier = Modifier.testTag("changelog_item_${entry.versionName}")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "v${entry.versionName} (${entry.versionCode})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    NeuronStatusPill(
                        label = if (isCurrent) (if (isId) "Terpasang · ${entry.dateLabel}" else "Installed · ${entry.dateLabel}") else entry.dateLabel,
                        containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    entry.highlights(isId).forEach { line ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text("•", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LicensesScreen(viewModel: NeuronViewModel) {
    val libs = remember {
        listOf(
            "Kotlin & Coroutines" to "Apache License 2.0",
            "Jetpack Compose & Material 3" to "Apache License 2.0",
            "AndroidX Room, Lifecycle & WorkManager" to "Apache License 2.0",
            "OkHttp" to "Apache License 2.0",
            "Moshi JSON" to "Apache License 2.0",
            "Plus Jakarta Sans Font" to "SIL Open Font License 1.1",
            "JetBrains Mono Font" to "SIL Open Font License 1.1",
            "llama.cpp JNI Bridge Interface" to "MIT License (optional native binary)",
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_licenses),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
            )
            NeuronBanner(
                icon = Icons.Rounded.Gavel,
                title = "Open-Source Credits",
                body = "NEURON bundles fonts locally and builds directly on trusted open-source libraries with no hidden ad or tracking SDKs.",
            )
        }
        items(libs, key = { it.first }) { (name, license) ->
            NeuronCard {
                Text(name, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(license, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun PrivacyPolicyScreen(viewModel: NeuronViewModel) {
    val lang by viewModel.appLanguage.collectAsStateWithLifecycle()
    val isId = remember(lang) { lang.isIndonesianActive() }

    val sections = remember(isId) {
        if (isId) {
            listOf(
                "1. Lokal-Utama (Local-First)" to "Seluruh riwayat chat, basis pengetahuan RAG, agent, tim multi-agent, prompt, dan pengaturan disimpan lokal di perangkatmu menggunakan database Room terisolasi.",
                "2. Bring Your Own Key (BYOK)" to "NEURON tidak menyertakan kunci API developer. Kunci API milikmu dienkripsi memakai Android Keystore AES-256-GCM dan tidak pernah dicatat di log maupun disertakan dalam auto-backup.",
                "3. Tanpa Iklan & Pelacak" to "Tidak ada SDK iklan, analitik pihak ketiga, maupun pengiriman prompt ke server perantara milik developer.",
                "4. Koneksi HTTPS & Mode Local-Only" to "Semua koneksi ke provider AI maupun pengecekan rilis GitHub wajib HTTPS. Jika mode Local-Only diaktifkan, seluruh permintaan keluar (termasuk cek update) diblokir total.",
                "5. Folder Data & Kontrol Pengguna" to "Folder Android/data/com.wannsensei.neuron/files/ hanya dipakai untuk cadangan, ekspor, model GGUF, dan log tanpa meminta izin penyimpanan luas. Kamu dapat mengekspor atau menghapus semua data kapan saja.",
            )
        } else {
            listOf(
                "1. Local-First Storage" to "All chats, RAG knowledge bases, agents, multi-agent teams, prompt templates, and preferences are stored locally on your device in an isolated Room database.",
                "2. Bring Your Own Key (BYOK)" to "NEURON ships zero bundled developer API keys. Your provider keys are encrypted with Android Keystore AES-256-GCM, excluded from logs, and excluded from auto-backups.",
                "3. Zero Ads or Tracking" to "There are no ad SDKs, third-party analytics trackers, or developer relay servers intercepting your prompts.",
                "4. HTTPS Only & Local-Only Mode" to "All outbound requests to AI providers and GitHub Releases enforce HTTPS. Enabling Local-Only mode blocks every outbound request, including update checks.",
                "5. App Folder & Full Control" to "The Android/data/com.wannsensei.neuron/files/ folder is used strictly for backups, exports, GGUF models, and redacted logs with zero broad storage permissions. Export or delete your data anytime.",
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_privacy_policy),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
            )
            NeuronBanner(
                icon = Icons.Rounded.VerifiedUser,
                title = if (isId) "Transparan & Privat" else "Transparent & Private",
                body = if (isId) "Terakhir diperbarui: 2026-12-20 · NEURON v${AppVersionMetadata.versionName}" else "Last updated: 2026-12-20 · NEURON v${AppVersionMetadata.versionName}",
            )
        }
        items(sections, key = { it.first }) { (heading, body) ->
            NeuronCard {
                Text(heading, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun FaqHelpScreen(viewModel: NeuronViewModel) {
    val lang by viewModel.appLanguage.collectAsStateWithLifecycle()
    val isId = remember(lang) { lang.isIndonesianActive() }

    val faqs = remember(isId) {
        if (isId) {
            listOf(
                "Kenapa aplikasi sideload seperti Lightcraft lolos Play Protect, sedangkan NEURON baru kadang muncul peringatan?" to
                    "Play Protect menilai reputasi sertifikat penandatangan & nama paket secara global. Aplikasi GitHub yang sudah lama terpasang oleh ribuan pengguna atau sertifikatnya terdaftar di Android Developer Verification / Play Protect Appeal otomatis dikenal aman. NEURON v1.6.1+ baru memakai package permanen com.wannsensei.neuron dan keystore rilis baru—APK rilis sudah debuggable=false, tanpa izin penyimpanan luas, tanpa DCL, dan tanpa pelacak. Setelah reputasi rilis terkumpul atau mengajukan Play Protect Appeal (support.google.com/googleplay/android-developer/contact/play_protect_appeal), peringatan ini berangsur hilang. Selalu cocokkan Sidik Jari SHA-256 sertifikat di halaman Tentang NEURON.",
                "Bagaimana cara pindah dari versi preview lama (com.aistudio.neuron.k7x2qp) ke com.wannsensei.neuron?" to
                    "Mulai v1.6.1, NEURON memakai Application ID permanen com.wannsensei.neuron, sehingga terpasang berdampingan dengan versi lama. Sebelum menghapus versi lama, buka Pengaturan → Cadangan & Pulihkan → Buat Cadangan (.json atau .nbak terenkripsi), lalu pulihkan file tersebut di com.wannsensei.neuron. Demi keamanan Android Keystore, API Key BYOK harus dimasukkan ulang.",
                "Bagaimana cara ganti model AI dengan cepat atau pakai suara ala ChatGPT?" to
                    "Di dalam ruang chat, ketuk badge/pil nama model tepat di bawah judul percakapan untuk membuka pencarian & filter per provider. Untuk suara: ketuk ikon mik (dikte inline langsung), ikon speaker pada balasan AI, atau ikon speaker di header atas untuk mengatur kecepatan (0.8x–1.5x), Auto-Read, serta memilih suara Lokal atau Cloud OpenAI (BYOK).",
                "Apa fungsi folder Android/data/com.wannsensei.neuron/files/?" to
                    "Folder khusus aplikasi ini dibuat otomatis tanpa izin penyimpanan luas untuk merapikan sub-folder backups/, exports/, models_gguf/, logs/, dan updates/. Lihat jalurnya di Pengaturan → Folder Data Eksternal.",
                "Seberapa sering pop-up update & changelog muncul?" to
                    "Pengecekan otomatis rilis GitHub dan pop-up info update dibatasi maksimal 1x setiap 7 hari saat membuka aplikasi (dan dijeda total jika mode Local-Only aktif).",
                "Bagaimana cara menghubungkan 100milionseek, DeepSeek, atau endpoint lokal (Ollama/vLLM)?" to
                    "Buka Pengaturan → Provider & API Hub, pilih Preset Provider (lalu cari preset seperti OpenAI, Gemini, DeepSeek, Qwen, 100milionseek) atau pilih Custom Endpoint untuk URL HTTPS/HTTP LAN lokal milikmu.",
            )
        } else {
            listOf(
                "Why do established GitHub releases like Lightcraft pass Play Protect while fresh builds may show a warning?" to
                    "Google Play Protect scores global reputation by signing certificate + package ID. Sideloaded apps with older certificate history, Android Developer Verification, or an approved Play Protect Appeal are trusted automatically. NEURON v1.6.1+ uses a brand-new permanent package (com.wannsensei.neuron) and release keystore—built with debuggable=false, zero broad storage permissions, zero dynamic code loading, and zero trackers. Submitting a Google Play Protect Appeal with your release SHA-256 certificate fingerprint resolves new-key warnings over time. Always verify the SHA-256 fingerprint in About NEURON.",
                "Upgrading from older preview builds (com.aistudio.neuron.k7x2qp) to com.wannsensei.neuron?" to
                    "Starting in v1.6.1, NEURON uses the permanent application ID com.wannsensei.neuron, which installs side-by-side. Before uninstalling the old preview build, open Settings → Backup & Restore → Create Backup (.json or encrypted .nbak), then restore it inside com.wannsensei.neuron. BYOK API keys stay bound to Android Keystore and must be re-entered.",
                "How do I quickly switch models or use ChatGPT-style Voice & Read-Aloud?" to
                    "Inside any chat, tap the model pill directly below the conversation title to search and filter models by provider. Tap the microphone for live inline dictation, tap Read Aloud on any reply for the floating audio player (0.8x–1.5x speed, pause/resume), or tap the header speaker icon to toggle Auto-Read and choose Local TTS vs Cloud OpenAI Voice (BYOK).",
                "What is Android/data/com.wannsensei.neuron/files/ used for?" to
                    "This app-specific external folder requires zero broad storage permissions and organizes backups/, exports/, models_gguf/, logs/, and updates/. Open Settings → External Data Folder to inspect or copy its path.",
                "How often does the update & changelog pop-up appear?" to
                    "Automatic GitHub Release checks and changelog pop-ups are throttled to at most once every 7 days on launch, and paused completely when Local-Only mode is enabled.",
                "How do I connect 100milionseek, DeepSeek, or custom local endpoints (Ollama/vLLM)?" to
                    "Go to Settings → Providers & API Hub and choose Preset Provider (searchable list including OpenAI, Gemini, DeepSeek, Qwen, 100milionseek) or Custom Endpoint for your own HTTPS or local LAN HTTP server.",
            )
        }
    }

    var expandedIdx by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_faq_help),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
            )
            NeuronCard(
                onClick = { viewModel.replayFeatureTour() },
                modifier = Modifier.testTag("replay_feature_tour_button"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.Explore, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.tour_replay), style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (isId) "Ulangi tutorial Spotlight interaktif yang menyorot tiap tombol utama." else "Replay the interactive Spotlight walkthrough highlighting every core control.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        items(faqs.indices.toList(), key = { it }) { idx ->
            val (q, a) = faqs[idx]
            val open = expandedIdx == idx
            NeuronCard(onClick = { expandedIdx = if (open) -1 else idx }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(q, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Icon(
                        if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(visible = open) {
                    Text(
                        a,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun ExternalStorageScreen(viewModel: NeuronViewModel) {
    val context = LocalContext.current
    val snapshot by viewModel.externalStorage.collectAsStateWithLifecycle()
    val lang by viewModel.appLanguage.collectAsStateWithLifecycle()
    val isId = remember(lang) { lang.isIndonesianActive() }

    LaunchedEffect(Unit) { viewModel.refreshExternalStorage() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_external_storage),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
                trailing = {
                    IconButton(onClick = { viewModel.refreshExternalStorage() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                    }
                },
            )
            NeuronBanner(
                icon = Icons.Rounded.FolderCopy,
                title = if (isId) "Tanpa Izin Penyimpanan Tambahan" else "Zero Storage Permissions Needed",
                body = if (isId) "Android otomatis menyediakan direktori pribadi aplikasi ini sehingga file cadangan, ekspor, dan GGUF tetap rapi & aman." else "Android automatically scopes this app-specific directory so backups, exports, and GGUF files stay organized without broad storage access.",
            )
        }
        snapshot?.let { snap ->
            item {
                NeuronCard(modifier = Modifier.testTag("external_storage_root_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (isId) "Lokasi Root Aplikasi" else "App Root Directory",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(snap.rootPath, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(
                            onClick = {
                                putPlainClip(context, snap.rootPath)
                                viewModel.notify(if (isId) "Jalur folder disalin." else "Folder path copied.")
                            },
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy path", modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NeuronStatusPill("${snap.totalFiles} file(s)")
                        NeuronStatusPill(AppExternalStorageHelper.formatBytes(snap.totalBytes))
                    }
                }
            }
            items(snap.folders, key = { it.name }) { folder ->
                NeuronCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("${folder.name}/", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (isId) folder.descriptionId else folder.descriptionEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        NeuronStatusPill("${folder.fileCount} · ${AppExternalStorageHelper.formatBytes(folder.totalBytes)}")
                    }
                }
            }
        }
    }
}

@Composable
fun AutoUpdateChangelogDialog(
    popup: AutoUpdatePopupState,
    downloadState: ApkDownloadState,
    needsInstallPermission: Boolean,
    onDismiss: () -> Unit,
    onDontShowToday: () -> Unit,
    onBackup: () -> Unit,
    onOpenRelease: (String) -> Unit,
    onDownloadApk: (GitHubReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallNow: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
) {
    val remoteRelease = popup.remoteRelease
    val hasDirectApk = popup.isRemoteUpdate && remoteRelease?.apkDownloadUrl != null

    AlertDialog(
        onDismissRequest = {
            if (downloadState !is ApkDownloadState.Downloading && downloadState !is ApkDownloadState.Verifying) {
                onDismiss()
            }
        },
        icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(popup.title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.popup_update_weekly_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
                popup.highlights.forEach { bullet ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text("•", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                        Text(bullet, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }
                }
                if (hasDirectApk && remoteRelease != null) {
                    Spacer(Modifier.height(4.dp))
                    ApkDownloadProgressBlock(
                        release = remoteRelease,
                        downloadState = downloadState,
                        needsInstallPermission = needsInstallPermission,
                        onDownload = { onDownloadApk(remoteRelease) },
                        onCancel = onCancelDownload,
                        onInstallNow = onInstallNow,
                        onOpenPermissionSettings = onOpenPermissionSettings,
                        onOpenReleasePage = popup.releaseUrl?.let { url ->
                            {
                                onOpenRelease(url)
                                onDismiss()
                            }
                        },
                    )
                }
                OutlinedButton(
                    onClick = {
                        onBackup()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("popup_quick_backup_button"),
                ) {
                    Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.update_quick_backup))
                }
            }
        },
        confirmButton = {
            if (hasDirectApk) {
                TextButton(
                    onClick = onDismiss,
                    enabled = downloadState !is ApkDownloadState.Verifying,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("popup_changelog_close_button"),
                ) {
                    Text(stringResource(R.string.popup_close))
                }
            } else if (popup.isRemoteUpdate && popup.releaseUrl != null) {
                Button(
                    onClick = {
                        onOpenRelease(popup.releaseUrl)
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("popup_open_release_button"),
                ) {
                    Text(stringResource(R.string.update_open_releases))
                }
            } else {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("popup_changelog_close_button"),
                ) {
                    Text(stringResource(R.string.popup_close))
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onDontShowToday,
                    enabled = downloadState !is ApkDownloadState.Downloading && downloadState !is ApkDownloadState.Verifying,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("popup_dont_show_today_button"),
                ) {
                    Text(stringResource(R.string.popup_dont_show_today))
                }
                if (popup.isRemoteUpdate && !hasDirectApk) {
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.popup_close))
                    }
                }
            }
        },
    )
}

private data class TourSlide(
    val icon: ImageVector,
    val titleEn: String,
    val bodyEn: String,
    val titleId: String,
    val bodyId: String,
)

@Composable
fun FeatureTourDialog(
    isIndonesian: Boolean,
    onFinish: () -> Unit,
) {
    val slides = remember {
        listOf(
            TourSlide(
                Icons.Rounded.Forum,
                "Rich Chat & Branching",
                "Replies render clean Markdown (bold, code, lists, tables, safe links). Edit any prompt or regenerate replies without losing older branches.",
                "Chat Rapi & Percabangan",
                "Balasan AI tampil rapi dengan Rich Markdown (tebal, kode, daftar, tabel, tautan aman). Edit pesan atau buat ulang tanpa menghapus cabang lama.",
            ),
            TourSlide(
                Icons.Rounded.AutoAwesome,
                "Slash (/) Prompts & Voice",
                "Type / in the composer to insert reusable prompt templates, tap the mic to dictate, or listen to any reply with Read Aloud.",
                "Prompt (/) & Dikte Suara",
                "Ketik / di kolom chat untuk memakai template cepat, tekan mikrofon untuk dikte suara, atau dengarkan balasan lewat fitur bacakan teks.",
            ),
            TourSlide(
                Icons.Rounded.Groups,
                "Multi-Agent Teams",
                "Open Agents → Teams to launch Pipeline, Roundtable, or Coordinator teams with 1-tap presets and live streaming collaboration.",
                "Tim Multi-Agent",
                "Buka tab Agen → Tim untuk menjalankan kolaborasi peran (Pipeline, Roundtable, Coordinator) dengan preset 1-klik.",
            ),
            TourSlide(
                Icons.Rounded.MenuBook,
                "Knowledge RAG & Workflows",
                "Import TXT, MD, DOCX, or PDF documents into local Knowledge Bases for grounded answers, and automate multi-step tasks in Workflows.",
                "Pengetahuan RAG & Alur Kerja",
                "Impor dokumen TXT, MD, DOCX, atau PDF ke Basis Pengetahuan lokal serta susun otomasi bertahap di tab Alur Kerja.",
            ),
            TourSlide(
                Icons.Rounded.SystemUpdate,
                "Safe Updates & Settings",
                "Settings is now organized into 5 clean categories with ID/EN/System language, Android/data storage overview, and weekly update checks.",
                "Update Aman & Settings Rapi",
                "Menu Pengaturan kini terbagi menjadi 5 kategori rapi lengkap dengan ganti bahasa, folder Android/data, serta cek update mingguan.",
            ),
        )
    }

    var page by remember { mutableIntStateOf(0) }
    val current = slides[page]

    AlertDialog(
        onDismissRequest = onFinish,
        icon = {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(current.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${page + 1} / ${slides.size} · ${stringResource(R.string.tour_title)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text(if (isIndonesian) current.titleId else current.titleEn, style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Text(
                if (isIndonesian) current.bodyId else current.bodyEn,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            if (page < slides.lastIndex) {
                Button(
                    onClick = { page++ },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("tour_next_button"),
                ) {
                    Text(stringResource(R.string.action_next))
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            } else {
                Button(
                    onClick = onFinish,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("tour_finish_button"),
                ) {
                    Text(stringResource(R.string.tour_start))
                }
            }
        },
        dismissButton = {
            Row {
                if (page > 0) {
                    TextButton(onClick = { page-- }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_back))
                    }
                } else {
                    TextButton(
                        onClick = onFinish,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("tour_skip_button"),
                    ) {
                        Text(stringResource(R.string.tour_skip))
                    }
                }
            }
        },
    )
}
