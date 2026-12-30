package com.hisaabkitaab.app.core.update

import androidx.compose.runtime.Immutable
import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.HisaabKitaabApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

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
}
