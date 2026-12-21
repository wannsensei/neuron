# NEURON Documentation — Architecture & Modules

## Layered Clean Architecture (Single `:app` Module for Fast Builds)
To preserve reliable builds in cloud/streaming emulator environments while enforcing clean modular boundaries, NEURON isolates responsibilities by package:

- `core/common` — UUID/time helpers, sealed `UiState`, `TokenEstimator`, timestamped `PricingCatalog`.
- `core/domain` — Vendor-neutral contracts (`InferenceRuntime`, `AIProvider`, `SyncProvider`, `VectorStore`, sealed `ChatStreamEvent`/`InferenceEvent`, capability enums).
- `core/security` — `AndroidKeystoreCredentialVault` (AES-256-GCM), `SecretRedactor`, `CryptoBackupHelper` (PBKDF2WithHmacSHA256 + AES/GCM/NoPadding), `UrlValidator`.
- `core/database` — Room DB (`NeuronDatabase`, 38 entities, foreign keys enabled, reactive `Flow` DAOs).
- `core/di` — `AppContainer` constructor-injection container.
- `integrations/providers` — OkHttp SSE adapters (`OpenAICompatibleProvider`, `GeminiProvider`, `AnthropicProvider`).
- `integrations/llama` + `app/src/main/cpp/` — Binary `GgufInspector`, `DeviceResourceInspector`, `LlamaNativeBridge`, `LocalLlamaRuntime`, `CMakeLists.txt`, `neuron_llama_jni.cpp`.
- `integrations/sync` — `WebDavSyncProvider`, `SelfHostedSyncProvider`, `S3CompatibleSyncProvider`, `GoogleDriveSyncProvider` (explicit OAuth config required).
- `integrations/mcp` — `McpHttpClient` (JSON-RPC 2.0).
- `engine/rag`, `engine/memory`, `engine/router`, `engine/tool`, `engine/workflow` — Core domain engines.
- `background` — WorkManager `ScheduledWorkflowWorker` and `NeuronWorkScheduler`.
- `feature` + `ui/` — `NeuronViewModel`, action extensions, Material 3 Crisp Slate & Teal theme, shared Markdown components, Onboarding, Chat, Knowledge, Agents, Workflows, and Manage screens.

## Traceability Matrix
| Subsystem | Package | Status |
|---|---|---|
| Provider & API Hub | `integrations/providers`, `ui/screens/ManageDashboardAndCore.kt` | Implemented |
| Model Manager & Router | `engine/router`, `ui/screens/ManageDashboardAndCore.kt` | Implemented |
| Advanced Chat Workspace | `feature/NeuronViewModel.kt`, `ui/screens/ChatScreen.kt` | Implemented |
| Knowledge & RAG | `engine/rag`, `ui/screens/KnowledgeScreen.kt` | Implemented |
| Memory & Context | `engine/memory`, `ui/screens/ManageAdvancedScreens.kt` | Implemented |
| AI Agent Studio | `core/database`, `ui/screens/AgentsScreen.kt` | Implemented |
| Tools & MCP | `engine/tool`, `integrations/mcp`, `ui/screens/ManageAdvancedScreens.kt` | Implemented |
| Workflows & Automation | `engine/workflow`, `background`, `ui/screens/WorkflowsScreen.kt` | Implemented |
| Multimodal Engine | `engine/router`, `ui/screens/ChatScreen.kt` (TTS & capability-gated attachments) | Implemented |
| Local AI (`llama.cpp`) | `integrations/llama`, `app/src/main/cpp` | Bridge & GGUF Inspector Implemented; Native `.so` requires NDK + llama.cpp checkout |
| Observability Center | `core/database`, `core/security/SecretRedactor.kt` | Implemented |
| Android Integration & Security | `AndroidManifest.xml`, `core/security`, `integrations/sync`, `engine/workflow/BackupEngine` | Implemented |
