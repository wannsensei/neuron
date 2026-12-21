<div align="center">

<img src="docs/screenshots/neuron-hero-banner.jpg" alt="NEURON — Personal Local-First Android AI Workspace" width="100%" />

# NEURON

**Your AI. Your Models. Your Knowledge.**

[![Release](https://img.shields.io/badge/release-v1.7.0%20(Build%209)-0F766E?style=for-the-badge&logo=github)](https://github.com/wannsensei/neuron/releases/tag/v1.7.0)
[![Build Android APK](https://img.shields.io/github/actions/workflow/status/wannsensei/neuron/build-apk.yml?branch=main&style=for-the-badge&label=CI%20Build&logo=githubactions&logoColor=white)](https://github.com/wannsensei/neuron/actions/workflows/build-apk.yml)
[![Platform](https://img.shields.io/badge/Android-7.0%2B%20(API%2024%E2%80%9337)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#installation--updates)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#architecture--tech-stack)
[![Material 3](https://img.shields.io/badge/Design-Material%203-2DD4BF?style=for-the-badge&logo=materialdesign&logoColor=0B1115)](#screenshots--ui-preview)
[![Local-First](https://img.shields.io/badge/Privacy-Local--First%20%7C%20BYOK-1E293B?style=for-the-badge&logo=shield&logoColor=2DD4BF)](#security--verification)
[![Tests](https://img.shields.io/badge/Unit%20Tests-65%2F65%20Passing-16A34A?style=for-the-badge&logo=checkmarx&logoColor=white)](#testing--development)

[Download Latest APK](https://github.com/wannsensei/neuron/releases/latest) · [Changelog](CHANGELOG.md) · [Architecture](docs/ARCHITECTURE.md) · [Security](docs/SECURITY_AND_LIMITATIONS.md) · [Local AI (GGUF)](docs/LOCAL_AI.md)

</div>

---

## Overview

**NEURON** is a private, local-first Android AI workspace built with native **Kotlin**, **Jetpack Compose**, and **Material 3** — zero developer relay servers, zero ads, and zero bundled shared API keys.

- **Application ID:** `com.wannsensei.neuron`
- **Current Version:** `v1.7.0` (`versionCode = 9`)
- **Languages:** English & Bahasa Indonesia (instant in-app switcher)
- **Connect Everything:** Bring Your Own Key (BYOK) for OpenAI, Google Gemini, Anthropic, DeepSeek, Qwen, OpenRouter, or custom HTTPS OpenAI-compatible endpoints protected inside the **Android Keystore (AES-256-GCM)**.

---

## What's New in `v1.7.0` (Build 9)

- **Real-Time Thinking Trace (`ChatGPT` / `Claude` Style)** — Live collapsible `Thinking… → Thought for X.Xs` accordion capturing `reasoning_content`, `reasoning`, `<think>` tags across chunk boundaries, Gemini `thought` parts, and Anthropic `thinking` blocks. Fixes blank `COMPLETED` replies on reasoning models with clear diagnostics.
- **Interactive Code Playground (`Claude Artifacts` Style)** — Full-screen sandboxed `WebView` workspace right inside chat with **Preview** (HTML/CSS/JS/SVG/JSON/Markdown offline + optional CDN mode for Mermaid/React), editable **Code** tab (`Apply & Run`), live **Console** tab, **Mobile / Tablet / Full** viewport switcher, **Version history** (`v1`, `v2`, …), **SAF Save/Export**, and **Fix / Iterate in Chat**.
- **Smart Non-Fighting Streaming Scroll** — No more forced snapping back to the top during streaming; scroll freely up or down with a floating **Jump to latest ↓** pill.
- **Editorial Modern Chat UI** — Soft tinted user bubbles, clean reading surface, starter prompt cards on empty chat, enhanced code block cards (`Run`, `Wrap`, `Save`, `Copy`, line count), and rendered Markdown inside Updates release notes.
- **Appearance & Theme Studio** — Live mini-workspace preview card, **AMOLED True Black**, 8 curated accent presets, custom `#RRGGBB` hex color picker with WCAG contrast pairing, locally bundled Google Fonts (**Plus Jakarta Sans**, **Space Grotesk**, **Newsreader**, **JetBrains Mono**), font scale slider (`85%–130%`), corner radius styles, chat bubble styles, layout density, and 1-tap Reset.

---

## Screenshots & UI Preview

> *Preview visuals below are stylized UI concept renders illustrating NEURON v1.7.0 flows. Replace files under `docs/screenshots/` anytime with live device captures using the same filenames.*

| Code Playground & Theme Studio (`v1.7.0`) | Editorial Chat & Live Thinking Card (`v1.7.0`) |
| :---: | :---: |
| <img src="docs/screenshots/playground-theme-preview.jpg" alt="NEURON Code Playground and Theme Studio preview" width="520" /> | <img src="docs/screenshots/chat-thinking-preview.jpg" alt="NEURON Editorial Modern Chat with Thinking trace and runnable HTML card" width="240" /> |
| *Interactive WebView sandbox (Preview / Code / Console, Mobile / Tablet / Full) paired with Theme Studio (AMOLED, 8 swatches, custom hex, bundled fonts).* | *Collapsible `Thought for X.Xs` trace, clean code headers with 1-tap `Run`, soft Editorial bubbles, and non-fighting `Jump to latest` pill.* |

---

## Key Features & Subsystem Status

| Subsystem | Status | Highlights |
| --- | :---: | --- |
| **Provider & API Hub (BYOK)** | `Implemented` | OkHttp SSE adapters for OpenAI, Gemini, Anthropic, DeepSeek, Qwen, OpenRouter, and custom HTTPS endpoints; AES-256-GCM Android Keystore vault. |
| **Model Manager & Router** | `Implemented` | Searchable provider-grouped picker, discovery, default chat model pin, and strict `LOCAL_ONLY` privacy routing (zero silent cloud fallback). |
| **Editorial Chat & Thinking** | `Implemented` | Rich nested Markdown (`**[label](url)**`, tables, checklists, code blocks), live Thinking accordion, branching/regeneration, `/prompt` library, TTS player (`0.8x–1.5x`, Auto-Read, Local/Cloud BYOK), voice dictation. |
| **Code Playground (Artifacts)** | `Implemented` | Sandboxed `WebView` (`addJavascriptInterface` strictly disabled, `LOCAL_ONLY` network blocking), editable Code tab, Console capture, viewport switcher, version history, SAF export, Fix/Iterate in Chat. |
| **Knowledge Base & RAG** | `Implemented` | TXT, Markdown, DOCX, and text-layer PDF extraction, chunk overlap indexing, `FileVectorStore` mismatch guard, BM25-style lexical retrieval, and Retrieval Inspector. |
| **Memory, Agents & Teams** | `Implemented` | Scoped persistent memories, custom agents with least-privilege tool rules, plus **Pipeline / Roundtable / Coordinator** Multi-Agent Team rooms. |
| **Tools & MCP Client** | `Implemented` | Built-in calculator, clock, text stats, HTTPS GET, and JSON-RPC 2.0 MCP client with DNS/IP SSRF blocking, disabled redirects, bounded payloads, and secret redaction. |
| **Workflows & Automation** | `Implemented` | Multi-step automation (`TOOL`, `CONDITION`, `RAG_RETRIEVE`, `MODEL`, `AGENT`), WorkManager scheduling, and opt-in completion alerts. |
| **Backup, Sync & In-App Updater** | `Implemented` | Plain JSON & PBKDF2/AES-256-GCM `.nbak` backups, WebDAV/S3/self-hosted sync, and verified GitHub Release APK updater (`size`, `packageName`, `versionCode`, `SHA-256`). |
| **Appearance & Theme Studio** | `Implemented` | Live preview, `SYSTEM`/`LIGHT`/`DARK` + AMOLED True Black, 8 presets + custom hex, 4 bundled local TTF fonts, font scale, corners, bubble style, density, instant EN/ID switch. |
| **Local AI (`llama.cpp` / GGUF)** | `Partial` | **Active:** GGUF header/quantization parser (`GgufInspector`), RAM/ABI check, model registration. **Optional NDK:** `libneuron_llama.so` engine (see [`docs/LOCAL_AI.md`](docs/LOCAL_AI.md)). |

---

## Architecture & Tech Stack

- **UI Layer:** Jetpack Compose + Material 3 + Adaptive Window handling + IME-aware `Scaffold`
- **Typography:** Locally bundled TTF fonts (`Plus Jakarta Sans`, `Space Grotesk`, `Newsreader`, `JetBrains Mono`) — zero runtime font CDN calls
- **State & Concurrency:** MVVM (`ViewModel`, `StateFlow`, `collectAsStateWithLifecycle`) + Kotlin Coroutines & Flow
- **Storage:** Room Database (`version = 1`, zero-migration schema safety) + `Android/data/com.wannsensei.neuron/files/`
- **Networking & Background:** OkHttp SSE streaming + WorkManager workflows + SAF zero-permission exports

See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for full diagram and module details.

---

## Runtime Permissions & Privacy Model

NEURON requests **zero permissions on first launch** and **never declares `MANAGE_EXTERNAL_STORAGE` or broad media read permissions**.

| Capability | Permission | Behavior |
| --- | --- | --- |
| Photos & Images | *None* | Official Android Photo Picker (`PickVisualMedia.ImageOnly`) |
| Documents, Code Export & GGUF | *None* | Official Storage Access Framework (`OpenDocument` / `CreateDocument`) |
| Voice Dictation | `RECORD_AUDIO` | Rationale → OS prompt **only** when tapping Mic or enabling in Security & Privacy |
| Workflow Alerts (Android 13+) | `POST_NOTIFICATIONS` | Opt-in **only** when enabling background workflow notifications |
| In-App Release Updates | `REQUEST_INSTALL_PACKAGES` | Checked **only** when tapping **Install Now** on a verified GitHub Release APK |

---

## Security & Verification

- **Production Release Builds:** Compiled with `debuggable = false`, R8 minification & resource shrinking enabled (`app/proguard-rules.pro`).
- **Signing Certificate Continuity:** Before installing any update, confirm the **Signing Certificate SHA-256 Fingerprint** on the GitHub Release matches **Settings → About NEURON**:
  ```text
  0B:2E:74:AC:78:4D:16:7D:70:41:17:02:CF:D4:B2:82:D0:61:DB:A4:1B:D3:92:25:E8:D5:BB:36:83:29:E4:A9
  ```
- **Sandboxed Playground:** Zero `addJavascriptInterface` bridges, disabled file/content/mixed-content access, and strict `shouldInterceptRequest` network blocking when `LOCAL_ONLY` privacy mode is enabled.
- **Zero Hardcoded Secrets:** Keystore files and signing passwords live strictly in CI/CD repository secrets (`RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`).

---

## Installation & Updates

### Option 1 — Direct APK Download
1. Download the latest signed `NEURON-v*-release.apk` from [GitHub Releases](https://github.com/wannsensei/neuron/releases/latest).
2. Install on Android 7.0+ (API 24+).
3. Future updates can be checked, verified (`size` + `SHA-256`), and installed directly via **Settings → Updates & Changelog**.

### Upgrading from Preview Builds (`v1.6.0` → `v1.6.1+`) — Breaking Migration
Starting in `v1.6.1`, NEURON uses the permanent package ID **`com.wannsensei.neuron`** (replacing `com.aistudio.neuron.k7x2qp`). Android treats these as separate apps:
1. In `v1.6.0`, open **Settings → Backup & Restore → Create Backup**.
2. Install `v1.7.0` (`com.wannsensei.neuron`).
3. Open **Settings → Backup & Restore → Restore Backup** and choose your archive.
4. Re-enter your BYOK provider API keys in **Settings → Providers & API Hub**.

---

## Testing & Development

```bash
# Run full JVM + Robolectric unit test suite (65 tests)
./gradlew :app:testDebugUnitTest

# Build internal debug APK
./gradlew :app:assembleDebug
```

### Creating a Release Tag
Push a version tag matching `app/build.gradle.kts` (`versionName`) to trigger GitHub Actions Release publishing:

```bash
git add .
git commit -m "chore(release): prepare NEURON v1.7.0 (build 9)"
git tag -a v1.7.0 -m "NEURON v1.7.0 (Build 9) — Thinking Trace, Code Playground & Theme Studio"
git push origin main --tags
```

---

## License & Documentation

- [CHANGELOG.md](CHANGELOG.md) — Full version history & release tags (`v1.0.0` – `v1.7.0`)
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — App architecture, Room schema & layers
- [docs/SECURITY_AND_LIMITATIONS.md](docs/SECURITY_AND_LIMITATIONS.md) — Threat model & hardening details
- [docs/LOCAL_AI.md](docs/LOCAL_AI.md) — Optional `llama.cpp` / GGUF NDK build guide

<div align="center">
  <sub>Built with care for private, user-owned AI on Android · <b>com.wannsensei.neuron</b></sub>
</div>
