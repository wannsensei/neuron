package com.example.feature

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object AppVersionMetadata {
    const val DB_SCHEMA_VERSION = 1
    const val KEY_LAST_SEEN_VERSION_CODE = "last_seen_version_code"
    const val KEY_LAST_SEEN_DB_VERSION = "last_seen_db_version"
    const val KEY_LAST_SEEN_VERSION_NAME = "last_seen_version_name"
    const val GITHUB_OWNER_REPO = "wannsensei/neuron"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_OWNER_REPO/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/$GITHUB_OWNER_REPO/releases"
    const val EXPECTED_DEBUG_SHA256 = "0B:2E:74:AC:78:4D:16:7D:70:41:17:02:CF:D4:B2:82:D0:61:DB:A4:1B:D3:92:25:E8:D5:BB:36:83:29:E4:A9"

    val versionName: String get() = BuildConfig.VERSION_NAME
    val versionCode: Int get() = BuildConfig.VERSION_CODE
    val displayLabel: String get() = "v$versionName ($versionCode)"

    @Suppress("DEPRECATION")
    fun readInstalledSigningSha256(context: Context): String? {
        return runCatching {
            val pm = context.packageManager
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return null
            sha256Fingerprint(certBytes)
        }.getOrNull()
    }

    internal fun sha256Fingerprint(certBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    fun openReleasePage(context: Context, rawUrl: String): Boolean {
        val safeUrl = rawUrl.trim()
        if (!safeUrl.startsWith("https://github.com/")) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
    }
}

object SemVerComparator {
    const val SEGMENT_MAX = 10

    fun parse(raw: String): List<Int>? {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split('.')
        val numbers = parts.map { it.toIntOrNull() ?: return null }
        if (numbers.isEmpty()) return null
        return List(3) { idx -> numbers.getOrElse(idx) { 0 } }
    }

    fun isNewer(candidateRaw: String, currentRaw: String): Boolean {
        val cand = parse(candidateRaw) ?: return false
        val curr = parse(currentRaw) ?: return false
        for (i in 0 until 3) {
            if (cand[i] > curr[i]) return true
            if (cand[i] < curr[i]) return false
        }
        return false
    }

    /**
     * Computes the next release version under NEURON's 0..10 rollover policy:
     * `0.0.10` -> `0.1.0`, `1.7.10` -> `1.8.0`, `0.10.10` -> `1.0.0`.
     */
    fun nextPatchRollover(currentRaw: String): String {
        val parts = parse(currentRaw) ?: return "0.0.1"
        var major = parts[0]
        var minor = parts[1]
        var patch = parts[2] + 1
        if (patch > SEGMENT_MAX) {
            patch = 0
            minor += 1
        }
        if (minor > SEGMENT_MAX) {
            minor = 0
            major += 1
        }
        return "$major.$minor.$patch"
    }
}

data class GitHubReleaseInfo(
    val tagName: String,
    val title: String,
    val htmlUrl: String,
    val notesPreview: String,
    val publishedAt: String,
    val hasApkAsset: Boolean,
    val apkAssetName: String? = null,
    val apkDownloadUrl: String? = null,
    val apkSizeBytes: Long = 0L,
)

object GitHubReleaseParser {
    fun parse(jsonBody: String): GitHubReleaseInfo? {
        return runCatching {
            val obj = JSONObject(jsonBody)
            val tag = obj.optString("tag_name").trim()
            val htmlUrl = obj.optString("html_url").trim()
            if (tag.isEmpty() || !htmlUrl.startsWith("https://github.com/")) return null
            val assets = obj.optJSONArray("assets")
            var apkFound = false
            var apkName: String? = null
            var apkUrl: String? = null
            var apkSize = 0L
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val assetObj = assets.optJSONObject(i) ?: continue
                    val assetName = assetObj.optString("name").trim()
                    val downloadUrl = assetObj.optString("browser_download_url").trim()
                    if (assetName.endsWith(".apk", ignoreCase = true)) {
                        apkFound = true
                        apkName = assetName
                        if (downloadUrl.startsWith("https://")) {
                            apkUrl = downloadUrl
                        }
                        apkSize = assetObj.optLong("size", 0L).coerceAtLeast(0L)
                        break
                    }
                }
            }
            GitHubReleaseInfo(
                tagName = tag,
                title = obj.optString("name").trim().ifBlank { tag },
                htmlUrl = htmlUrl,
                notesPreview = obj.optString("body").trim().take(900),
                publishedAt = obj.optString("published_at").trim().take(10),
                hasApkAsset = apkFound,
                apkAssetName = apkName,
                apkDownloadUrl = apkUrl,
                apkSizeBytes = apkSize,
            )
        }.getOrNull()
    }
}

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class UpdateAvailable(val release: GitHubReleaseInfo, val currentVersion: String) : UpdateCheckState
    data object NoReleaseYet : UpdateCheckState
    data object BlockedByPrivacy : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

sealed interface ApkDownloadState {
    data object Idle : ApkDownloadState
    data class Downloading(
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : ApkDownloadState
    data object Verifying : ApkDownloadState
    data class ReadyToInstall(
        val apkFilePath: String,
        val assetName: String,
        val sha256: String,
        val versionCode: Long,
        val versionName: String,
    ) : ApkDownloadState
    data class Error(val message: String) : ApkDownloadState
}

sealed interface ApkVerificationResult {
    data class Verified(
        val sha256: String,
        val versionCode: Long,
        val versionName: String,
    ) : ApkVerificationResult
    data class Failed(val reason: String) : ApkVerificationResult
}

object ApkPreInstallVerifier {
    internal fun validateDownloadMetadata(
        actualSizeBytes: Long,
        expectedSizeBytes: Long,
        archivePackageName: String?,
        currentPackageName: String,
        archiveVersionCode: Long,
        currentVersionCode: Int,
        archiveSha256: String?,
        expectedSha256: String?,
    ): String? {
        if (actualSizeBytes <= 0L) return "Downloaded APK file is empty."
        if (expectedSizeBytes > 0L && actualSizeBytes != expectedSizeBytes) {
            return "APK size mismatch (expected $expectedSizeBytes bytes, got $actualSizeBytes)."
        }
        if (archivePackageName.isNullOrBlank() || archivePackageName != currentPackageName) {
            return "APK package ID does not match ($archivePackageName)."
        }
        if (archiveVersionCode < currentVersionCode.toLong()) {
            return "APK versionCode ($archiveVersionCode) is older than installed ($currentVersionCode)."
        }
        if (archiveSha256.isNullOrBlank()) {
            return "Could not read signing certificate from downloaded APK."
        }
        if (!expectedSha256.isNullOrBlank() && !archiveSha256.equals(expectedSha256, ignoreCase = true)) {
            return "APK signing certificate mismatch! Aborting install to protect your local data."
        }
        return null
    }

    @Suppress("DEPRECATION")
    fun verifyApkFile(
        context: Context,
        apkFile: File,
        expectedSizeBytes: Long,
    ): ApkVerificationResult {
        if (!apkFile.exists()) return ApkVerificationResult.Failed("Downloaded APK file not found.")
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val pkgInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            ?: return ApkVerificationResult.Failed("Invalid or corrupted APK package.")

        val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
                ?: pkgInfo.signingInfo?.signingCertificateHistory?.firstOrNull()?.toByteArray()
        } else {
            pkgInfo.signatures?.firstOrNull()?.toByteArray()
        }
        val archiveSha = certBytes?.let { AppVersionMetadata.sha256Fingerprint(it) }
        val expectedSha = AppVersionMetadata.readInstalledSigningSha256(context)
            ?: AppVersionMetadata.EXPECTED_DEBUG_SHA256
        val archiveVerCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
        val archiveVerName = pkgInfo.versionName ?: "unknown"

        val error = validateDownloadMetadata(
            actualSizeBytes = apkFile.length(),
            expectedSizeBytes = expectedSizeBytes,
            archivePackageName = pkgInfo.packageName,
            currentPackageName = context.packageName,
            archiveVersionCode = archiveVerCode,
            currentVersionCode = AppVersionMetadata.versionCode,
            archiveSha256 = archiveSha,
            expectedSha256 = expectedSha,
        )
        return if (error != null) {
            ApkVerificationResult.Failed(error)
        } else {
            ApkVerificationResult.Verified(
                sha256 = archiveSha.orEmpty(),
                versionCode = archiveVerCode,
                versionName = archiveVerName,
            )
        }
    }
}

object AppApkUpdater {
    private val downloadClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun isSafeApkDownloadUrl(rawUrl: String?): Boolean {
        val url = rawUrl?.trim().orEmpty()
        return url.startsWith("https://github.com/") ||
            url.startsWith("https://objects.githubusercontent.com/") ||
            url.startsWith("https://release-assets.githubusercontent.com/")
    }

    fun updatesDirectory(context: Context): File {
        val base = runCatching { context.getExternalFilesDir(null) }.getOrNull() ?: context.cacheDir
        return File(base, "updates").apply { if (!exists()) mkdirs() }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()
    }

    fun openUnknownAppSourcesSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        return runCatching {
            val authority = "${context.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(context, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        release: GitHubReleaseInfo,
        onState: (ApkDownloadState) -> Unit,
        onRegisterCall: (Call?) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val downloadUrl = release.apkDownloadUrl
        if (!isSafeApkDownloadUrl(downloadUrl) || downloadUrl == null) {
            onState(ApkDownloadState.Error("No direct HTTPS APK asset URL available in this release."))
            return@withContext
        }
        val cleanName = (release.apkAssetName ?: "NEURON-${release.tagName}.apk")
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dir = updatesDirectory(context)
        dir.listFiles()?.forEach { old -> if (old.isFile) old.delete() }
        val partFile = File(dir, "$cleanName.part")
        val targetFile = File(dir, cleanName)

        try {
            val req = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "NEURON-Android/${AppVersionMetadata.versionName}")
                .build()
            val call = downloadClient.newCall(req)
            onRegisterCall(call)
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    onState(ApkDownloadState.Error("Download failed (HTTP ${resp.code})."))
                    return@withContext
                }
                val body = resp.body ?: run {
                    onState(ApkDownloadState.Error("Empty APK download response."))
                    return@withContext
                }
                val total = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastEmitMs = 0L
                onState(ApkDownloadState.Downloading(0, 0L, total))
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { out ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 120L || (total > 0L && downloaded >= total)) {
                                lastEmitMs = now
                                val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                                onState(ApkDownloadState.Downloading(pct, downloaded, total))
                            }
                        }
                    }
                }
            }
            onRegisterCall(null)

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }

            onState(ApkDownloadState.Verifying)
            when (val verification = ApkPreInstallVerifier.verifyApkFile(context, targetFile, release.apkSizeBytes)) {
                is ApkVerificationResult.Failed -> {
                    targetFile.delete()
                    onState(ApkDownloadState.Error(verification.reason))
                }
                is ApkVerificationResult.Verified -> {
                    onState(
                        ApkDownloadState.ReadyToInstall(
                            apkFilePath = targetFile.absolutePath,
                            assetName = cleanName,
                            sha256 = verification.sha256,
                            versionCode = verification.versionCode,
                            versionName = verification.versionName,
                        ),
                    )
                }
            }
        } catch (err: Exception) {
            onRegisterCall(null)
            partFile.delete()
            onState(ApkDownloadState.Error(err.message ?: "APK download interrupted."))
        }
    }
}

data class UpgradeNoticeState(
    val previousVersionCode: Int,
    val previousVersionName: String?,
    val currentVersionCode: Int,
    val currentVersionName: String,
    val previousDbVersion: Int,
    val currentDbVersion: Int,
) {
    val isDbUpgraded: Boolean get() = previousDbVersion in 1 until currentDbVersion
}

object UpgradeNoticeEvaluator {
    fun evaluate(
        lastSeenVersionCode: Int?,
        lastSeenVersionName: String?,
        lastSeenDbVersion: Int?,
        currentVersionCode: Int,
        currentVersionName: String,
        currentDbVersion: Int,
    ): UpgradeNoticeState? {
        if (lastSeenVersionCode == null) return null
        val appUpgraded = currentVersionCode > lastSeenVersionCode
        val dbUpgraded = lastSeenDbVersion != null && currentDbVersion > lastSeenDbVersion
        if (!appUpgraded && !dbUpgraded) return null
        return UpgradeNoticeState(
            previousVersionCode = lastSeenVersionCode,
            previousVersionName = lastSeenVersionName,
            currentVersionCode = currentVersionCode,
            currentVersionName = currentVersionName,
            previousDbVersion = lastSeenDbVersion ?: currentDbVersion,
            currentDbVersion = currentDbVersion,
        )
    }
}

object AppUpdateChecker {
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    suspend fun checkLatestRelease(
        currentVersion: String = AppVersionMetadata.versionName,
    ): UpdateCheckState = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(AppVersionMetadata.LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "NEURON-Android/$currentVersion")
                .build()
            client.newCall(req).execute().use { resp ->
                when {
                    resp.code == 404 -> UpdateCheckState.NoReleaseYet
                    !resp.isSuccessful -> UpdateCheckState.Error("HTTP ${resp.code}")
                    else -> {
                        val body = resp.body?.string().orEmpty()
                        val info = GitHubReleaseParser.parse(body)
                            ?: return@use UpdateCheckState.Error("Invalid release metadata.")
                        if (SemVerComparator.isNewer(info.tagName, currentVersion)) {
                            UpdateCheckState.UpdateAvailable(info, currentVersion)
                        } else {
                            UpdateCheckState.UpToDate(currentVersion)
                        }
                    }
                }
            }
        }.getOrElse { err ->
            UpdateCheckState.Error(err.message ?: "Network error")
        }
    }
}
