package com.hisaabkitaab.app.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.HisaabKitaabApp
import com.hisaabkitaab.app.core.security.SecurityValidators
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.CacheControl
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Immutable
data class ReleaseNotePoint(
    val heading: String?,
    val detail: String,
)

@Immutable
data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val releasePageUrl: String,
    val apkDownloadUrl: String?,
    val fallbackApkDownloadUrl: String? = null,
    val apkFileName: String?,
    val apkSizeBytes: Long?,
    val publishedAt: String?,
    val isUpdateAvailable: Boolean,
)

sealed class UpdateCheckResult {
    data class Success(val info: AppUpdateInfo) : UpdateCheckResult()
    data class Error(val isOffline: Boolean, val message: String) : UpdateCheckResult()
}

@Serializable
private data class GitHubReleaseAsset(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L,
)

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("published_at") val publishedAt: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubReleaseAsset> = emptyList(),
)

@Serializable
private data class EdgeUpdateDataDto(
    val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val htmlUrl: String = "",
    val publishedAt: String? = null,
    val apkFileName: String? = null,
    val apkSizeBytes: Long? = null,
    val apkDownloadUrl: String? = null,
    val directApkDownloadUrl: String? = null,
)

@Serializable
private data class EdgeUpdateEnvelopeDto(
    val data: EdgeUpdateDataDto? = null,
)

object AppUpdateChecker {
    private const val REPO = BuildConfig.GITHUB_REPO
    private val EDGE_LATEST_API = "${BuildConfig.API_BASE_URL.trimEnd('/')}/api/v1/updates/latest"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val RELEASES_LIST_API = "https://api.github.com/repos/$REPO/releases?per_page=1"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO/releases/latest"
    private const val UPDATES_CACHE_DIR = "updates"

    /**
     * Checks our Cloudflare Edge release proxy first (avoids regional ISP resets on
     * release-assets.githubusercontent.com and GitHub API rate limits), with automatic
     * fallback to the direct GitHub Releases API.
     */
    suspend fun checkForUpdates(
        httpClient: OkHttpClient,
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val currentClean = normalizeVersion(currentVersion)

            // 1. Prefer Cloudflare Edge proxy (returns edge-streamed APK URL + 60s cached metadata)
            val edgeRelease = runCatching { fetchFromEdgeProxy(httpClient) }.getOrNull()
            if (edgeRelease != null && edgeRelease.tagName.isNotBlank()) {
                val latestClean = normalizeVersion(edgeRelease.tagName)
                val updateAvailable = isNewerVersion(remoteVersion = latestClean, currentVersion = currentClean)
                return@withContext UpdateCheckResult.Success(
                    AppUpdateInfo(
                        currentVersion = currentClean,
                        latestVersion = latestClean.ifBlank { edgeRelease.tagName },
                        releaseTitle = edgeRelease.name.ifBlank { "Hisaab Kitaab v$latestClean" },
                        releaseNotes = edgeRelease.body.trim(),
                        releasePageUrl = edgeRelease.htmlUrl.ifBlank { RELEASES_PAGE_URL },
                        apkDownloadUrl = edgeRelease.apkDownloadUrl ?: edgeRelease.directApkDownloadUrl,
                        fallbackApkDownloadUrl = edgeRelease.directApkDownloadUrl
                            ?.takeIf { it != edgeRelease.apkDownloadUrl },
                        apkFileName = edgeRelease.apkFileName,
                        apkSizeBytes = edgeRelease.apkSizeBytes?.takeIf { it > 0L },
                        publishedAt = edgeRelease.publishedAt,
                        isUpdateAvailable = updateAvailable,
                    )
                )
            }

            // 2. Direct GitHub Releases API fallback
            val release = fetchLatestRelease(httpClient)
                ?: return@withContext UpdateCheckResult.Error(
                    isOffline = false,
                    message = "No published releases were found yet.",
                )

            val latestClean = normalizeVersion(release.tagName)
            val updateAvailable = isNewerVersion(remoteVersion = latestClean, currentVersion = currentClean)

            val apkAsset = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
            }
            val edgeProxyApk = if (apkAsset != null && release.tagName.isNotBlank()) {
                "${BuildConfig.API_BASE_URL.trimEnd('/')}/api/v1/updates/download/${release.tagName.trim()}"
            } else null

            UpdateCheckResult.Success(
                AppUpdateInfo(
                    currentVersion = currentClean,
                    latestVersion = latestClean.ifBlank { release.tagName },
                    releaseTitle = release.name?.takeIf { it.isNotBlank() } ?: "Hisaab Kitaab v$latestClean",
                    releaseNotes = release.body?.trim().orEmpty(),
                    releasePageUrl = release.htmlUrl.ifBlank { RELEASES_PAGE_URL },
                    apkDownloadUrl = edgeProxyApk ?: apkAsset?.browserDownloadUrl,
                    fallbackApkDownloadUrl = apkAsset?.browserDownloadUrl?.takeIf { it != edgeProxyApk },
                    apkFileName = apkAsset?.name,
                    apkSizeBytes = apkAsset?.size?.takeIf { it > 0L },
                    publishedAt = release.publishedAt,
                    isUpdateAvailable = updateAvailable,
                )
            )
        } catch (_: IOException) {
            UpdateCheckResult.Error(
                isOffline = true,
                message = "Connect to the internet to check for updates.",
            )
        } catch (_: Exception) {
            UpdateCheckResult.Error(
                isOffline = false,
                message = "Couldn't check for updates right now. Please try again shortly.",
            )
        }
    }

    private fun fetchFromEdgeProxy(httpClient: OkHttpClient): EdgeUpdateDataDto? {
        val req = Request.Builder()
            .url(EDGE_LATEST_API)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/json")
            .header("User-Agent", "HisaabKitaab-Android/${BuildConfig.VERSION_NAME}")
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val raw = res.body?.string().orEmpty()
            if (raw.isBlank()) return null
            return HisaabKitaabApp.sharedJson
                .decodeFromString(EdgeUpdateEnvelopeDto.serializer(), raw)
                .data
        }
    }

    /**
     * Streams the signed APK directly into app cache (`cacheDir/updates/`) with real-time progress
     * and clean cancellation support so the user can update entirely in-app.
     */
    suspend fun downloadUpdateApk(
        context: Context,
        httpClient: OkHttpClient,
        info: AppUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val candidateUrls = listOfNotNull(
            info.apkDownloadUrl?.takeIf { SecurityValidators.isTrustedUpdateUrl(it) },
            info.fallbackApkDownloadUrl?.takeIf { SecurityValidators.isTrustedUpdateUrl(it) },
        ).distinct()
        if (candidateUrls.isEmpty()) {
            throw IOException("Release APK download link is missing or untrusted.")
        }

        val updatesDir = File(context.cacheDir, UPDATES_CACHE_DIR).apply { mkdirs() }
        val safeName = (info.apkFileName?.takeIf { it.endsWith(".apk", ignoreCase = true) }
            ?: "Hisaab-Kitaab-v${info.latestVersion}.apk")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")

        val targetFile = File(updatesDir, safeName)
        val tempFile = File(updatesDir, "$safeName.part")

        // Remove stale APK files from previous updates to keep cache lean
        updatesDir.listFiles()?.forEach { existing ->
            if (existing.name != targetFile.name) {
                existing.delete()
            }
        }

        // Reuse already-downloaded APK if exact expected size AND signature already match
        val expectedSize = info.apkSizeBytes ?: -1L
        if (expectedSize > 0L && targetFile.exists() && targetFile.length() == expectedSize) {
            if (verifyDownloadedApkSignature(context, targetFile)) {
                withContext(Dispatchers.Main.immediate) { onProgress(expectedSize, expectedSize) }
                return@withContext targetFile
            }
            targetFile.delete()
        }
        if (targetFile.exists()) targetFile.delete()
        if (tempFile.exists()) tempFile.delete()

        val downloadClient = httpClient.newBuilder()
            .cache(null) // Never tee or lock a 12+ MB binary APK inside the shared API client
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .build()

        var lastError: Exception? = null
        for (url in candidateUrls) {
            if (tempFile.exists()) tempFile.delete()
            val request = Request.Builder()
                .url(url)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", "HisaabKitaab-Android/${BuildConfig.VERSION_NAME}")
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                .header("Accept-Encoding", "identity")
                .build()

            val call = downloadClient.newCall(request)
            val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) {
                    call.cancel()
                }
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Download failed (HTTP ${response.code}).")
                    }
                    val body = response.body ?: throw IOException("Empty APK download response.")
                    val contentLength = body.contentLength().takeIf { it > 0L } ?: expectedSize

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var downloaded = 0L
                            var lastEmitMs = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read

                                val now = System.currentTimeMillis()
                                if (lastEmitMs == 0L || now - lastEmitMs >= 60L || (contentLength > 0L && downloaded >= contentLength)) {
                                    lastEmitMs = now
                                    val snapshotDownloaded = downloaded
                                    withContext(Dispatchers.Main.immediate) {
                                        onProgress(snapshotDownloaded, contentLength)
                                    }
                                }
                            }
                            output.flush()
                        }
                    }
                }

                if (tempFile.length() <= 0L) {
                    throw IOException("Downloaded APK file was empty.")
                }
                if (!verifyDownloadedApkSignature(context, tempFile)) {
                    tempFile.delete()
                    throw SecurityException("Downloaded update failed signature verification.")
                }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                val finalSize = targetFile.length()
                withContext(Dispatchers.Main.immediate) { onProgress(finalSize, finalSize) }
                return@withContext targetFile
            } catch (e: CancellationException) {
                call.cancel()
                tempFile.delete()
                throw e
            } catch (e: Exception) {
                call.cancel()
                tempFile.delete()
                lastError = e
            } finally {
                cancelHandle?.dispose()
            }
        }
        throw (lastError ?: IOException("Unable to download update."))
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun createInstallApkIntent(context: Context, apkFile: File): Intent {
        if (!verifyDownloadedApkSignature(context, apkFile)) {
            apkFile.delete()
            throw SecurityException("Update package signature does not match this app.")
        }
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Verifies that the downloaded APK belongs to this exact package ID and is signed by the
     * exact same release signing certificate as the currently installed app.
     */
    @Suppress("DEPRECATION")
    private fun verifyDownloadedApkSignature(context: Context, apkFile: File): Boolean = runCatching {
        val pm = context.packageManager
        val installedInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
        } ?: return@runCatching false

        if (archiveInfo.packageName != context.packageName) return@runCatching false

        val installedCerts = extractCertSha256Set(installedInfo)
        val archiveCerts = extractCertSha256Set(archiveInfo)
        installedCerts.isNotEmpty() && installedCerts == archiveCerts
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun extractCertSha256Set(info: PackageInfo): Set<String> {
        val rawSigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            info.signatures
        } ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        return rawSigs.map { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun fetchLatestRelease(httpClient: OkHttpClient): GitHubReleaseDto? {
        val json = HisaabKitaabApp.sharedJson
        val latestReq = Request.Builder()
            .url(LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "HisaabKitaab-Android/${BuildConfig.VERSION_NAME}")
            .header("Cache-Control", "no-cache")
            .build()

        httpClient.newCall(latestReq).execute().use { res ->
            if (res.isSuccessful) {
                val body = res.body?.string().orEmpty()
                if (body.isNotBlank()) {
                    return json.decodeFromString(GitHubReleaseDto.serializer(), body)
                }
            }
            if (res.code != 404) {
                throw RuntimeException("GitHub API returned HTTP ${res.code}")
            }
        }

        // Fallback when no release is explicitly marked latest
        val listReq = Request.Builder()
            .url(RELEASES_LIST_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "HisaabKitaab-Android/${BuildConfig.VERSION_NAME}")
            .header("Cache-Control", "no-cache")
            .build()

        httpClient.newCall(listReq).execute().use { res ->
            if (!res.isSuccessful) {
                throw RuntimeException("GitHub API returned HTTP ${res.code}")
            }
            val body = res.body?.string().orEmpty()
            val list = json.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(GitHubReleaseDto.serializer()),
                body,
            )
            return list.firstOrNull { !it.draft }
        }
    }

    fun normalizeVersion(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
    }

    /**
     * Returns true strictly when [remoteVersion] is semantically newer than [currentVersion].
     * Examples: "v1.1.0" > "1.0.0", "1.10.0" > "1.2.0", "1.0.1" > "1.0.0".
     */
    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val remoteParts = parseNumericParts(remoteVersion)
        val currentParts = parseNumericParts(currentVersion)
        if (remoteParts.isEmpty() || currentParts.isEmpty()) return false

        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private fun parseNumericParts(version: String): List<Int> {
        val clean = normalizeVersion(version)
        if (clean.isEmpty()) return emptyList()
        return clean.split('.').mapNotNull { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull()
        }
    }

    fun formatSizeMb(bytes: Long?): String? {
        if (bytes == null || bytes <= 0L) return null
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }

    /**
     * Converts raw GitHub Markdown release notes into clean, plain bullet points
     * with all markdown syntax (`**`, `` ` ``, headings, links, APK/SHA metadata) removed.
     */
    fun parseReleaseNotes(raw: String): List<ReleaseNotePoint> {
        val points = mutableListOf<ReleaseNotePoint>()
        for (rawLine in raw.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("#")) continue
            if (trimmed == "---" || trimmed == "***") continue

            val cleaned = stripMarkdown(trimmed.replaceFirst(Regex("^[-*•+]\\s+"), ""))
                .replaceFirst(Regex("^\\d+[.)]\\s+"), "")
                .trim()
            if (cleaned.isEmpty()) continue

            val lower = cleaned.lowercase()
            if (lower.startsWith("what's new") ||
                lower.startsWith("whats new") ||
                lower.startsWith("apk:") ||
                lower.startsWith("sha-256:") ||
                lower.startsWith("sha256:")
            ) {
                continue
            }

            val colonIdx = cleaned.indexOf(':')
            if (colonIdx in 2..46 && colonIdx < cleaned.length - 1) {
                val heading = cleaned.substring(0, colonIdx).trim()
                val detail = cleaned.substring(colonIdx + 1).trim()
                if (heading.isNotEmpty() && detail.isNotEmpty()) {
                    points.add(ReleaseNotePoint(heading = heading, detail = detail))
                    continue
                }
            }
            points.add(ReleaseNotePoint(heading = null, detail = cleaned))
        }
        return points
    }

    private fun stripMarkdown(input: String): String {
        return input
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1") // [text](url) -> text
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(Regex("(?<=\\s|^)\\*([^*]+)\\*(?=\\s|[.,!?;:]|$)"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
