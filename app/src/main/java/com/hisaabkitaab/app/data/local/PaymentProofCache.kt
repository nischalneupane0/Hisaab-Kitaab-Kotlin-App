package com.hisaabkitaab.app.data.local

import coil.disk.DiskCache
import com.hisaabkitaab.app.core.security.AppCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.util.concurrent.atomic.AtomicLong

internal data class PaymentProof(val url: String, val memberId: String) {
    // The path identifies the settlement. Only the version changes when the image changes.
    // Keep the full signed URL for the actual request, even when a fresh signature is issued.
    val key: String = url.toHttpUrlOrNull()?.let { link ->
        val version = link.queryParameter("v")
        val identity = if (version.isNullOrBlank()) link else link.newBuilder()
            .removeAllQueryParameters("exp").removeAllQueryParameters("sig").build()
        "payment-proof:$memberId:$identity"
    } ?: "payment-proof:$memberId:$url"

    fun download(client: OkHttpClient): ByteArray? {
        if (url.toHttpUrlOrNull()?.isHttps != true) return null
        return client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            val body = response.body ?: return@use null
            val limit = 280L * 1024
            if (!response.isSuccessful || body.contentType()?.type != "image" ||
                body.contentLength() > limit || body.source().request(limit + 1)
            ) return@use null
            body.bytes()
        }
    }
}

/** Shares compressed originals between the receipt and viewer. Disk entries use Coil's LRU
 * and the same Keystore encryption as the rest of the offline financial data. */
@OptIn(coil.annotation.ExperimentalCoilApi::class)
internal class PaymentProofCache(
    private val disk: () -> DiskCache?,
    private val encrypt: (String) -> String? = AppCrypto::encryptString,
    private val decrypt: (String) -> String? = AppCrypto::decryptString,
) {
    private val locks = Array(16) { Mutex() }
    private val session = AtomicLong()
    private val recent = LinkedHashMap<String, ByteArray>(8, 0.75f, true)

    fun peek(key: String): ByteArray? = synchronized(recent) { recent[key] }

    fun clearMemory() = synchronized(recent) {
        session.incrementAndGet()
        recent.clear()
    }

    suspend fun load(
        key: String,
        refresh: Boolean = false,
        fetch: () -> ByteArray?,
    ): ByteArray? {
        val generation = session.get()
        return withContext(Dispatchers.IO) {
            locks[key.hashCode() and locks.lastIndex].withLock {
                if (generation != session.get()) return@withLock null
                if (!refresh) peek(key)?.let { return@withLock it }
                val cached = if (refresh) null else runCatching {
                    disk()?.openSnapshot(key)?.use { snapshot ->
                        decrypt(snapshot.data.toFile().readText())?.decodeBase64()?.toByteArray()
                    }
                }.getOrNull()
                val bytes = cached ?: fetch() ?: return@withLock null
                if (bytes.isEmpty() || generation != session.get()) return@withLock null
                synchronized(recent) {
                    if (generation != session.get()) return@withLock null
                    recent[key] = bytes
                    if (recent.size > 8) recent.remove(recent.keys.first())
                }
                if (cached == null) runCatching {
                    val encrypted = encrypt(bytes.toByteString().base64()) ?: return@runCatching
                    val editor = disk()?.openEditor(key) ?: return@runCatching
                    try {
                        editor.data.toFile().writeText(encrypted)
                        if (generation == session.get()) editor.commit() else editor.abort()
                    } catch (e: Exception) {
                        editor.abort()
                        throw e
                    }
                }
                bytes
            }
        }
    }
}
