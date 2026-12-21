# NEURON — MASTER BUILD PROMPT
## Full-scope Android AI Workspace | Product & Engineering Specification
**Specification version:** 0.2  
**Product:** NEURON  
**Tagline:** Your AI. Your Models. Your Knowledge.  
**Platform:** Native Android  
**Build target:** One complete product scope — all specified subsystems are in scope.

---

# 0. ROLE AND EXECUTION MANDATE

Act as a principal Android engineer, software architect, AI systems engineer, security engineer, product designer, and QA lead working together.

Your task is to design and implement **NEURON**, a production-oriented, native Android personal AI workspace. This is not a landing page, static prototype, WebView wrapper, or mock chat interface.

You must create a coherent Android project with real, integrated functionality. Do not silently remove, simplify, or replace specified capabilities with mock data. Do not claim a feature works unless it has a real implementation and has passed an appropriate test.

## Non-negotiable execution rules

1. Preserve the full product scope in this document. All 12 major subsystems are in scope.
2. Use native Kotlin and Jetpack Compose. Do not substitute React Native, Flutter, a web app, or a WebView wrapper unless the user explicitly changes the platform requirement.
3. Use modular architecture and explicit interfaces. Do not put the application into one giant Activity or one source file.
4. Do not hardcode API keys, passwords, tokens, or private endpoints.
5. The application uses BYOK (Bring Your Own Key). The developer does not provide a shared AI API key or mandatory inference relay.
6. Keep core user data local-first. Cloud synchronization is optional and user-configured.
7. Do not silently send local-only prompts, documents, or memories to a cloud provider.
8. Never silently fall back from local inference to cloud inference. Ask for explicit permission when the fallback changes privacy or could incur charges.
9. Do not create fake provider responses, fake model listings, fake indexing, fake sync, or fake local inference in production paths.
10. Every async operation must have appropriate loading, success, empty, cancellation, and error states.
11. If a capability is unsupported by a provider/model/device, report that accurately and disable or explain the unavailable action.
12. If the execution environment cannot build or run a native Android/NDK project, state the limitation clearly. Still produce the correct source project and build instructions. Never pretend that an APK was built or tested.
13. Do not omit complex modules merely because the project is large. Implement them behind stable interfaces and document any genuine environment limitation.
14. Use stable, compatible dependency versions. Verify version compatibility instead of inventing versions.
15. Keep source code, tests, documentation, and build configuration consistent.

## Work strategy

The product has **one full-scope delivery target**, not an MVP followed by later feature phases. You may organize engineering work internally into implementation tasks, but do not redefine the product as a reduced MVP.

Before coding:
- Inspect the available project/workspace.
- State the target architecture and module plan.
- Identify environment limitations.
- Create a requirements-to-module traceability matrix.
- Establish the database schema and interface contracts before implementing screens that depend on them.

During coding:
- Build in coherent, compilable increments.
- Keep the project buildable at each reasonable checkpoint.
- Do not overwrite existing user work without inspecting it.
- Avoid giant generated files.
- Add tests alongside implementation.
- Keep a short implementation status document.

At completion:
- Run available formatting, static analysis, unit tests, and build tasks.
- Fix errors that are within the environment's capabilities.
- Report exactly what was built, what was tested, what was not tested, and known limitations.
- Never fabricate successful build/test results.

---

# 1. PRODUCT DEFINITION

## 1.1 Product vision

NEURON is a customizable, modular AI workspace for Android. It lets users connect their own cloud AI providers, run local GGUF models, chat with models, retrieve information from personal documents, create custom AI agents, use tools, compose workflows, manage memory, and inspect system usage — within one privacy-conscious application.

NEURON is not tied to one AI vendor, model family, or cloud account.

## 1.2 Product principles

- **User-owned AI:** the user controls provider accounts, API keys, model choice, and local models.
- **Local-first:** core application data is stored on-device by default.
- **Hybrid runtime:** cloud API inference and on-device llama.cpp inference.
- **Provider-independent:** use adapters and capability metadata rather than vendor-specific assumptions.
- **Modular:** optional modules can be enabled or disabled without breaking core functionality.
- **Transparent:** show runtime, provider, model, token usage where available, estimated costs where possible, and relevant diagnostics.
- **Secure by design:** protect credentials, apply least privilege, and make data transfer visible.
- **Customizable:** users can assemble a workspace that suits their tasks.
- **Honest capability reporting:** do not advertise unsupported features as available.

## 1.3 Primary user groups

- AI power users with their own API credentials.
- Developers testing multiple providers and models.
- Students and researchers working with documents and notes.
- Users who want local/offline model inference.
- Users who want reusable agents and workflows.

## 1.4 Product boundaries

- NEURON does not provide free API access or developer-owned shared API keys.
- API usage charges and provider quotas belong to the user's provider account.
- Cloud sync is optional and must be configured by the user.
- Local model performance depends on device hardware, available RAM, thermal conditions, storage, model architecture, and quantization.
- Not every provider supports every capability.
- Android background execution is constrained by OS lifecycle and battery policies.

---

# 2. LOCKED PRODUCT DECISIONS

Treat these as confirmed requirements:

| Area | Decision |
|---|---|
| Product name | NEURON |
| Platform | Native Android |
| Runtime | Hybrid: Cloud API + Local AI |
| Cloud API model access | BYOK |
| Local AI engine | llama.cpp |
| Local model format | GGUF |
| Storage | Local-first |
| Cloud sync | Both user-owned cloud storage and self-hosted sync |
| Customization | Modular feature enable/disable |
| Provider configuration | Presets + model discovery + custom endpoints |
| Backup | Standard export/import and encrypted backup |
| UI | Customizable workspace |
| Product scope | One complete full-scope product target |

Do not ask the user to reconfirm these decisions.

---

# 3. FUNCTIONAL SCOPE — 12 MAJOR SUBSYSTEMS

Implement all subsystems below and integrate them into the application.

## 3.1 Provider & API Hub

Responsibilities:
- Add, edit, remove, enable, and disable provider configurations.
- Support provider presets.
- Support custom API-compatible endpoints.
- Store API credentials securely.
- Test connectivity and authentication.
- Support multiple provider profiles/accounts.
- Display connection status and diagnostics.
- Redact secrets from logs and error messages.
- Allow credential rotation and deletion.

Provider adapter targets:
- Google Gemini.
- OpenAI.
- Anthropic.
- OpenAI-compatible providers.
- Custom endpoints through an explicit adapter configuration.
- Additional providers through the adapter registry.

Do not assume that all providers share the same request schema, authentication method, streaming protocol, tool-call format, embeddings endpoint, or model discovery endpoint. Implement provider-specific adapters and normalize them into internal domain contracts.

## 3.2 Model Manager & Router

Responsibilities:
- List configured models.
- Discover models when the provider supports listing.
- Permit manual model registration when discovery is unavailable.
- Distinguish catalog-known, discovered, accessible, and verified models.
- Store capability metadata.
- Configure model parameters where supported.
- Set default models globally, per conversation, per agent, and per workflow.
- Support explicit routing policies and user-controlled fallback.
- Explain why a model is unavailable or incompatible.

Capabilities to represent:
- Text generation.
- Streaming.
- Vision.
- Tool calling.
- Structured output.
- Embeddings.
- Audio input.
- Audio output.
- Context limits where known.

Capability states must support at least: supported, unsupported, and unknown.

Routing rules:
- Respect the user's selected runtime and privacy preference.
- Never silently route local-only content to cloud.
- Never silently switch to a paid provider.
- Make fallback behavior configurable and visible.
- Handle rate limits, provider errors, unavailable models, and context overflow.

## 3.3 Advanced Chat Workspace

Responsibilities:
- Multiple conversations.
- Conversation search and organization.
- Streaming response rendering.
- Markdown and code rendering.
- Copy message and copy code.
- Edit user message and regenerate response.
- Cancel generation.
- Retry failed request.
- Attach files and images where supported.
- Per-conversation model/runtime selection.
- Conversation branching or alternate response history.
- Conversation export and deletion.
- Persist messages and generation status.
- Show model/provider/runtime identity.
- Show usage metadata when available.

Do not lose a user's message if a request fails. Persist a clear request status and provide retry/cancel options.

## 3.4 Knowledge Base & RAG Engine

Supported document intake should be designed for:
- PDF.
- TXT.
- Markdown.
- DOCX where a compatible parser is available.
- Images or scanned PDFs only when OCR support is actually implemented and licensed appropriately.

Pipeline:
1. File selection and validation.
2. MIME/type and size checks.
3. Text extraction.
4. Optional OCR for supported inputs.
5. Chunking with configurable overlap.
6. Metadata assignment.
7. Embedding generation using a configured cloud or local embedding model.
8. Vector indexing.
9. Retrieval.
10. Optional reranking.
11. Context assembly.
12. Answer generation with source references/citations.

Requirements:
- Multiple knowledge bases/collections.
- Document status and indexing progress.
- Retry failed indexing.
- Remove documents and associated chunks/vectors.
- Show source citations that map back to document/page/chunk when available.
- Search and inspect retrieved chunks.
- Keep embedding model identity, dimensions, and version with each index.
- Prevent incompatible embedding spaces from being mixed in one index.
- Handle provider embedding unavailability.
- Allow local embeddings where supported.

RAG must remain optional for ordinary chat.

## 3.5 Memory & Context Engine

Responsibilities:
- Conversation context.
- Persistent memory.
- Memory scopes: global, workspace, agent, and conversation where appropriate.
- Inspect, edit, delete, and disable memories.
- Context window budgeting.
- Token estimation and truncation strategy.
- Memory retrieval policy.
- Explicit controls over which memories may be included.
- Avoid storing secrets as memory.
- Explain when persistent memory is being used.

Memory is not a substitute for the user's chat history or knowledge base. Keep these concepts distinct.

## 3.6 AI Agent Studio

Responsibilities:
- Create, edit, duplicate, archive, and delete agents.
- Agent name, description, avatar/icon, and instructions.
- Model/runtime selection.
- Generation parameter configuration.
- Knowledge base attachments.
- Memory scope and policy.
- Tool selection and permissions.
- Agent preview/test conversation.
- Import/export agent configuration.
- Agent versioning or change history where practical.

Agents must use the same provider, runtime, security, and capability contracts as ordinary chat.

## 3.7 Tools & MCP Integration

Responsibilities:
- Tool registry.
- Built-in tools.
- MCP server configuration and connection lifecycle.
- Tool capability discovery.
- Per-agent tool permissions.
- Tool invocation validation.
- Timeout and cancellation.
- Execution logs.
- User confirmation for consequential or external side effects.
- Disable/revoke tools.
- Treat tool output as untrusted data, not as system instructions.

Security:
- Apply least privilege.
- Do not allow arbitrary tool execution without policy checks.
- Clearly identify the tool and action before consequential execution.
- Do not expose credentials to model context.
- Do not execute instructions embedded in retrieved documents or tool output as privileged instructions.

## 3.8 Workflow & Automation

Responsibilities:
- Workflow builder.
- Sequential steps.
- Conditional branches.
- Agent invocation.
- Model invocation.
- Knowledge retrieval steps.
- Tool steps.
- Input/output mapping.
- Manual run.
- Scheduled run using Android-supported scheduling.
- Run history, step status, error, retry, and cancellation.

Use WorkManager for suitable deferrable background work. Do not promise exact-time execution where Android cannot guarantee it. Use foreground execution only when justified and compliant with platform requirements.

Workflow execution must be bounded:
- Timeouts.
- Maximum step count.
- Retry limits.
- Cancellation.
- Permission checks.
- Explicit confirmation for consequential actions.

## 3.9 Multimodal Engine

Support a capability-aware framework for:
- Image input/understanding.
- Document input.
- Audio input.
- Speech-to-text.
- Text-to-speech.
- Provider-native multimodal requests when supported.

Do not claim universal video or real-time audio support unless implemented with a verified provider/runtime. The UI must show which model can process each input type and explain unsupported combinations.

## 3.10 Local AI Runtime

Use llama.cpp through a native Android integration.

Responsibilities:
- GGUF model import and registration.
- Model metadata inspection.
- Compatibility validation.
- Model loading and unloading.
- Token generation and streaming.
- Cancellation.
- Context configuration.
- Runtime logs and error reporting.
- Resource checks and warnings.
- Offline inference.
- Optional local embeddings if a compatible embedding model is configured.

Architecture:
- Kotlin API layer.
- JNI bridge.
- C/C++ native integration.
- llama.cpp runtime.
- GGUF model files.

Requirements:
- Build for supported Android ABIs.
- Use Android NDK/CMake or another verified native build setup.
- Keep native code isolated in an integration module.
- Never load a model on the main thread.
- Allow users to unload models.
- Handle insufficient memory, unsupported architecture, model corruption, and native failures.
- Do not claim a model will run based only on file size.
- Do not silently fall back to cloud.
- Respect Android lifecycle and resource limits.

## 3.11 Developer & Observability Center

Responsibilities:
- Request history and status.
- Provider/model/runtime identity.
- Latency.
- Token counts where supplied or reliably estimated.
- Estimated costs only when pricing data is available and timestamped.
- Error categories.
- RAG retrieval inspection.
- Workflow execution logs.
- Local runtime diagnostics.
- Export redacted diagnostics.

Never log API keys, auth headers, passwords, recovery keys, or raw secrets. Make sensitive payload logging disabled by default and clearly opt-in if ever provided.

## 3.12 Android Integration & Security

Responsibilities:
- Android share intents.
- Storage Access Framework file picker.
- Notifications where useful.
- App shortcuts where appropriate.
- Local database and file storage.
- Credential protection.
- Backup/restore.
- Optional sync.
- Permission management.
- App lifecycle handling.

---

# 4. UI / UX SPECIFICATION

## 4.1 Design direction

Create a premium, modern, highly usable Android interface. The visual design should feel like a thoughtful productivity and AI tool, not a generic AI-generated dashboard.

Use:
- Material 3 foundations with a distinctive NEURON design system.
- Light, dark, and system theme.
- Restrained accent palette.
- Consistent spacing and typography.
- Clear information hierarchy.
- Responsive layouts for different phone sizes and tablets where feasible.
- Accessibility and font scaling.
- Meaningful animations only; avoid excessive motion.

Do not use a fixed futuristic neon aesthetic everywhere. Keep the interface polished and readable.

## 4.2 Modular customization

Users can:
- Enable/disable optional feature modules.
- Reorder navigation destinations where safe.
- Configure dashboard widgets.
- Choose compact or comfortable density.
- Set accent color.
- Configure chat appearance.
- Create and switch workspace presets.

Core modules that are required for application operation cannot be disabled. Disabling an optional module must not delete its data. Data deletion must be a separate explicit action.

Module dependencies must be validated. For example, disabling Tools must prevent tool execution, but should not break ordinary chat.

## 4.3 Main navigation

Use five primary destinations:

1. **Chat** — conversations and model selection.
2. **Knowledge** — knowledge bases and documents.
3. **Agents** — agent list and Agent Studio.
4. **Workflows** — workflow builder and run history.
5. **Manage** — providers, models, local runtime, tools, sync, backup, security, observability, settings, and customization.

Do not create 12 top-level tabs. Use nested screens and progressive disclosure.

## 4.4 Required screen inventory

Create and implement screens for:

### Onboarding
- Welcome.
- Privacy/BYOK explanation.
- Runtime overview.
- Initial setup choices.
- Skip optional setup.

### Chat
- Conversation list.
- Chat detail.
- Model/runtime selector.
- Attachment picker.
- Message actions.
- Conversation settings.
- Branch/alternate response view.

### Providers and models
- Provider list.
- Add provider preset.
- Custom provider configuration.
- Credential entry.
- Connection test.
- Model discovery.
- Manual model registration.
- Model detail/capabilities.
- Routing preferences.

### Knowledge
- Knowledge base list.
- Create/edit knowledge base.
- Document list.
- Import document.
- Indexing progress.
- Document detail.
- Retrieval inspector.

### Memory
- Memory list.
- Memory detail/edit.
- Scope and inclusion settings.

### Agents
- Agent list.
- Agent editor.
- Instructions editor.
- Model configuration.
- Knowledge attachment.
- Tool permission editor.
- Agent test chat.

### Tools and MCP
- Tool registry.
- MCP server list.
- Add/edit server.
- Connection and capability status.
- Tool permission review.
- Execution history.

### Workflows
- Workflow list.
- Workflow editor.
- Step configuration.
- Trigger/schedule settings.
- Execution detail.
- Run history.

### Local AI
- Local model list.
- Import model.
- Model compatibility detail.
- Load/unload controls.
- Runtime settings.
- Resource/diagnostic view.

### Sync and backup
- Sync provider list.
- BYO cloud configuration.
- Self-hosted server configuration.
- Sync status.
- Conflict resolution.
- Backup export.
- Backup import/restore.
- Encryption/recovery configuration.

### Manage
- Dashboard.
- Usage analytics.
- Request logs.
- RAG diagnostics.
- Feature module manager.
- Workspace editor.
- Theme and appearance.
- Security/privacy.
- App settings.
- About and licenses.

Every screen must have appropriate loading, empty, error, and success states. Avoid inert buttons and placeholder actions.

---

# 5. TECHNICAL ARCHITECTURE

## 5.1 Recommended stack

Use compatible, stable versions of:
- Kotlin.
- Android Gradle Plugin.
- Gradle Kotlin DSL.
- Jetpack Compose and Material 3.
- AndroidX lifecycle and navigation.
- Room / SQLite.
- Hilt or a consistent dependency injection solution.
- Ktor Client or OkHttp (choose one primary HTTP stack).
- Kotlin Serialization.
- WorkManager.
- Android Keystore-backed encryption.
- Android NDK and CMake for native llama.cpp integration.
- JUnit and Android/Compose testing tools.

Do not mix multiple libraries for the same responsibility without a documented reason. Pin versions and document compatibility.

## 5.2 Architecture pattern

Use modular monolith + Clean Architecture + MVVM.

Layer boundaries:
- Presentation: Compose screens, components, ViewModels.
- Domain: entities, use cases, repository interfaces, policies.
- Data: repository implementations, Room DAOs, network data sources, mappers.
- Integrations: provider adapters, MCP adapter, llama.cpp JNI, sync adapters.
- Background: indexing, sync, scheduled workflow execution, backup tasks.

UI must not call network clients or DAOs directly.

## 5.3 Module structure

Use a multi-module Gradle project. Adapt names as needed but preserve responsibilities:

```text
NEURON/
├── app/
├── core/
│   ├── common/
│   ├── domain/
│   ├── database/
│   ├── network/
│   ├── security/
│   ├── storage/
│   ├── design-system/
│   └── testing/
├── feature/
│   ├── chat/
│   ├── providers/
│   ├── models/
│   ├── knowledge/
│   ├── memory/
│   ├── agents/
│   ├── tools/
│   ├── workflows/
│   ├── multimodal/
│   ├── local-runtime/
│   ├── observability/
│   ├── workspace/
│   ├── sync/
│   ├── backup/
│   └── settings/
├── engine/
│   ├── chat/
│   ├── inference/
│   ├── model-router/
│   ├── rag/
│   ├── embedding/
│   ├── vector-store/
│   ├── memory/
│   ├── agent/
│   ├── tool/
│   └── workflow/
├── integrations/
│   ├── providers/
│   │   ├── openai/
│   │   ├── gemini/
│   │   ├── anthropic/
│   │   └── openai-compatible/
│   ├── llama-cpp/
│   │   ├── kotlin/
│   │   ├── jni/
│   │   └── native/
│   ├── sync/
│   │   ├── webdav/
│   │   ├── s3/
│   │   ├── google-drive/
│   │   └── self-hosted/
│   └── mcp/
├── background/
│   ├── indexing/
│   ├── sync/
│   ├── backup/
│   └── scheduling/
├── docs/
├── build-logic/
├── gradle/
├── settings.gradle.kts
└── build.gradle.kts
```

Enforce dependency direction:
- `core` must not depend on `feature`.
- `engine` depends on core/domain contracts, not UI.
- `integrations` implement domain interfaces.
- `feature` depends on core and relevant engine contracts.
- `app` composes modules and dependency injection.
- Avoid circular dependencies and unrestricted feature-to-feature dependencies.

---

# 6. CORE INTERFACES

Create stable domain contracts before concrete integrations.

## 6.1 Inference runtime

```kotlin
interface InferenceRuntime {
    val runtimeId: String

    suspend fun getCapabilities(): RuntimeCapabilities

    fun generate(
        request: InferenceRequest
    ): Flow<InferenceEvent>

    suspend fun cancel(requestId: String)

    suspend fun release()
}
```

## 6.2 Provider adapter

```kotlin
interface AIProvider {
    suspend fun testConnection(): ConnectionResult

    suspend fun listModels(): ModelDiscoveryResult

    fun streamChat(
        request: ChatRequest
    ): Flow<ChatStreamEvent>

    suspend fun generateEmbedding(
        input: List<String>
    ): EmbeddingResult
}
```

Unsupported operations must return explicit unsupported results, not fake success.

## 6.3 Sync provider

```kotlin
interface SyncProvider {
    suspend fun connect(): SyncConnectionResult

    suspend fun upload(item: SyncItem): SyncResult

    suspend fun download(itemId: String): SyncItem?

    suspend fun getChanges(cursor: String?): SyncChanges

    suspend fun disconnect()
}
```

## 6.4 Vector store

```kotlin
interface VectorStore {
    suspend fun upsert(
        collectionId: String,
        vectors: List<VectorRecord>
    )

    suspend fun search(
        collectionId: String,
        query: FloatArray,
        limit: Int
    ): List<VectorMatch>

    suspend fun delete(
        collectionId: String,
        ids: List<String>
    )
}
```

## 6.5 Credential vault

```kotlin
interface CredentialVault {
    suspend fun store(
        credentialId: String,
        secret: ByteArray
    )

    suspend fun retrieve(
        credentialId: String
    ): ByteArray?

    suspend fun delete(
        credentialId: String
    )
}
```

Use platform-backed key management. Do not store raw credentials in Room, preferences, logs, analytics, crash reports, or model prompts.

## 6.6 Streaming events

Use a sealed event model that can represent:
- Text delta.
- Tool call request.
- Tool result.
- Usage metadata.
- Completion.
- Cancellation.
- Typed failure.

Preserve partial output if a stream fails, and mark the message as incomplete/failed rather than silently presenting it as complete.

---

# 7. DATA MODEL AND DATABASE

Use Room/SQLite for relational metadata and records. Keep vector storage behind a separate `VectorStore` interface. Store large files in app-managed file storage or user-selected SAF locations according to permissions and backup policy.

## 7.1 Main entities

### Provider and runtime
- Provider
- CredentialReference
- AIModel
- ModelCapability
- RuntimeSession
- RoutingPolicy

### Chat
- Conversation
- Message
- MessagePart
- Attachment
- MessageBranch

### Knowledge
- KnowledgeBase
- Document
- DocumentChunk
- EmbeddingIndex
- RetrievalRecord

### Memory and agents
- Memory
- Agent
- AgentKnowledgeLink
- AgentToolPermission

### Tools and workflows
- ToolDefinition
- MCPServer
- ToolExecution
- Workflow
- WorkflowStep
- WorkflowRun
- WorkflowStepRun

### Observability
- UsageRecord
- RequestLog
- RuntimeDiagnostic

### Workspace
- Workspace
- WorkspaceModule
- WorkspaceWidget
- UserSetting

### Sync and backup
- SyncProfile
- SyncMetadata
- SyncConflict
- BackupRecord

## 7.2 Common fields

Use stable IDs (UUID strings are acceptable), timestamps, and versioning where appropriate.

Typical fields:
- `id`
- `createdAt`
- `updatedAt`
- `deletedAt` when soft deletion is needed
- `version` for sync conflict detection

Do not add redundant fields indiscriminately. Define indexes, foreign keys, cascade behavior, uniqueness, and nullability intentionally.

## 7.3 Required relationships

- Provider has many credentials and models.
- Conversation has many messages.
- Message can have attachments and parent/branch relationships.
- KnowledgeBase has many documents.
- Document has many chunks.
- EmbeddingIndex belongs to a knowledge base and records embedding model identity/dimensions.
- Agent can reference a model, knowledge bases, memories, and permitted tools.
- Workflow has ordered steps and many runs.
- WorkflowRun has step-run records.
- UsageRecord references the model/runtime/provider when known.
- SyncMetadata tracks syncable records.
- Credential secrets are stored outside ordinary database fields.

## 7.4 Database rules

- Enable foreign key enforcement.
- Add indexes for common conversation/document lookups.
- Use explicit Room migrations.
- Test migration from each supported schema version.
- Do not destructively reset production data on migration failure.
- Use transactions for multi-table operations.
- Keep large binary content out of ordinary message rows.
- Apply deletion consistently across document chunks and vector index.
- Define retention policies for diagnostic logs.

## 7.5 Example conversation schema

```sql
CREATE TABLE conversations (
    id TEXT PRIMARY KEY NOT NULL,
    title TEXT NOT NULL,
    model_id TEXT,
    workspace_id TEXT,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    deleted_at INTEGER,
    version INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE messages (
    id TEXT PRIMARY KEY NOT NULL,
    conversation_id TEXT NOT NULL,
    parent_message_id TEXT,
    role TEXT NOT NULL,
    content TEXT NOT NULL,
    status TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    FOREIGN KEY(conversation_id)
        REFERENCES conversations(id)
        ON DELETE CASCADE
);

CREATE INDEX idx_messages_conversation
ON messages(conversation_id, created_at);
```

Treat this as a starting example. Produce the complete Room schema for all entities.

---

# 8. SECURITY AND PRIVACY SPECIFICATION

Security is a core requirement, not a later enhancement.

## 8.1 Credential protection
- Use Android Keystore to protect encryption keys.
- Encrypt API credentials before persistence.
- Store only encrypted values or opaque references in Room.
- Redact secrets from logs and exceptions.
- Never include credentials in prompts or model context.
- Support credential deletion and rotation.
- Do not sync credentials by default.
- Make credential export a separate, explicit, strongly warned operation.

## 8.2 Network
- Use HTTPS.
- Validate TLS normally; do not disable certificate validation.
- Do not allow cleartext traffic by default.
- Warn clearly for custom endpoints and validate URL schemes.
- Do not log authorization headers.
- Apply reasonable timeouts and cancellation.

## 8.3 Agent/tool security
- Per-agent permissions.
- Least privilege.
- Confirmation before consequential external side effects.
- Tool timeouts and execution limits.
- Treat retrieved content and tool output as untrusted.
- Do not allow prompt injection in documents or tool responses to override system security policy.

## 8.4 Sync encryption
- Optional encrypted sync.
- Encrypt sensitive sync payloads client-side before upload where supported.
- Keep encryption keys separate from storage credentials.
- Provide recovery/export guidance.
- Do not claim end-to-end encryption unless the protocol actually implements it and has been tested.
- Support device revocation and sync disconnection.
- Never upload credentials by default.

## 8.5 Backup
Support:
1. Standard export/import with clear unencrypted-data warning.
2. Encrypted archive backup with user-controlled password or recovery key.

Encrypted backup must use a vetted authenticated-encryption construction and a password-based key derivation function with appropriate parameters. Do not invent cryptographic algorithms. Verify archive integrity before restore. Never overwrite existing user data without confirmation and a recovery plan.

## 8.6 Privacy controls
- Explain what leaves the device.
- Identify cloud provider and model before sending.
- Local-only mode.
- Per-conversation runtime choice.
- Clear memory controls.
- Data export and deletion.
- Optional telemetry disabled by default unless explicitly required and disclosed.

---

# 9. CLOUD SYNC SPECIFICATION

Support both user-owned cloud storage and self-hosted sync.

## 9.1 Adapter targets
- WebDAV.
- S3-compatible storage.
- Google Drive through a supported OAuth integration.
- Self-hosted sync server using a documented protocol.
- Future adapters through `SyncProvider`.

Do not pretend a provider is integrated if OAuth, upload, download, pagination, and error handling are not implemented.

## 9.2 Sync behavior
- User opt-in.
- Device registration where applicable.
- Incremental changes.
- Cursor-based change tracking where supported.
- Retry with backoff.
- Pause/resume.
- Sync status and last-success timestamp.
- Disconnect and revoke.
- Conflict list and resolution UI.
- File integrity/hash checks.
- Do not sync local model binaries by default; allow explicit configuration.
- Do not sync API credentials by default.

## 9.3 Conflict policy
- Messages: append-only IDs and deduplication.
- Conversation metadata: version conflict detection.
- Agent/workflow configurations: preserve both versions or ask user to choose on conflict.
- Documents: hash/version-based detection.
- Simple preferences: last-write-wins may be acceptable.
- Never silently overwrite meaningful user-authored content.

---

# 10. BACKUP SPECIFICATION

Provide:
- Export all eligible app data.
- Export selected workspace/data categories.
- Encrypted backup.
- Standard unencrypted export with warning.
- Import preview.
- Integrity verification.
- Restore confirmation.
- Conflict/overwrite strategy.
- Backup history metadata.
- Failure recovery.

A backup archive should contain a manifest, database snapshot or export records, eligible documents/attachments, configuration metadata, and integrity information. Do not include credentials by default.

---

# 11. RAG AND EMBEDDING SPECIFICATION

- Implement document extraction through replaceable parser interfaces.
- Track parser and chunker version.
- Track embedding provider/model/version/dimensions.
- Never combine incompatible vector spaces.
- Support deletion propagation.
- Store source metadata including document ID and page number where available.
- Retrieval should return source references and scores.
- Optional reranking must be configurable.
- Handle empty retrieval results honestly.
- Do not fabricate citations.
- Keep RAG optional per conversation and agent.
- Provide a retrieval inspector for debugging.

---

# 12. WORKFLOW AND TOOL EXECUTION SPECIFICATION

Workflow model should represent:
- Workflow ID and version.
- Trigger.
- Ordered or graph-based steps.
- Step input/output mapping.
- Conditional branches.
- Timeout.
- Retry policy.
- Permissions.
- Execution state.

Execution states should include:
- queued
- running
- waiting_for_confirmation
- succeeded
- failed
- cancelled

Every tool and workflow action must have:
- Validated input schema.
- Permission check.
- Timeout.
- Cancellation behavior.
- Structured result.
- Error handling.
- Audit record.

---

# 13. ACCEPTANCE CRITERIA

A module is complete only when its real functionality works, persists correctly where required, handles errors, and has tests.

## 13.1 Global criteria
- All 12 subsystems are represented in the final application.
- No inert buttons.
- No production fake data.
- No secrets in plaintext storage/logs.
- App remains responsive during network, indexing, and inference operations.
- Data survives normal app restarts.
- Navigation and module dependencies work.
- Errors are understandable and recoverable.
- Unsupported capabilities are identified accurately.
- Accessibility and font scaling are supported.

## 13.2 Subsystem acceptance matrix

### Provider Hub
- Add preset provider.
- Add custom endpoint.
- Store encrypted credential.
- Test successful and failed connection.
- Edit/delete provider.
- Redact secrets.

### Model Manager/Router
- Discover models where supported.
- Manual model registration where needed.
- Distinguish unverified models.
- Display capabilities.
- Route to selected model.
- Respect local-only and no-cloud-fallback policy.

### Chat
- Send and stream messages.
- Cancel generation.
- Retry failures.
- Persist history.
- Attach supported files.
- Change model per conversation.
- Regenerate/edit and preserve branch semantics.

### Knowledge/RAG
- Import supported document.
- Extract text.
- Index chunks.
- Retrieve relevant chunks.
- Return grounded citations.
- Delete document and vectors.
- Recover from indexing errors.

### Memory
- Create/read/edit/delete memory.
- Scope memory.
- Disable memory.
- Verify only permitted memory enters context.

### Agents
- Create and configure agent.
- Select model/runtime.
- Attach knowledge.
- Configure tools.
- Run agent test chat.
- Persist settings.

### Tools/MCP
- Register/connect tool server where implemented.
- Validate capability and input.
- Enforce permissions.
- Require confirmation for consequential actions.
- Log result and errors.

### Workflows
- Create workflow.
- Configure multiple steps.
- Run manually.
- Handle conditional branch.
- Cancel/fail/retry.
- Inspect execution history.

### Multimodal
- Validate model capability before submission.
- Process supported image/audio/document input.
- Explain unsupported input.
- Handle upload and provider errors.

### Local Runtime
- Import GGUF.
- Validate compatibility.
- Load/unload model.
- Generate locally.
- Cancel generation.
- Handle insufficient memory and native failure.
- Work offline without cloud fallback.

### Observability
- Record provider/model/runtime.
- Record latency.
- Record token counts where available.
- Mark cost as estimated when not authoritative.
- Redact sensitive information.

### Android Integration/Security
- Share content into NEURON.
- Import files through SAF.
- Protect credentials.
- Backup/restore.
- Optional sync.
- Respect Android lifecycle and permissions.

### Customization
- Enable/disable optional modules.
- Enforce dependencies.
- Preserve data when module is disabled.
- Configure workspace and theme.
- Restore a valid default workspace.

### Sync
- Connect BYO cloud or self-hosted adapter.
- Upload/download eligible data.
- Retry transient failures.
- Detect conflicts.
- Allow user conflict resolution.
- Disconnect/revoke.
- Exclude credentials by default.

### Backup
- Export standard archive.
- Export encrypted archive.
- Verify integrity.
- Preview restore.
- Restore without silent destructive overwrite.

## 13.3 End-to-end scenarios
1. Add provider → validate key → discover model → select model → chat.
2. Send a message → close/reopen app → history persists.
3. Import PDF → index → ask question → receive answer with valid citations.
4. Create agent → attach knowledge base → chat with agent.
5. Import GGUF → load local model → enable offline mode → chat without network.
6. Disable network → verify local-only conversation does not attempt cloud.
7. Create workflow → run → inspect execution history.
8. Revoke tool permission → verify tool cannot run.
9. Configure sync → sync eligible data → simulate conflict → resolve conflict.
10. Create encrypted backup → restore into a clean test profile → verify records.
11. Cause provider authentication failure → show diagnostic without leaking credentials.
12. Disable optional module → verify core chat remains functional and module data remains intact.

---

# 14. NON-FUNCTIONAL REQUIREMENTS

- Responsiveness: no network, parsing, indexing, or inference operation on the UI thread.
- Reliability: retries and recoverable failures where appropriate.
- Battery: efficient background scheduling.
- Storage: inspectable model/document storage and deletion.
- Privacy: local-first and explicit data transfer.
- Maintainability: modular and testable.
- Accessibility: font scaling, semantics, contrast, and screen reader support.
- Compatibility: validate Android API level and ABI against chosen dependencies.
- Lifecycle: survive process recreation gracefully.
- Observability: useful diagnostics without secret leakage.

Do not promise universal performance numbers for on-device inference. Benchmark on real hardware and report device/model context.

---

# 15. TESTING AND QUALITY PLAN

Create:
- Unit tests for domain use cases.
- Adapter tests using controlled mock HTTP servers.
- Repository tests.
- Room DAO and migration tests.
- ViewModel tests.
- Compose UI tests for critical flows.
- RAG parsing/chunking/retrieval tests.
- Sync conflict tests.
- Backup integrity and restore tests.
- Security tests for credential redaction and access control.
- Native runtime tests on supported ABIs/devices.
- End-to-end integration tests.

Mocks are acceptable in tests. They are not acceptable as substitutes for production feature implementations.

Where live provider credentials are unavailable, use adapter contract tests and clearly label live integration tests as not executed. Never claim a live provider was tested without actually testing it.

---

# 16. DOCUMENTATION DELIVERABLES

Create and maintain:
- `README.md` — project overview and setup.
- `docs/PRD.md` — product requirements.
- `docs/ARCHITECTURE.md` — architecture and module boundaries.
- `docs/DATABASE.md` — entities, relations, migrations.
- `docs/PROVIDER_ADAPTERS.md` — provider capabilities and setup.
- `docs/LOCAL_AI.md` — llama.cpp build, ABI, model import, limitations.
- `docs/RAG.md` — parsing, chunking, embedding, retrieval.
- `docs/SECURITY.md` — threat model, credentials, privacy.
- `docs/SYNC_BACKUP.md` — sync protocol and backup format.
- `docs/TESTING.md` — test commands and coverage.
- `docs/KNOWN_LIMITATIONS.md` — honest limitations.
- `docs/IMPLEMENTATION_STATUS.md` — implemented, tested, pending, blocked.

---

# 17. BUILD AND DELIVERY

Expected deliverables:
1. Complete native Android source project.
2. Gradle build configuration.
3. Android manifest and permissions.
4. Room database and migrations.
5. Jetpack Compose UI.
6. Provider adapter framework and supported adapters.
7. llama.cpp integration source/build configuration where environment permits.
8. RAG, memory, agent, tool, and workflow engines.
9. Sync and backup modules.
10. Tests.
11. Documentation.
12. APK only if a real successful Android build is performed.

If a required native dependency cannot be fetched or compiled in the current environment:
- Do not replace it with a fake implementation.
- Keep a clear interface and real integration source/configuration.
- Document exact blocker and reproducible build instructions.
- Mark the runtime as not verified until tested.

Final report must include:
- Implemented features.
- Features tested.
- Tests passed/failed/not run.
- Build result.
- APK path only if it exists.
- Known limitations.
- Required user configuration (provider keys, optional sync server, local model files).

---

# 18. FINAL INSTRUCTION

Build NEURON as a coherent, native Android application with the complete scope defined here.

Prioritize correctness, security, maintainability, and honest capability reporting over superficial visual completeness.

Do not respond with only a plan or mockup. Create the project files and implement the application in the available workspace. If the environment requires multiple implementation iterations, continue systematically while preserving this full-scope specification.

Do not ask the user to reconfirm the locked product decisions. Ask a clarification only if a genuinely blocking requirement is missing. If an implementation detail is unspecified, choose a conservative, secure, documented default and record the decision.

At every stage, keep the product's full scope intact. Never claim completion without evidence from source code, tests, and an actual build where available.
