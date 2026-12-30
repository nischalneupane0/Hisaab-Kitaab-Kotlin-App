package com.hisaabkitaab.app.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.HisaabKitaabApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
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

object AppUpdateChecker {
    private const val REPO = BuildConfig.GITHUB_REPO
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val RELEASES_LIST_API = "https://api.github.com/repos/$REPO/releases?per_page=1"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO/releases/latest"
    private const val UPDATES_CACHE_DIR = "updates"

    /**
     * Checks GitHub Releases for a newer version than [currentVersion].
     * Uses the shared OkHttp client with clean offline/error handling.
     */
    suspend fun checkForUpdates(
        httpClient: OkHttpClient,
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val release = fetchLatestRelease(httpClient)
                ?: return@withContext UpdateCheckResult.Error(
                    isOffline = false,
                    message = "No published releases were found yet.",
                )

            val latestClean = normalizeVersion(release.tagName)
            val currentClean = normalizeVersion(currentVersion)
            val updateAvailable = isNewerVersion(remoteVersion = latestClean, currentVersion = currentClean)

            val apkAsset = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
            }

            UpdateCheckResult.Success(
                AppUpdateInfo(
                    currentVersion = currentClean,
                    latestVersion = latestClean.ifBlank { release.tagName },
                    releaseTitle = release.name?.takeIf { it.isNotBlank() } ?: "Hisaab Kitaab v$latestClean",
                    releaseNotes = release.body?.trim().orEmpty(),
                    releasePageUrl = release.htmlUrl.ifBlank { RELEASES_PAGE_URL },
                    apkDownloadUrl = apkAsset?.browserDownloadUrl,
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
        val downloadUrl = info.apkDownloadUrl
            ?: throw IOException("Release APK download link is missing.")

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

        // Reuse already-downloaded APK if exact expected size already matches
        val expectedSize = info.apkSizeBytes ?: -1L
        if (expectedSize > 0L && targetFile.exists() && targetFile.length() == expectedSize) {
            withContext(Dispatchers.Main) { onProgress(expectedSize, expectedSize) }
            return@withContext targetFile
        }
        if (targetFile.exists()) targetFile.delete()
        if (tempFile.exists()) tempFile.delete()

        val downloadClient = httpClient.newBuilder()
            .cache(null) // Never tee or lock a 12+ MB binary APK inside the shared 15 MB API http_cache
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .build()

        val request = Request.Builder()
            .url(downloadUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", "HisaabKitaab-Android/${BuildConfig.VERSION_NAME}")
            .header("Accept", "application/octet-stream")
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
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            val finalSize = targetFile.length()
            withContext(Dispatchers.Main.immediate) { onProgress(finalSize, finalSize) }
            targetFile
        } catch (e: CancellationException) {
            call.cancel()
            tempFile.delete()
            throw e
        } catch (e: Exception) {
            call.cancel()
            tempFile.delete()
            throw e
        } finally {
            cancelHandle?.dispose()
        }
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
