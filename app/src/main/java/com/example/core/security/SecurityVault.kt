package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface CredentialVault {
    suspend fun store(credentialId: String, secret: ByteArray)
    suspend fun retrieve(credentialId: String): ByteArray?
    suspend fun delete(credentialId: String)
    suspend fun exists(credentialId: String): Boolean
}

/**
 * Android Keystore-backed AES-256-GCM credential vault.
 * Encrypted blobs reside strictly inside app-private filesDir/vault/ (excluded from Android Auto Backup).
 * Room stores only opaque credentialId references.
 */
class AndroidKeystoreCredentialVault(
    private val context: Context,
) : CredentialVault {

    private val vaultDir: File by lazy {
        File(context.filesDir, "vault").apply { if (!exists()) mkdirs() }
    }

    private fun safeFile(credentialId: String): File {
        val sanitized = credentialId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val candidate = File(vaultDir, "$sanitized.enc")
        require(candidate.canonicalPath.startsWith(vaultDir.canonicalPath + File.separator)) {
            "Invalid credential path"
        }
        return candidate
    }

    private val keyLock = Any()

    private fun getOrCreateKey(): SecretKey = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    override suspend fun store(credentialId: String, secret: ByteArray) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(secret)
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        safeFile(credentialId).writeText(Base64.encodeToString(combined, Base64.NO_WRAP))
    }

    override suspend fun retrieve(credentialId: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = safeFile(credentialId)
        if (!file.exists()) return@withContext null
        val combined = Base64.decode(file.readText(), Base64.NO_WRAP)
        if (combined.size < 14) return@withContext null
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.doFinal(ciphertext)
    }

    override suspend fun delete(credentialId: String): Unit = withContext(Dispatchers.IO) {
        val file = safeFile(credentialId)
        if (file.exists()) file.delete()
    }

    override suspend fun exists(credentialId: String): Boolean = withContext(Dispatchers.IO) {
        safeFile(credentialId).exists()
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "neuron_credential_vault_aes256"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}

/**
 * In-memory vault strictly for unit tests (never used as production fallback).
 */
class InMemoryCredentialVault : CredentialVault {
    private val map = mutableMapOf<String, ByteArray>()
    override suspend fun store(credentialId: String, secret: ByteArray) {
        map[credentialId] = secret.copyOf()
    }
    override suspend fun retrieve(credentialId: String): ByteArray? = map[credentialId]?.copyOf()
    override suspend fun delete(credentialId: String) {
        map.remove(credentialId)
    }
    override suspend fun exists(credentialId: String): Boolean = map.containsKey(credentialId)
}

object CryptoBackupHelper {
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private val MAGIC = "NRNBK1".toByteArray(Charsets.UTF_8)

    fun encryptArchive(plaintext: ByteArray, password: CharArray): ByteArray {
        val salt = ByteArray(SALT_LEN).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(plaintext)
        val out = ByteArray(MAGIC.size + SALT_LEN + IV_LEN + ct.size)
        var offset = 0
        System.arraycopy(MAGIC, 0, out, offset, MAGIC.size); offset += MAGIC.size
        System.arraycopy(salt, 0, out, offset, SALT_LEN); offset += SALT_LEN
        System.arraycopy(iv, 0, out, offset, IV_LEN); offset += IV_LEN
        System.arraycopy(ct, 0, out, offset, ct.size)
        return out
    }

    fun decryptArchive(archive: ByteArray, password: CharArray): ByteArray {
        require(archive.size > MAGIC.size + SALT_LEN + IV_LEN + 16) { "Archive is truncated or invalid" }
        val magic = archive.copyOfRange(0, MAGIC.size)
        require(magic.contentEquals(MAGIC)) { "Unsupported archive format header" }
        val salt = archive.copyOfRange(MAGIC.size, MAGIC.size + SALT_LEN)
        val iv = archive.copyOfRange(MAGIC.size + SALT_LEN, MAGIC.size + SALT_LEN + IV_LEN)
        val ct = archive.copyOfRange(MAGIC.size + SALT_LEN + IV_LEN, archive.size)
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ct)
    }

    private fun deriveKey(password: CharArray, salt: ByteArray): javax.crypto.spec.SecretKeySpec {
        val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = javax.crypto.spec.PBEKeySpec(password, salt, ITERATIONS, KEY_BITS)
        val derived = factory.generateSecret(spec).encoded
        return javax.crypto.spec.SecretKeySpec(derived, "AES")
    }
}

object UrlValidator {
    const val DEFAULT_MAX_RESPONSE_BYTES: Long = 1_048_576L // 1 MiB

    fun validateEndpoint(rawUrl: String, allowHttpLocalhost: Boolean = false): Result<String> {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Endpoint URL cannot be empty"))
        val uri = try {
            java.net.URI(trimmed)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Invalid URL syntax"))
        }
        val scheme = uri.scheme?.lowercase() ?: return Result.failure(IllegalArgumentException("Missing URL scheme (use https://)"))
        val host = uri.host ?: return Result.failure(IllegalArgumentException("Missing host name"))
        if (scheme == "https") {
            return Result.success(trimmed)
        }
        if (scheme == "http" && allowHttpLocalhost && (host == "localhost" || host == "127.0.0.1" || host.startsWith("10.0.2."))) {
            return Result.success(trimmed)
        }
        return Result.failure(IllegalArgumentException("HTTPS is required for external endpoints to protect credentials in transit"))
    }

    /**
     * Validates read-only external HTTPS fetch targets, blocking loopback, private, CGNAT, and link-local addresses.
     */
    fun validatePublicHttpsEndpoint(rawUrl: String): Result<String> {
        val base = validateEndpoint(rawUrl, allowHttpLocalhost = false)
        if (base.isFailure) return base
        val clean = base.getOrThrow()
        val host = java.net.URI(clean).host?.lowercase()?.trim('[', ']')
            ?: return Result.failure(IllegalArgumentException("Missing host name"))
        if (isDisallowedInternalHost(host)) {
            return Result.failure(IllegalArgumentException("Access to local or private network addresses is blocked."))
        }
        return Result.success(clean)
    }

    fun isDisallowedAddress(addr: java.net.InetAddress): Boolean {
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isMulticastAddress) {
            return true
        }
        val bytes = addr.address
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            return when {
                b0 == 0 -> true // 0.0.0.0/8
                b0 == 10 -> true // 10.0.0.0/8
                b0 == 100 && b1 in 64..127 -> true // 100.64.0.0/10 CGNAT
                b0 == 127 -> true // 127.0.0.0/8 loopback
                b0 == 169 && b1 == 254 -> true // 169.254.0.0/16 link-local / cloud metadata
                b0 == 172 && b1 in 16..31 -> true // 172.16.0.0/12
                b0 == 192 && b1 == 168 -> true // 192.168.0.0/16
                b0 >= 224 -> true // multicast & reserved
                else -> false
            }
        }
        if (bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // Unique Local Address fc00::/7 or link-local fe80::/10
            if ((b0 and 0xFE) == 0xFC) return true
            if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true
        }
        return false
    }

    fun validateResolvedAddresses(
        host: String,
        resolver: (String) -> List<java.net.InetAddress> = { java.net.InetAddress.getAllByName(it).toList() },
    ): Result<List<java.net.InetAddress>> {
        val cleanHost = host.trim().trim('[', ']')
        if (cleanHost.isEmpty() || isDisallowedInternalHost(cleanHost.lowercase())) {
            return Result.failure(SecurityException("Blocked disallowed internal host: $cleanHost"))
        }
        val resolved = runCatching { resolver(cleanHost) }.getOrElse { err ->
            return Result.failure(java.net.UnknownHostException("DNS lookup failed for $cleanHost: ${err.message}"))
        }
        if (resolved.isEmpty()) {
            return Result.failure(java.net.UnknownHostException("No DNS addresses resolved for $cleanHost"))
        }
        resolved.firstOrNull { isDisallowedAddress(it) }?.let { bad ->
            return Result.failure(SecurityException("Blocked private/internal resolved IP (${bad.hostAddress}) for $cleanHost"))
        }
        return Result.success(resolved)
    }

    fun safeDns(
        resolver: (String) -> List<java.net.InetAddress> = { java.net.InetAddress.getAllByName(it).toList() },
    ): okhttp3.Dns = object : okhttp3.Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> {
            return validateResolvedAddresses(hostname, resolver).getOrElse { err ->
                throw java.net.UnknownHostException(err.message ?: "Blocked host: $hostname")
            }
        }
    }

    fun hardenedPublicHttpClient(
        connectTimeoutSec: Long = 10L,
        readTimeoutSec: Long = 15L,
        writeTimeoutSec: Long = 15L,
        callTimeoutSec: Long = 20L,
        enforcePublicDns: Boolean = true,
        resolver: (String) -> List<java.net.InetAddress> = { java.net.InetAddress.getAllByName(it).toList() },
    ): okhttp3.OkHttpClient {
        val builder = okhttp3.OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(connectTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(callTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
        if (enforcePublicDns) {
            builder.dns(safeDns(resolver))
        }
        return builder.build()
    }

    fun readBoundedBody(
        body: okhttp3.ResponseBody?,
        maxBytes: Long = DEFAULT_MAX_RESPONSE_BYTES,
    ): String {
        if (body == null) return ""
        val declaredLen = body.contentLength()
        if (declaredLen > maxBytes) {
            body.close()
            throw IllegalStateException("Response content length ($declaredLen bytes) exceeds $maxBytes byte security limit.")
        }
        val stream = body.byteStream()
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        stream.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalStateException("Response body exceeded $maxBytes byte security limit.")
                }
                out.write(buf, 0, read)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    fun readBoundedBytes(
        body: okhttp3.ResponseBody?,
        maxBytes: Long = DEFAULT_MAX_RESPONSE_BYTES,
    ): ByteArray {
        if (body == null) return ByteArray(0)
        val declaredLen = body.contentLength()
        if (declaredLen > maxBytes) {
            body.close()
            throw IllegalStateException("Response content length ($declaredLen bytes) exceeds $maxBytes byte security limit.")
        }
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        body.byteStream().use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalStateException("Response body exceeded $maxBytes byte security limit.")
                }
                out.write(buf, 0, read)
            }
        }
        return out.toByteArray()
    }

    private fun isDisallowedInternalHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal") || host == "0.0.0.0" || host == "::1") return true
        if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") || host.startsWith("169.254.") || host.startsWith("0.")) return true
        val match172 = Regex("""^172\.(\d{1,3})\.""").find(host)
        if (match172 != null) {
            val second = match172.groupValues[1].toIntOrNull()
            if (second != null && second in 16..31) return true
        }
        val match100 = Regex("""^100\.(\d{1,3})\.""").find(host)
        if (match100 != null) {
            val second = match100.groupValues[1].toIntOrNull()
            if (second != null && second in 64..127) return true
        }
        if (host.startsWith("fc", ignoreCase = true) || host.startsWith("fd", ignoreCase = true) || host.startsWith("fe80", ignoreCase = true)) {
            return true
        }
        return false
    }
}
