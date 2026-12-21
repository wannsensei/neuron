# NEURON Changelog

[![Latest Release](https://img.shields.io/badge/latest-v1.7.0%20(Build%209)-0F766E?style=flat-square&logo=github)](https://github.com/wannsensei/neuron/releases/tag/v1.7.0)
[![Versioning](https://img.shields.io/badge/versioning-SemVer%202.0.0-1E293B?style=flat-square)](https://semver.org/)
[![Format](https://img.shields.io/badge/format-Keep%20a%20Changelog%201.1.0-2DD4BF?style=flat-square)](https://keepachangelog.com/en/1.1.0/)
[![Package](https://img.shields.io/badge/app--id-com.wannsensei.neuron-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/wannsensei/neuron/releases)

All notable changes to **NEURON** (`com.wannsensei.neuron`) are documented in this file.  
This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html) and [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and stays synchronized with `AppChangelogRegistry` and `.github/workflows/build-apk.yml`.

---

## Release Tags Index

| Tag | Build | Date | Highlights |
| --- | :---: | :---: | --- |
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

## NEURON v1.7.0 (Build 9)

**Release Date:** `2026-12-21` · **Tag:** [`v1.7.0`](https://github.com/wannsensei/neuron/releases/tag/v1.7.0) · **Tags:** `feat` `fix` `ui` `playground` `theme`

### Added
- **Real-Time Thinking Trace (`ChatGPT` / `Claude` Style):** Collapsible reasoning card with live elapsed timer (`Thinking… 3.4s` → `Thought for 6.0s`) persisted inside chat history (`message_parts`).
- **Interactive Code Playground (`Claude Artifacts` Style):** Full-screen sandboxed `WebView` workspace with **Preview** (HTML/CSS/JS/SVG/JSON/Markdown offline + optional CDN mode for Mermaid/React), editable **Code** tab (`Apply & Run`), live **Console** tab, **Mobile / Tablet / Full** viewport switcher, **Version history** (`v1`, `v2`, …), **SAF Save/Export**, and **Fix / Iterate in Chat**.
- **Appearance & Theme Studio:** Live mini-workspace preview card, **AMOLED True Black**, 8 curated accent presets, custom `#RRGGBB` hex color picker with WCAG contrast pairing, locally bundled fonts (**Plus Jakarta Sans**, **Space Grotesk**, **Newsreader**, **JetBrains Mono**), font scale slider (`85%–130%`), corner radius styles, chat bubble styles, layout density, and 1-tap Reset.
- **Editorial Modern Chat Polish:** Starter prompt cards on empty chat, enhanced code block cards (`Run`, `Wrap`, `Save`, `Copy`, line count), and floating **Jump to latest ↓** pill.

### Fixed
- **Blank `COMPLETED` Replies on Reasoning Models:** Captures `reasoning_content`, `reasoning`, `<think>` / `<thinking>` / `<reasoning>` tags across chunk boundaries, Gemini `thought` parts, Anthropic `thinking` blocks, and array-of-parts content, with clear diagnostics if final content is empty.
- **Forced Auto-Scroll During Streaming:** Replaced aggressive per-token `animateScrollToItem` with non-fighting stick-to-bottom tracking and true bottom-offset scrolling.
- **Raw Markdown in Updates Card:** Release notes previews now render cleanly via `MarkdownMessageText`.
- **CI Test Stability:** Fixed `JobCancellationException` leak in `NeuronV150FeaturesTest` by clearing `ViewModelStore` before closing the Room database (**65/65 tests passing**).

### Pembaruan (Bahasa Indonesia)
- Memperbaiki balasan `COMPLETED` kosong pada model reasoning (misal DeepSeek) dengan kartu **Thinking** real-time ala ChatGPT & Claude.
- Menambahkan **Code Playground** interaktif ala Claude Artifacts di dalam obrolan (WebView terisolasi, tab Preview/Code/Console, Mobile/Tablet/Full, riwayat versi, simpan berkas SAF, Perbaiki/Lanjutkan di Chat).
- Memperbaiki auto-scroll yang memaksa saat streaming dengan tombol melayang **Ke terbaru ↓**.
- Tampilan chat **Editorial Modern**, perbaikan render Markdown catatan rilis, dan **Studio Tampilan & Tema** lengkap (pratinjau live, AMOLED, warna kustom, font lokal, ukuran teks, sudut, gaya gelembung).

---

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
