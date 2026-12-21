package com.example.integrations.sync

import com.example.core.domain.SyncChanges
import com.example.core.domain.SyncConnectionResult
import com.example.core.domain.SyncItem
import com.example.core.domain.SyncProvider
import com.example.core.domain.SyncResult
import com.example.core.security.SecretRedactor
import com.example.integrations.providers.NeuronHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * WebDAV sync adapter using standard PROPFIND/PUT/GET over HTTPS.
 */
class WebDavSyncProvider(
    private val endpointUrl: String,
    private val username: String,
    private val password: String?,
    private val client: OkHttpClient = NeuronHttpClient.shared,
) : SyncProvider {

    private val base = endpointUrl.trim().trimEnd('/')
    private val authHeader = if (!password.isNullOrBlank()) Credentials.basic(username, password) else null
    private val secrets = listOfNotNull(password)

    private fun Request.Builder.auth(): Request.Builder {
        if (authHeader != null) header("Authorization", authHeader)
        return this
    }

    override suspend fun connect(): SyncConnectionResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(base)
                .auth()
                .method("PROPFIND", null)
                .header("Depth", "0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful || resp.code == 207) {
                    SyncConnectionResult.Connected("WebDAV endpoint reachable (HTTP ${resp.code})")
                } else {
                    SyncConnectionResult.Failure("WebDAV returned HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            SyncConnectionResult.Failure(SecretRedactor.redact(e.message ?: "WebDAV connection failed", secrets))
        }
    }

    override suspend fun upload(item: SyncItem): SyncResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$base/${item.type}_${item.id}.json")
                .auth()
                .put(item.payloadBytes.toRequestBody("application/octet-stream".toMediaType()))
                .header("X-Neuron-Version", item.version.toString())
                .header("X-Neuron-Hash", item.contentHash)
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    SyncResult.Success(remoteVersion = item.version.toString())
                } else {
                    SyncResult.Failure("Upload failed (HTTP ${resp.code})", retryable = resp.code >= 500 || resp.code == 429)
                }
            }
        } catch (e: Exception) {
            SyncResult.Failure(SecretRedactor.redact(e.message ?: "Upload failed", secrets))
        }
    }

    override suspend fun download(itemId: String): SyncItem? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$base/$itemId").auth().get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body?.bytes() ?: return@use null
                val hash = sha256Hex(bytes)
                SyncItem(
                    id = itemId,
                    type = "snapshot",
                    version = 1,
                    updatedAt = System.currentTimeMillis(),
                    contentHash = hash,
                    payloadBytes = bytes,
                )
            }
        }.getOrNull()
    }

    override suspend fun getChanges(cursor: String?): SyncChanges = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$base/manifest.json")
                .auth()
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext SyncChanges(emptyList(), error = "Manifest fetch returned HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                val arr = JSONObject(body).optJSONArray("items") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val bytes = o.optString("payload").toByteArray(Charsets.UTF_8)
                        add(
                            SyncItem(
                                id = o.getString("id"),
                                type = o.optString("type", "record"),
                                version = o.optInt("version", 1),
                                updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                                contentHash = o.optString("hash", sha256Hex(bytes)),
                                payloadBytes = bytes,
                            ),
                        )
                    }
                }
                SyncChanges(list, nextCursor = System.currentTimeMillis().toString())
            }
        } catch (e: Exception) {
            SyncChanges(emptyList(), error = SecretRedactor.redact(e.message ?: "Change sync failed", secrets))
        }
    }

    override suspend fun disconnect() {}
}

/**
 * Self-hosted NEURON Sync Server adapter using documented REST JSON cursor protocol:
 * GET /v1/health, POST /v1/sync/push, GET /v1/sync/changes?cursor=...
 */
class SelfHostedSyncProvider(
    private val endpointUrl: String,
    private val bearerToken: String?,
    private val client: OkHttpClient = NeuronHttpClient.shared,
) : SyncProvider {

    private val base = endpointUrl.trim().trimEnd('/')
    private val secrets = listOfNotNull(bearerToken)

    private fun Request.Builder.auth(): Request.Builder {
        if (!bearerToken.isNullOrBlank()) header("Authorization", "Bearer $bearerToken")
        return this
    }

    override suspend fun connect(): SyncConnectionResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url("$base/v1/health").auth().get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    SyncConnectionResult.Connected("Self-hosted server healthy (HTTP ${resp.code})")
                } else {
                    SyncConnectionResult.Failure("Server returned HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            SyncConnectionResult.Failure(SecretRedactor.redact(e.message ?: "Connection failed", secrets))
        }
    }

    override suspend fun upload(item: SyncItem): SyncResult = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("id", item.id)
                .put("type", item.type)
                .put("version", item.version)
                .put("updatedAt", item.updatedAt)
                .put("contentHash", item.contentHash)
                .put("encrypted", item.encrypted)
                .put("payload", String(item.payloadBytes, Charsets.UTF_8))
            val req = Request.Builder()
                .url("$base/v1/sync/push")
                .auth()
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                when {
                    resp.isSuccessful -> SyncResult.Success(remoteVersion = item.version.toString())
                    resp.code == 409 -> {
                        val body = resp.body?.string().orEmpty()
                        val remoteBytes = body.toByteArray(Charsets.UTF_8)
                        SyncResult.Conflict(item.copy(version = item.version + 1, payloadBytes = remoteBytes, contentHash = sha256Hex(remoteBytes)))
                    }
                    else -> SyncResult.Failure("Push failed (HTTP ${resp.code})", retryable = resp.code >= 500)
                }
            }
        } catch (e: Exception) {
            SyncResult.Failure(SecretRedactor.redact(e.message ?: "Upload failed", secrets))
        }
    }

    override suspend fun download(itemId: String): SyncItem? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$base/v1/sync/items/$itemId").auth().get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val obj = JSONObject(resp.body?.string().orEmpty())
                val bytes = obj.optString("payload").toByteArray(Charsets.UTF_8)
                SyncItem(
                    id = obj.getString("id"),
                    type = obj.optString("type", "record"),
                    version = obj.optInt("version", 1),
                    updatedAt = obj.optLong("updatedAt"),
                    contentHash = obj.optString("contentHash", sha256Hex(bytes)),
                    payloadBytes = bytes,
                    encrypted = obj.optBoolean("encrypted", false),
                )
            }
        }.getOrNull()
    }

    override suspend fun getChanges(cursor: String?): SyncChanges = withContext(Dispatchers.IO) {
        try {
            val url = if (cursor.isNullOrBlank()) "$base/v1/sync/changes"
            else "$base/v1/sync/changes?cursor=${java.net.URLEncoder.encode(cursor, "UTF-8")}"
            val req = Request.Builder().url(url).auth().get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext SyncChanges(emptyList(), error = "HTTP ${resp.code}")
                val obj = JSONObject(resp.body?.string().orEmpty())
                val arr = obj.optJSONArray("items") ?: JSONArray()
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val bytes = o.optString("payload").toByteArray(Charsets.UTF_8)
                        add(
                            SyncItem(
                                id = o.getString("id"),
                                type = o.optString("type", "record"),
                                version = o.optInt("version", 1),
                                updatedAt = o.optLong("updatedAt"),
                                contentHash = o.optString("contentHash", sha256Hex(bytes)),
                                payloadBytes = bytes,
                                encrypted = o.optBoolean("encrypted", false),
                            ),
                        )
                    }
                }
                SyncChanges(items, nextCursor = obj.optString("nextCursor").takeIf { it.isNotBlank() })
            }
        } catch (e: Exception) {
            SyncChanges(emptyList(), error = SecretRedactor.redact(e.message ?: "Changes failed", secrets))
        }
    }

    override suspend fun disconnect() {}
}

/**
 * S3-compatible object storage adapter (honest pre-signed / bearer endpoint contract).
 */
class S3CompatibleSyncProvider(
    private val endpointUrl: String,
    private val bucket: String,
    private val accessToken: String?,
    private val client: OkHttpClient = NeuronHttpClient.shared,
) : SyncProvider {
    private val base = endpointUrl.trim().trimEnd('/')

    override suspend fun connect(): SyncConnectionResult = withContext(Dispatchers.IO) {
        if (bucket.isBlank()) return@withContext SyncConnectionResult.Failure("Bucket name is required")
        try {
            val req = Request.Builder()
                .url("$base/$bucket")
                .apply { if (!accessToken.isNullOrBlank()) header("Authorization", "Bearer $accessToken") }
                .head()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    SyncConnectionResult.Connected("S3-compatible bucket reachable (HTTP ${resp.code})")
                } else {
                    SyncConnectionResult.Failure("Bucket returned HTTP ${resp.code}. For AWS SigV4 buckets, use a pre-signed gateway or WebDAV/self-hosted adapter.")
                }
            }
        } catch (e: Exception) {
            SyncConnectionResult.Failure(SecretRedactor.redact(e.message ?: "S3 connection failed", listOfNotNull(accessToken)))
        }
    }

    override suspend fun upload(item: SyncItem): SyncResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$base/$bucket/neuron/${item.type}_${item.id}.bin")
                .apply { if (!accessToken.isNullOrBlank()) header("Authorization", "Bearer $accessToken") }
                .put(item.payloadBytes.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) SyncResult.Success(remoteVersion = item.version.toString())
                else SyncResult.Failure("S3 upload failed (HTTP ${resp.code})")
            }
        } catch (e: Exception) {
            SyncResult.Failure(SecretRedactor.redact(e.message ?: "S3 upload failed", listOfNotNull(accessToken)))
        }
    }

    override suspend fun download(itemId: String): SyncItem? = null
    override suspend fun getChanges(cursor: String?): SyncChanges = SyncChanges(emptyList(), error = "Object listing requires SigV4 gateway or manifest URL (see docs/SYNC_BACKUP.md).")
    override suspend fun disconnect() {}
}

/**
 * Honest Google Drive adapter placeholder reporting OAuth client provisioning status.
 */
class GoogleDriveSyncProvider : SyncProvider {
    override suspend fun connect(): SyncConnectionResult {
        return SyncConnectionResult.Unsupported(
            "Google Drive sync requires configuring your own OAuth 2.0 Android Client ID with drive.appdata scope (see docs/SYNC_BACKUP.md). No fake sync is performed.",
        )
    }
    override suspend fun upload(item: SyncItem): SyncResult = SyncResult.Failure("Google Drive OAuth not configured", retryable = false)
    override suspend fun download(itemId: String): SyncItem? = null
    override suspend fun getChanges(cursor: String?): SyncChanges = SyncChanges(emptyList(), error = "Google Drive OAuth not configured")
    override suspend fun disconnect() {}
}

fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
}
