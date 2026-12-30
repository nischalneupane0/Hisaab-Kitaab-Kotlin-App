package com.hisaabkitaab.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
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

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        HisaabPushManager.ensureNotificationChannels(this)
        // Pre-warm SharedPreferences, cached groups, and OkHttp/TLS off the main UI thread
        // so the first frame draws immediately when the user taps the app icon.
        appScope.launch {
            sessionStore.warmUp()
            cacheStore.warmUp()
            apiClient.httpClient
        }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient { apiClient.httpClient }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(50L * 1024 * 1024) // 50 MB image cache for avatars & covers
                    .build()
            }
            .crossfade(120)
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
