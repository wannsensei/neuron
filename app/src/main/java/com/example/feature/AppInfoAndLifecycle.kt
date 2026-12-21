package com.example.feature

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import java.io.File
import java.util.Locale

enum class AppLanguage(val code: String) {
    SYSTEM("SYSTEM"),
    INDONESIAN("id"),
    ENGLISH("en");

    companion object {
        const val SETTINGS_KEY = "app_language"

        fun fromCode(raw: String?): AppLanguage = when (raw?.trim()) {
            INDONESIAN.code -> INDONESIAN
            ENGLISH.code -> ENGLISH
            else -> SYSTEM
        }
    }

    fun resolveLocale(defaultLocale: Locale = Locale.getDefault()): Locale = when (this) {
        SYSTEM -> defaultLocale
        INDONESIAN -> Locale.forLanguageTag("id")
        ENGLISH -> Locale.ENGLISH
    }

    /**
     * Wraps [base] in a [ContextWrapper] that supplies localized [Resources] & [AssetManager]
     * while preserving [base] in the wrapper chain so `ComponentActivity`,
     * `ActivityResultRegistryOwner`, and `OnBackPressedDispatcherOwner` lookups never break.
     */
    fun wrapContext(base: Context): Context {
        if (this == SYSTEM) return base
        val target = resolveLocale()
        val config = Configuration(base.resources.configuration)
        config.setLocale(target)
        config.setLayoutDirection(target)
        val localizedContext = base.createConfigurationContext(config)
        return object : ContextWrapper(base) {
            override fun getResources(): Resources = localizedContext.resources
            override fun getAssets(): AssetManager = localizedContext.assets
            override fun createConfigurationContext(overrideConfiguration: Configuration): Context {
                return base.createConfigurationContext(overrideConfiguration)
            }
        }
    }

    fun isIndonesianActive(currentLocale: Locale = Locale.getDefault()): Boolean = when (this) {
        INDONESIAN -> true
        ENGLISH -> false
        SYSTEM -> {
            val lang = currentLocale.language.lowercase()
            lang == "id" || lang == "in"
        }
    }
}

data class AppChangelogEntry(
    val versionName: String,
    val versionCode: Int,
    val dateLabel: String,
    val highlightsEn: List<String>,
    val highlightsId: List<String>,
) {
    fun highlights(isIndonesian: Boolean): List<String> =
        if (isIndonesian) highlightsId else highlightsEn
}

object AppChangelogRegistry {
    val entries: List<AppChangelogEntry> = listOf(
        AppChangelogEntry(
            versionName = "1.7.2",
            versionCode = 11,
            dateLabel = "2026-12-21",
            highlightsEn = listOf(
                "Fixed: Stalled thinking streams now stop automatically after 60s, and relay tool_calls endings recover cleanly with one-tap Retry without Thinking.",
                "Improved: Redesigned floating attachment menu with Camera, Photos, Files, MCP Plugins, and a Think toggle.",
                "Improved: Cleaner floating pill chat header, readable response times (e.g. 51.3s), and expanded Rust core support for think-tag splitting and token counting.",
            ),
            highlightsId = listOf(
                "Perbaikan Bug: Streaming yang macet saat berpikir kini otomatis berhenti setelah 60 detik, dan respons tool_calls ditangani rapi dengan tombol Ulangi tanpa Thinking.",
                "Peningkatan: Menu lampiran melayang baru berisi Kamera, Foto, Berkas, Plugin MCP, dan tombol Thinking.",
                "Peningkatan: Tampilan header pil mengambang lebih bersih, waktu respons mudah dibaca (misal 51.3s), serta perluasan inti Rust untuk pemisah tag thinking dan hitung token.",
            ),
        ),
        AppChangelogEntry(
            versionName = "1.7.1",
            versionCode = 10,
            dateLabel = "2026-12-21",
            highlightsEn = listOf(
                "Fixed: Provider streaming & HTTP-200 error handling across OpenAI-compatible relays (100milionseek discovery & preset URL), Gemini (thoughtsTokenCount & cancel), and Anthropic (turn role merging & cancel); workflow streaming timeouts; full backup/restore parity; JNI UTF-8/temperature stability; double-tap send lock; and text/*/PDF share intents.",
                "Security: Excluded vault/backups/documents/databases from Android cloud backup & device transfer, locked down WebView Playground subresources, redacted all secret formats (hms-, AQ., gsk_, xai-, or-, sk-proj-), enforced Sync SSRF/redirect/path-traversal & bounded reads, and capped DOCX XML decompression against zip-bombs.",
                "Improved: Real-time cold-start + background update notifications with 'Don't show me today' dialog control, hybrid Rust core crate (neuron_core via CI cargo-ndk) with seamless Kotlin fallback, atomic VectorStore locking, bounded arithmetic parser depth, 65ms throttled streaming DB writes, and 48dp touch targets.",
            ),
            highlightsId = listOf(
                "Perbaikan Bug: Penanganan error HTTP-200/SSE pada OpenAI-compatible (filter discovery & preset 100milionseek), Gemini (thoughtsTokenCount & cancel), dan Anthropic (gabung role & cancel); timeout streaming workflow; backup/restore penuh; kestabilan UTF-8/suhu JNI; kunci double-tap kirim; serta berbagi berkas text/*/PDF.",
                "Keamanan: Kecualikan vault/backup/dokumen/database dari cloud backup & device transfer Android, isolasi ketat subresource WebView Playground, redaksi seluruh format kunci API, proteksi Sync dari SSRF/redirect/path-traversal, serta batas aman DOCX zip-bomb.",
                "Peningkatan: Listener update real-time tiap buka aplikasi + notifikasi OS dan tombol 'Jangan tampilkan hari ini', fondasi mesin hybrid Rust (neuron_core lewat CI cargo-ndk) dengan fallback Kotlin otomatis, lock atomik VectorStore, batas kedalaman parser matematika, throttling DB 65ms, dan area sentuh 48dp.",
            ),
        ),
        AppChangelogEntry(
            versionName = "1.7.0",
            versionCode = 9,
            dateLabel = "2026-12-21",
            highlightsEn = listOf(
                "Fixed blank COMPLETED replies when reasoning models spend tokens thinking—now captures reasoning_content, reasoning, <think> tags, Gemini thought parts, and Anthropic thinking blocks with clear diagnostics if content is empty.",
                "Added real-time ChatGPT/Claude-style Thinking trace card with live elapsed timer and collapsible accordion persisted locally in chat history.",
                "Added Claude Artifacts-style interactive Code Playground: sandboxed WebView Preview (HTML/CSS/JS/SVG/JSON/Markdown + CDN mode for Mermaid/React), editable Code tab with Apply & Re-run, live Console tab, Mobile/Tablet/Desktop viewport switcher, Version history, SAF Save/Export, and Fix/Iterate in Chat.",
                "Fixed forced auto-scroll during streaming with smart non-fighting stick-to-bottom tracking and a floating Jump to latest pill.",
                "Editorial Modern chat redesign (soft bubbles, clean grouped action bars, starter prompt cards, enhanced code blocks with Run/Wrap/Save/Copy) plus Release Notes Markdown rendering.",
                "Appearance & Theme Studio: Live mini-workspace preview, AMOLED True Black mode, 8 curated presets, custom hex color picker with contrast pairing, locally bundled fonts (Plus Jakarta Sans, Space Grotesk, Newsreader), font scale slider, corner radius, bubble styles, and Reset Defaults.",
            ),
            highlightsId = listOf(
                "Memperbaiki balasan COMPLETED yang kosong pada model reasoning (misal DeepSeek): kini menangkap reasoning_content, reasoning, tag <think>, thought Gemini, dan thinking Anthropic lengkap dengan diagnosa jelas bila respons akhir kosong.",
                "Kartu proses Thinking real-time ala ChatGPT & Claude dengan timer langsung (Thinking… → Thought for X.Xs) dan accordion yang tersimpan di riwayat obrolan.",
                "Code Playground interaktif ala Claude Artifacts di dalam chat: pratinjau WebView terisolasi (HTML/CSS/JS/SVG/JSON/Markdown + opsi CDN Mermaid/React), tab Code yang bisa diedit & jalankan ulang, tab Console live, pengatur ukuran layar Mobile/Tablet/Full, riwayat versi, simpan berkas SAF, dan tombol Perbaiki/Lanjutkan di Chat.",
                "Memperbaiki auto-scroll yang memaksa saat streaming: kini pengguna bebas scroll naik/turun dengan pelacakan pintar dan tombol melayang Ke terbaru ↓.",
                "Tampilan chat Editorial Modern (gelembung halus, bar aksi rapi, kartu starter prompt, kartu kode dengan tombol Run/Wrap/Save/Copy) serta perbaikan tampilan Markdown pada catatan rilis Pembaruan.",
                "Studio Tampilan & Tema baru: pratinjau live, mode AMOLED Hitam Pekat, 8 palet pilihan, warna heks kustom, font lokal (Plus Jakarta Sans, Space Grotesk, Newsreader), slider ukuran teks, radius sudut, gaya gelembung chat, dan tombol Reset.",
            ),
        ),
        AppChangelogEntry(
            versionName = "1.6.2",
            versionCode = 8,
            dateLabel = "2026-12-21",
            highlightsEn = listOf(
                "Fixed Workflows tab force-close when switching app language (preserved ActivityResultRegistryOwner across localized ContextWrapper).",
                "Fixed soft keyboard (IME) covering the chat input bar—messages and composer now rise smoothly above the keyboard.",
                "Added prominent New Chat FAB and a searchable, provider-grouped Model Picker bottom sheet directly in the chat header.",
                "Upgraded Voice Input & Read-Aloud: live inline SpeechRecognizer waveform plus ChatGPT-style floating TTS player bar with speed controls (0.8x–1.5x), Auto-Read, Local TTS, and optional Cloud OpenAI Voice (BYOK).",
                "Redesigned Providers Quick Add with a compact Preset Provider vs Custom Endpoint selector, added optional permissions step in onboarding, and replaced static slides with an interactive Spotlight coach-mark tour.",
            ),
            highlightsId = listOf(
                "Memperbaiki force-close pada tab Alur Kerja (Workflows) saat bahasa aplikasi diganti, serta memastikan peluncur izin OS selalu stabil.",
                "Memperbaiki keyboard (IME) yang menutupi kotak ketik chat—kolom pesan kini otomatis naik rapi di atas keyboard.",
                "Menambahkan tombol melayang (FAB) Obrolan Baru yang jelas serta pemilih Model cepat (pencarian & filter provider) langsung di header chat.",
                "Upgrade Suara & TTS ala ChatGPT: dikte suara inline langsung di layar plus pemutar TTS mengambang dengan kontrol kecepatan (0.8x–1.5x), Auto-Read, suara Lokal, dan opsi Cloud OpenAI (BYOK).",
                "Merapikan halaman Provider dengan mode pilih Preset vs Custom Endpoint, menambah langkah izin opsional di onboarding, dan mengganti tur statis dengan tutorial Spotlight interaktif.",
            ),
        ),
        AppChangelogEntry(
            versionName = "1.6.1",
            versionCode = 7,
            dateLabel = "2026-12-20",
            highlightsEn = listOf(
                "Permanent Android package identity (com.wannsensei.neuron). Breaking migration from preview package IDs: export a workspace backup before switching and restore into v1.6.1.",
                "Production CI Release Lane: Release APKs are built with debuggable=false and R8 optimization; Debug artifacts never publish as production releases.",
                "Hardened MCP & URL security: blocks redirects toward internal IPs, checks resolved DNS addresses (loopback/private/link-local/CGNAT), caps response bytes, and enforces timeouts.",
                "Native Android runtime permissions: on-demand OS dialogs for Voice Input (RECORD_AUDIO) and Workflow Notifications (POST_NOTIFICATIONS on Android 13+) with rationale dialogs, never-nag decline handling, and Settings shortcut, plus official Android Photo Picker.",
                "UI polish & transparency: refined 3-node adaptive launcher icon, clearer Release Signing Certificate SHA-256 Fingerprint labels, and explicit Local AI native library status.",
            ),
            highlightsId = listOf(
                "Identitas paket Android permanen (com.wannsensei.neuron). Catatan migrasi dari versi pratinjau: buat cadangan workspace dulu lalu pulihkan di v1.6.1.",
                "Jalur Release Produksi di CI: APK rilis dibangun dengan debuggable=false dan R8; build Debug tidak pernah dipublikasikan sebagai rilis produksi.",
                "Pengamanan MCP & URL: memblokir redirect ke IP internal, memvalidasi hasil DNS (loopback/privat/link-local/CGNAT), membatasi ukuran respons, serta menerapkan timeout.",
                "Izin runtime Android native: dialog izin OS untuk Dikte Suara dan Notifikasi Workflow (Android 13+) lengkap dengan penjelasan singkat, penanganan penolakan tanpa mengulang paksa, pintasan Pengaturan, serta Android Photo Picker resmi.",
                "Polesan tampilan & transparansi: ikon 3-node yang lebih khas, istilah Sidik Jari SHA-256 Sertifikat Penandatanganan yang tepat, dan status jujur library native Local AI.",
            ),
        ),
        AppChangelogEntry(
            versionName = "1.6.0",
            versionCode = 6,
            dateLabel = "2026-12-20",
            highlightsEn = listOf(
                "Direct in-app APK updater: downloads GitHub Release APK with live progress, verifies file size & Signing Certificate SHA-256 Fingerprint, and launches the Android Package Installer.",
                "ChatGPT-grade Markdown engine: recursive inline parsing fixes links inside bold (**[link](url)**), bare HTTPS auto-links, nested lists, and task checkboxes.",
                "Real Bold typography across chat headings and bold spans.",
                "Automated GitHub Actions CI workflow with Release Notes changelog extraction.",
            ),
            highlightsId = listOf(
                "Update APK langsung di dalam aplikasi: unduh rilis dengan progres langsung, verifikasi ukuran & Sidik Jari SHA-256 Sertifikat Penandatanganan, lalu buka Android Package Installer.",
                "Perbaikan menyeluruh Markdown chat: mendukung link di dalam teks tebal (**[tautan](url)**), auto-link URL polos, daftar bersarang, dan kotak centang.",
                "Bobot huruf Bold asli di judul dan teks tebal ruang obrolan.",
                "Otomatisasi workflow GitHub Actions dengan catatan rilis changelog.",
            ),
        ),
        AppChangelogEntry(
            versionName = "1.5.0",
            versionCode = 5,
            dateLabel = "2026-12-20",
            highlightsEn = listOf(
                "ChatGPT-style Rich Markdown rendering (bold, italic, inline code, headings, lists, quotes, dividers, safe HTTPS links, and scrollable tables).",
                "Settings reorganized into 5 clean categories with separate About NEURON, Updates & Changelog, Licenses, Privacy Policy, and FAQ & Help pages.",
                "Instant in-app language switcher (System, English, Bahasa Indonesia).",
                "Automatic update & changelog pop-up check throttled to max 1x every 7 days.",
                "Zero-permission external folder structure under Android/data/com.wannsensei.neuron/files/ (backups, exports, models_gguf, logs).",
                "Skippable first-time setup checklist and replayable 5-card interactive feature tour.",
                "Pinned CI signing certificate SHA-256 fingerprint alignment + Play Protect guidance in FAQ.",
            ),
            highlightsId = listOf(
                "Render Rich Markdown di chat (tebal, miring, kode inline, judul, daftar, kutipan, garis pemisah, tautan HTTPS aman, dan tabel geser).",
                "Menu Settings dirapikan menjadi 5 kategori bersih dengan halaman About, Updates & Changelog, Licenses, Privacy Policy, dan FAQ & Help terpisah.",
                "Ganti bahasa langsung di aplikasi (Sistem, Bahasa Indonesia, English).",
                "Listener & pop-up info update/changelog otomatis saat buka app, dibatasi maks 1x setiap 7 hari.",
                "Struktur folder Android/data/com.wannsensei.neuron/files/ tanpa izin penyimpanan tambahan (backups, exports, models_gguf, logs).",
                "Checklist setup awal yang bisa di-skip serta tur fitur interaktif 5 kartu yang bisa diulang kapan saja dari FAQ & Help.",
                "Sidik jari SHA-256 sertifikat terpin di GitHub Actions + panduan Google Play Protect di FAQ.",
            ),
        ),
        AppChangelogEntry(
            versionName = "1.4.0",
            versionCode = 4,
            dateLabel = "2026-12-19",
            highlightsEn = listOf(
                "GitHub Releases HTTPS update checker with safe browser download.",
                "SHA-256 signing fingerprint verification card and GitHub Actions pinned keystore CI.",
                "Non-destructive upgrade notice banner preserving all local chats, providers, and teams.",
            ),
            highlightsId = listOf(
                "Pengecekan pembaruan GitHub Releases lewat HTTPS dan unduhan aman via browser.",
                "Kartu verifikasi sidik jari SHA-256 dan workflow GitHub Actions dengan kunci terpin.",
                "Banner notifikasi naik versi tanpa menghapus chat, provider, maupun tim lokal.",
            ),
        ),
        AppChangelogEntry(
            versionName = "1.3.0",
            versionCode = 3,
            dateLabel = "2026-12-18",
            highlightsEn = listOf(
                "Multi-Agent Teams with Pipeline, Roundtable, and Coordinator collaboration modes.",
                "1-tap team presets, live streaming team room, and Continue in Chat export.",
            ),
            highlightsId = listOf(
                "Tim Multi-Agent dengan mode Pipeline, Roundtable, dan Coordinator.",
                "Preset tim 1-klik, ruang eksekusi streaming langsung, dan tombol Lanjut di Chat.",
            ),
        ),
        AppChangelogEntry(
            versionName = "1.2.0",
            versionCode = 2,
            dateLabel = "2026-12-17",
            highlightsEn = listOf(
                "Chat branching (edit & regenerate), global message search, and Markdown export.",
                "Slash (/) Prompt Library, voice dictation, TTS read-aloud, and Analytics dashboard.",
                "1-tap presets including 100milionseek, DeepSeek, Qwen, Together, and Fireworks.",
            ),
            highlightsId = listOf(
                "Percabangan chat (edit & buat ulang), pencarian pesan global, dan ekspor Markdown.",
                "Pustaka Prompt (/), dikte suara, pembacaan teks (TTS), dan dasbor Analitik.",
                "Preset provider 1-klik termasuk 100milionseek, DeepSeek, Qwen, Together, dan Fireworks.",
            ),
        ),
        AppChangelogEntry(
            versionName = "1.0.0",
            versionCode = 1,
            dateLabel = "2026-12-15",
            highlightsEn = listOf(
                "Initial local-first AI workspace with BYOK Android Keystore vault, RAG Knowledge Bases, Agents, Tools/MCP, and Workflows.",
            ),
            highlightsId = listOf(
                "Rilis perdana ruang kerja AI lokal-utama dengan brankas BYOK Android Keystore, RAG, Agent, Tools/MCP, dan Workflow.",
            ),
        ),
    )

    val latest: AppChangelogEntry get() = entries.first()

    fun forVersion(versionName: String): AppChangelogEntry? =
        entries.firstOrNull { it.versionName == versionName }
}

object UpdateThrottleTracker {
    const val KEY_LAST_AUTO_CHECK_MS = "last_auto_update_check_ms"
    const val KEY_LAST_POPUP_AT_MS = "last_update_popup_at_ms"
    const val KEY_SUPPRESSED_UPDATE_DATE = "update_popup_suppressed_date"
    const val KEY_LAST_NOTIFIED_RELEASE_TAG = "last_notified_release_tag"
    const val KEY_FEATURE_TOUR_COMPLETED = "feature_tour_completed"

    fun currentLocalDateString(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    ): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = timeZone
        return sdf.format(java.util.Date(nowMs))
    }

    fun shouldRunAutoCheck(
        privacyMode: String,
        @Suppress("UNUSED_PARAMETER") lastAutoCheckMs: Long? = null,
        @Suppress("UNUSED_PARAMETER") nowMs: Long = System.currentTimeMillis(),
    ): Boolean = privacyMode != "LOCAL_ONLY"

    fun shouldShowDailyUpdatePopup(
        suppressedDate: String?,
        todayDate: String,
        hasNewRemoteRelease: Boolean,
        justUpgradedLocally: Boolean,
    ): Boolean {
        if (!hasNewRemoteRelease && !justUpgradedLocally) return false
        return suppressedDate != todayDate
    }

    fun shouldSendUpdateNotification(
        lastNotifiedTag: String?,
        candidateTag: String,
    ): Boolean {
        val cleanTag = candidateTag.trim()
        return cleanTag.isNotEmpty() && lastNotifiedTag != cleanTag
    }
}

data class ExternalFolderStat(
    val name: String,
    val descriptionEn: String,
    val descriptionId: String,
    val absolutePath: String,
    val fileCount: Int,
    val totalBytes: Long,
)

data class ExternalStorageSnapshot(
    val rootPath: String,
    val available: Boolean,
    val folders: List<ExternalFolderStat>,
) {
    val totalFiles: Int get() = folders.sumOf { it.fileCount }
    val totalBytes: Long get() = folders.sumOf { it.totalBytes }
}

object AppExternalStorageHelper {
    private val folderSpecs = listOf(
        Triple("backups", "Encrypted & plain workspace backup archives", "Arsip cadangan ruang kerja (biasa & terenkripsi)"),
        Triple("exports", "Exported Markdown chats & team summaries", "Ekspor obrolan Markdown & ringkasan tim"),
        Triple("models_gguf", "Local GGUF model files (no storage permission needed)", "Berkas model GGUF lokal (tanpa izin penyimpanan)"),
        Triple("logs", "Redacted diagnostic snapshots", "Cuplikan log diagnostik tanpa rahasia"),
        Triple("updates", "Verified in-app APK update downloads", "Unduhan APK pembaruan terverifikasi di dalam aplikasi"),
    )

    fun ensureAndInspect(context: Context): ExternalStorageSnapshot {
        val baseDir = runCatching { context.getExternalFilesDir(null) }.getOrNull()
        if (baseDir == null) {
            return ExternalStorageSnapshot(
                rootPath = "Unavailable",
                available = false,
                folders = emptyList(),
            )
        }
        return inspectDirectory(baseDir)
    }

    internal fun inspectDirectory(baseDir: File): ExternalStorageSnapshot {
        if (!baseDir.exists()) runCatching { baseDir.mkdirs() }
        val stats = folderSpecs.map { (name, descEn, descId) ->
            val sub = File(baseDir, name)
            if (!sub.exists()) runCatching { sub.mkdirs() }
            val files = sub.listFiles()?.filter { it.isFile }.orEmpty()
            val bytes = files.sumOf { it.length() }
            ExternalFolderStat(
                name = name,
                descriptionEn = descEn,
                descriptionId = descId,
                absolutePath = sub.absolutePath,
                fileCount = files.size,
                totalBytes = bytes,
            )
        }
        return ExternalStorageSnapshot(
            rootPath = baseDir.absolutePath,
            available = true,
            folders = stats,
        )
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
