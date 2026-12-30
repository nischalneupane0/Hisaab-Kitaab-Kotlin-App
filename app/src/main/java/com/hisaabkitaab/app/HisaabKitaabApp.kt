package com.hisaabkitaab.app

import android.app.Application
import androidx.core.app.NotificationManagerCompat
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.hisaabkitaab.app.core.network.NetworkMonitor
import com.hisaabkitaab.app.data.local.LocalCacheStore
import com.hisaabkitaab.app.data.local.SessionStore
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.push.HisaabPushManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

class HisaabKitaabApp : Application(), ImageLoaderFactory {
    val sessionStore: SessionStore by lazy { SessionStore(this) }
    val cacheStore: LocalCacheStore by lazy { LocalCacheStore(this) }
    val apiClient: ApiClient by lazy { ApiClient(this, sessionStore) }
    val networkMonitor: NetworkMonitor by lazy { NetworkMonitor(this) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Keep Application.onCreate() sub-millisecond: move Keystore/SharedPreferences warm-up,
        // legacy unencrypted HTTP cache cleanup, connectivity observer, and TLS setup off main thread.
        appScope.launch {
            purgeLegacyHttpCache()
            networkMonitor.start()
            HisaabPushManager.ensureNotificationChannels(this@HisaabKitaabApp)
            sessionStore.warmUp()
            cacheStore.warmUp()
            apiClient.httpClient
        }
    }

    /**
     * Purges any legacy unencrypted OkHttp disk cache left over from pre-v1.2.7 installations.
     */
    private fun purgeLegacyHttpCache() {
        runCatching {
            val legacyDir = File(cacheDir, "http_cache")
            if (legacyDir.exists()) legacyDir.deleteRecursively()
        }
    }

    /**
     * Thoroughly clears all local user data, tokens, encrypted offline caches, cached images,
     * downloaded APK artifacts, and OS tray notifications on sign-out or session expiration.
     */
    fun clearAllUserData() {
        sessionStore.clearAuth()
        cacheStore.clearAll()
        runCatching { NotificationManagerCompat.from(this).cancelAll() }
        appScope.launch {
            runCatching {
                val loader = Coil.imageLoader(this@HisaabKitaabApp)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            purgeLegacyHttpCache()
            runCatching { File(cacheDir, "image_cache").deleteRecursively() }
            runCatching { File(cacheDir, "updates").deleteRecursively() }
        }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient { apiClient.imageHttpClient }
            .allowRgb565(true) // Halves decoded RAM for opaque covers & avatars on older/low-RAM phones
            .bitmapFactoryMaxParallelism(2) // Keeps UI frames smooth on 4-core budget CPUs
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.16)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(40L * 1024 * 1024) // 40 MB image cache for avatars & covers
                    .build()
            }
            .crossfade(80)
            .respectCacheHeaders(false) // Immutable versioned URLs (?v=...) + Google avatars stay cached
            .build()

    companion object {
        val sharedJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }
    }
}
