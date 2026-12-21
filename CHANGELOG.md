# NEURON Changelog

[![Latest Release](https://img.shields.io/badge/latest-v1.7.1%20(Build%2010)-0F766E?style=flat-square&logo=github)](https://github.com/wannsensei/neuron/releases/tag/v1.7.1)
[![Versioning](https://img.shields.io/badge/versioning-SemVer%202.0.0-1E293B?style=flat-square)](https://semver.org/)
[![Format](https://img.shields.io/badge/format-Keep%20a%20Changelog%201.1.0-2DD4BF?style=flat-square)](https://keepachangelog.com/en/1.1.0/)
[![Package](https://img.shields.io/badge/app--id-com.wannsensei.neuron-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/wannsensei/neuron/releases)

All notable changes to **NEURON** (`com.wannsensei.neuron`) are documented in this file.  
This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html) and [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and stays synchronized with `AppChangelogRegistry` and `.github/workflows/build-apk.yml`.

---

## Release Tags Index

| Tag | Build | Date | Highlights |
| --- | :---: | :---: | --- |
| [`v1.7.1`](#neuron-v171-build-10) | `10` | `2026-12-21` | `Full-Stack QA & Security Audit` · `Provider Reliability` · `Backup Parity` · `UI/UX Fixes` |
| [`v1.7.0`](#neuron-v170-build-9) | `9` | `2026-12-21` | `Thinking Trace` · `Code Playground (Artifacts)` · `Editorial Chat` · `Theme Studio` |
| [`v1.6.2`](#neuron-v162-build-8) | `8` | `2026-12-21` | `IME Fix` · `Voice & TTS Player` · `Model Picker` · `Spotlight Tour` |
| [`v1.6.1`](#neuron-v161-build-7) | `7` | `2026-12-20` | `Permanent App ID` · `Production R8 CI` · `MCP SSRF Hardening` · `OS Permissions` |
| [`v1.6.0`](#neuron-v160-build-6) | `6` | `2026-12-20` | `In-App APK Updater` · `ChatGPT Markdown Engine` · `Real Bold Fonts` |
| [`v1.5.0`](#neuron-v150-build-5) | `5` | `2026-12-20` | `Rich Markdown` · `5-Category Settings` · `EN/ID Switcher` · `7-Day Update Check` |
| [`v1.4.0`](#neuron-v140-build-4) | `4` | `2026-12-19` | `GitHub Releases Checker` · `SHA-256 Fingerprint Card` |
| [`v1.3.0`](#neuron-v130-build-3) | `3` | `2026-12-18` | `Multi-Agent Teams` (`Pipeline` / `Roundtable` / `Coordinator`) |
| [`v1.2.0`](#neuron-v120-build-2) | `2` | `2026-12-17` | `Chat Branching` · `Global Search` · `/Prompt Library` · `Analytics` |
| [`v1.0.0`](#neuron-v100-build-1) | `1` | `2026-12-15` | `Initial Release` · `BYOK Vault` · `RAG` · `Agents` · `Workflows` |

---

## NEURON v1.7.1 (Build 10)

**Release Date:** `2026-12-21` · **Tag:** [`v1.7.1`](https://github.com/wannsensei/neuron/releases/tag/v1.7.1) · **Tags:** `security` `fix` `perf` `rust`

### Fixed
- **Provider & Streaming Reliability:** Live-tested fixes across OpenAI-compatible relays (`100milionseek.top/v1` + chat endpoint discovery filter), Google Gemini (`thoughtsTokenCount` accounting + media-only model filtering), and Anthropic (turn role merging, unified `AIProvider.cancel`, and HTTP-200 error payload detection).
- **Workflows, Backup & Chat State:** Eliminated non-stream workflow timeouts, fixed complete backup/restore parity (including thinking parts & workflow steps) with orphan FK protection, prevented double-tap duplicate sends, and added `onNewIntent` + PDF/`text/*` share handling.

### Security
- **Backup & Transport Hardening:** Excluded vault/backups/documents/databases from Android cloud backup & device transfer, hardened WebView Code Playground subresource filtering against internal/HTTP hosts, redacted extended API key prefixes (`hms-`, `AQ.`, `gsk_`, `xai-`, `or-`, `sk-proj-`) across logs & Cloud TTS, and blocked Sync path traversal & redirects.
- **Bounded Parsing:** Capped DOCX XML decompression (zip-bomb guard), bounded provider & sync responses (`4–16 MiB`), and streamed URI attachments/documents within strict memory bounds before allocation.

### Improved
- **Real-Time Updates & Notifications:** Always checks GitHub Releases on launch (respecting `LOCAL_ONLY`) plus 12-hour `WorkManager` background notifications, while re-showing the in-app update dialog on restart until muted via **"Don't show me today"** / **"Jangan tampilkan hari ini"**.
- **Hybrid Rust Core (`neuron_core`):** Introduced native Rust compute crate (`math`, `rag`, `redactor`, `tool`) compiled via CI `cargo-ndk` into `jniLibs` with automatic Kotlin fallback, alongside atomic `FileVectorStore` locking, bounded arithmetic parser depth, 65ms throttled SQLite writes, JNI UTF-8/temperature sampling, and `48dp` touch targets.

<details>
<summary>View more details</summary>

- **Providers (`ProviderAdapters.kt`, `DomainContracts.kt`):** Updated `100milionseek` preset URL to `https://100milionseek.top/v1`; filtered non-`/chat/completions` models in discovery; added unified `AIProvider.cancel(requestId)` across OpenAI, Gemini, and Anthropic; summed Gemini `thoughtsTokenCount + candidatesTokenCount`; enforced `8 MiB` bounded reads.
- **Hybrid Rust Core (`rust/neuron_core/`, `NeuronRustBridge.kt`, `build-apk.yml`):** Implemented JNI FFI bindings with `catch_unwind` safety for cosine similarity, DOCX XML cleanup, RAG chunking, secret redaction, and safe arithmetic parsing, built for `arm64-v8a`, `armeabi-v7a`, and `x86_64` in GitHub Actions with seamless JVM fallback.
- **Real-Time Update Listener (`AppInfoAndLifecycle.kt`, `NeuronWorkers.kt`, `AppUpdateSection.kt`, `NeuronViewModel.kt`):** Replaced the 7-day throttle with per-launch checking + `AppUpdateCheckWorker` (`neuron_app_updates` OS notifications) + calendar-day mute (`KEY_SUPPRESSED_UPDATE_DATE`).
- **Engines & App Security (`WorkflowAndBackupEngine.kt`, `RagEngine.kt`, `ToolEngine.kt`, `SyncAdapters.kt`, `SecretRedactor.kt`, `data_extraction_rules.xml`, `backup_rules.xml`, `NeuronPlaygroundSheet.kt`, `neuron_llama_jni.cpp`):** Streaming workflows, full backup/restore parity, atomic `FileVectorStore`, DOCX `8 MiB` cap, `SyncSafetyHelper` SSRF/redirect/traversal protection, locked backup XMLs, `WebView` subresource isolation, `48dp` touch targets, and JNI UTF-8 streaming + temperature sampling.

</details>

---

## NEURON v1.7.0 (Build 9)

- **APK:** `NEURON-v1.7.0-build9-release.apk` (4,087,546 bytes)
- **Application ID:** `com.wannsensei.neuron`
- **Signing Certificate SHA-256 Fingerprint:** ``
- **Build Flags:** `debuggable=false`, R8 Minification & Resource Shrinking enabled (`1` DEX files)

### Changelog (English)
- Fixed blank COMPLETED replies when reasoning models spend tokens thinking—now captures reasoning_content, reasoning, <think> tags, Gemini thought parts, and Anthropic thinking blocks with clear diagnostics if content is empty.
- Added real-time ChatGPT/Claude-style Thinking trace card with live elapsed timer and collapsible accordion persisted locally in chat history.

### Breaking Migration Note (`v1.6.0` → `v1.6.1+`)
- Starting in `v1.6.1`, NEURON uses the permanent application ID `com.wannsensei.neuron` (replacing `com.aistudio.neuron.k7x2qp`).
- Before uninstalling older preview builds, export a backup via **Settings → Backup & Restore → Create Backup**, then restore it into `com.wannsensei.neuron` and re-enter BYOK API keys.

### Security & Verification
- Always confirm the installed APK **Signing Certificate SHA-256 Fingerprint** in **Settings → About NEURON** equals ``.
- Keystore files and signing passwords are stored strictly in private CI/CD secrets and never exposed in releases.
## NEURON v1.6.2 (Build 8)

**Release Date:** `2026-12-21` · **Tag:** [`v1.6.2`](https://github.com/wannsensei/neuron/releases/tag/v1.6.2) · **Tags:** `fix` `ux` `voice` `tts`

### Added
- Prominent **New Chat FAB** and searchable, provider-grouped **Model Picker** bottom sheet directly inside the chat header.
- Upgraded Voice Input & Read-Aloud: live inline `SpeechRecognizer` waveform plus ChatGPT-style floating TTS player bar (`0.8x–1.5x`), Auto-Read, Local TTS, and optional Cloud OpenAI Voice (BYOK).
- Redesigned Providers Quick Add (Preset vs Custom Endpoint), optional permissions step in onboarding, and interactive **Spotlight** coach-mark tour.

### Fixed
- Fixed Workflows tab force-close when switching app language (preserved `ActivityResultRegistryOwner` across localized `ContextWrapper`).
- Fixed soft keyboard (IME) covering the chat input bar.

---

## NEURON v1.6.1 (Build 7)

**Release Date:** `2026-12-20` · **Tag:** [`v1.6.1`](https://github.com/wannsensei/neuron/releases/tag/v1.6.1) · **Tags:** `breaking` `security` `ci`

### Breaking Migration Note (`v1.6.0` → `v1.6.1+`)
- Finalized permanent application ID **`com.wannsensei.neuron`** (replacing preview ID `com.aistudio.neuron.k7x2qp`).
- Export a backup via **Settings → Backup & Restore → Create Backup** before switching, then restore into `com.wannsensei.neuron` and re-enter BYOK API keys.

### Added & Hardened
- Production CI Release Lane (`debuggable=false`, R8 minification & resource shrinking); Debug builds never publish as production releases.
- Hardened MCP & URL security (blocks redirects to internal IPs, validates DNS for loopback/private/link-local/CGNAT, caps response size, enforces timeouts).
- Native Android runtime permissions flow (`RECORD_AUDIO`, `POST_NOTIFICATIONS` on Android 13+) with rationale dialogs and official Android Photo Picker.
- Refined 3-node adaptive launcher icon and clearer Signing Certificate SHA-256 Fingerprint labels.

---

## NEURON v1.6.0 (Build 6)

**Release Date:** `2026-12-20` · **Tag:** [`v1.6.0`](https://github.com/wannsensei/neuron/releases/tag/v1.6.0) · **Tags:** `feat` `updater` `markdown`

- Direct in-app APK updater downloading GitHub Releases with progress, file size & Signing Certificate SHA-256 verification, and Android Package Installer launch.
- ChatGPT-grade recursive inline Markdown parser supporting links inside bold (`**[link](url)**`), bare HTTPS auto-links, nested lists, and task checkboxes.
- Real Bold typography across chat headings and bold spans.
- Automated GitHub Actions CI workflow with Release Notes changelog extraction.

---

## NEURON v1.5.0 (Build 5)

**Release Date:** `2026-12-20` · **Tag:** [`v1.5.0`](https://github.com/wannsensei/neuron/releases/tag/v1.5.0) · **Tags:** `feat` `i18n` `settings`

- Rich Markdown rendering in chat (bold, italic, inline code, headings, lists, blockquotes, dividers, safe HTTPS links, scrollable tables).
- Settings reorganized into 5 clean categories with dedicated About, Updates & Changelog, Licenses, Privacy Policy, and FAQ & Help screens.
- Instant in-app language switcher (`SYSTEM`, `Bahasa Indonesia`, `English`).
- Automatic update & changelog check throttled to max 1x every 7 days.
- Zero-permission external storage folders under `Android/data/com.wannsensei.neuron/files/`.
- Skippable first-time setup checklist and replayable 5-card feature tour.

---

## NEURON v1.4.0 (Build 4)

**Release Date:** `2026-12-19` · **Tag:** [`v1.4.0`](https://github.com/wannsensei/neuron/releases/tag/v1.4.0) · **Tags:** `feat` `security`

- GitHub Releases HTTPS update checker with safe browser download.
- SHA-256 signing fingerprint verification card and GitHub Actions pinned keystore CI.
- Non-destructive upgrade notice banner preserving all local chats, providers, and teams.

---

## NEURON v1.3.0 (Build 3)

**Release Date:** `2026-12-18` · **Tag:** [`v1.3.0`](https://github.com/wannsensei/neuron/releases/tag/v1.3.0) · **Tags:** `feat` `agents`

- Multi-Agent Teams supporting **Pipeline**, **Roundtable**, and **Coordinator** collaboration modes.
- 1-tap team presets, live streaming team room, and **Continue in Chat** export.

---

## NEURON v1.2.0 (Build 2)

**Release Date:** `2026-12-17` · **Tag:** [`v1.2.0`](https://github.com/wannsensei/neuron/releases/tag/v1.2.0) · **Tags:** `feat` `chat`

- Chat branching (edit & regenerate), global message search, and Markdown export.
- Slash (`/`) Prompt Library, voice dictation, TTS read-aloud, and Analytics dashboard.
- 1-tap provider presets including 100milionseek, DeepSeek, Qwen, Together, and Fireworks.

---

## NEURON v1.0.0 (Build 1)

**Release Date:** `2026-12-15` · **Tag:** [`v1.0.0`](https://github.com/wannsensei/neuron/releases/tag/v1.0.0) · **Tags:** `initial`

- Initial local-first AI workspace with BYOK Android Keystore vault, RAG Knowledge Bases, custom Agents, Tools/MCP, and Workflows.

---

### Security & Verification
- Always confirm the installed APK **Signing Certificate SHA-256 Fingerprint** in **Settings → About NEURON** matches:
  `0B:2E:74:AC:78:4D:16:7D:70:41:17:02:CF:D4:B2:82:D0:61:DB:A4:1B:D3:92:25:E8:D5:BB:36:83:29:E4:A9`
- Keystore files and signing passwords are stored strictly in private CI/CD secrets and never exposed in releases.

[v1.7.0]: https://github.com/wannsensei/neuron/compare/v1.6.2...v1.7.0
[v1.6.2]: https://github.com/wannsensei/neuron/compare/v1.6.1...v1.6.2
[v1.6.1]: https://github.com/wannsensei/neuron/compare/v1.6.0...v1.6.1
[v1.6.0]: https://github.com/wannsensei/neuron/compare/v1.5.0...v1.6.0
[v1.5.0]: https://github.com/wannsensei/neuron/compare/v1.4.0...v1.5.0
[v1.4.0]: https://github.com/wannsensei/neuron/compare/v1.3.0...v1.4.0
[v1.3.0]: https://github.com/wannsensei/neuron/compare/v1.2.0...v1.3.0
[v1.2.0]: https://github.com/wannsensei/neuron/compare/v1.0.0...v1.2.0
[v1.0.0]: https://github.com/wannsensei/neuron/releases/tag/v1.0.0
