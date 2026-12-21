# NEURON — Security, Sync, RAG, Testing & Status Docs

## Security (`SECURITY.md` Summary)
- Credentials are encrypted with Android Keystore `AES/GCM/NoPadding` (256-bit) inside `filesDir/vault/`.
- Room stores only opaque `credentialRefId` strings and masked hints (`sk-...abcd`).
- `allowBackup="false"`, `backup_rules.xml`, and `data_extraction_rules.xml` exclude `vault/`, `sharedpref/`, and `database/`.
- `usesCleartextTraffic="false"`; `UrlValidator` enforces HTTPS (loopback allowed only when explicitly enabled for localhost tools like Ollama).
- `SecretRedactor` strips keys/tokens from logs, error messages, and exported diagnostics.
- Retrieved RAG chunks and tool outputs are framed explicitly as untrusted data.

## Sync & Backup Protocol
- **WebDAV**: Standard `PROPFIND`, `PUT`, `GET` over HTTPS.
- **Self-Hosted Sync Server**: `GET /v1/health`, `POST /v1/sync/push` (409 conflict detection), `GET /v1/sync/changes?cursor=...`.
- **S3-Compatible**: HTTPS `HEAD`/`PUT` compatible with pre-signed or bearer gateways (full AWS SigV4 requires a gateway or future signer module).
- **Google Drive**: Explicitly reports `Unsupported` until an OAuth 2.0 Android Client ID with `drive.appdata` scope is provisioned.
- **Backups**: Standard JSON (`NEURON_BACKUP_V1`, credentials excluded) or encrypted `NRNBK1` archive (`PBKDF2WithHmacSHA256`, 120,000 iterations, `AES/GCM/NoPadding`, SHA-256 checksum preview before non-destructive restore).

## Known Limitations
1. `libneuron_llama.so` is not pre-compiled in this cloud APK because upstream `llama.cpp` C++ sources must be checked out and built with NDK.
2. Live cloud API providers require the user's own API keys (no shared key bundled).
3. PDF text extraction supports uncompressed literal PDF text streams; Flate-compressed or scanned/OCR PDFs are reported honestly as unsupported without an OCR engine.
4. S3-compatible bucket listing and Google Drive OAuth require user-configured gateways/OAuth client IDs.
5. Room database starts at schema version 1 (`exportSchema = false` in this initial build); future schema changes must add explicit `Migration` objects.
