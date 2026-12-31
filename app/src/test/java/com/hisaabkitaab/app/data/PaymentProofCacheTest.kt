package com.hisaabkitaab.app.data

import coil.disk.DiskCache
import com.hisaabkitaab.app.core.security.AppCrypto
import com.hisaabkitaab.app.data.local.PaymentProof
import com.hisaabkitaab.app.data.local.PaymentProofCache
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator

@OptIn(coil.annotation.ExperimentalCoilApi::class)
class PaymentProofCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val url = "https://example.org/api/v1/settlement-proofs/a?v=123&exp=111&sig=first"
    private val proof = PaymentProof(url, "member1")
    private val bytes = byteArrayOf(1, 2, 3)

    @Test fun onlyRenewedLinksToTheSameVersionAndMemberShareAKey() {
        assertEquals(proof.key, proof.copy(url = url.replace("111", "222").replace("first", "second")).key)
        assertFalse(proof.key.contains("sig="))
        assertNotEquals(proof.key, proof.copy(memberId = "member2").key)
        assertNotEquals(proof.key, proof.copy(url = url.replace("123", "456")).key)
        assertNotEquals(proof.key, proof.copy(url = url.replace("/a?", "/b?")).key)
    }

    @Test fun previewAndViewerShareOneDownloadAndCanRetryFailures() = runBlocking {
        val cache = PaymentProofCache(disk = { null })
        val downloads = AtomicInteger()
        assertNull(cache.load(proof.key) { null })
        val opened = List(2) {
            async { cache.load(proof.key) { downloads.incrementAndGet(); bytes } }
        }.awaitAll()
        opened.forEach { assertArrayEquals(bytes, it) }
        assertEquals(1, downloads.get())
        assertArrayEquals(bytes, cache.peek(proof.key))
        cache.clearMemory()
        assertNull(cache.peek(proof.key))
    }

    @Test fun encryptedDiskEntrySurvivesMemoryEvictionAndCorruptionIsRepaired() = runBlocking {
        val disk = DiskCache.Builder().directory(folder.newFolder()).maxSizeBytes(1024 * 1024).build()
        val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val cache = PaymentProofCache(
            disk = { disk },
            encrypt = { AppCrypto.encryptWithKey(it, secret) },
            decrypt = { AppCrypto.decryptWithKey(it, secret) },
        )
        assertArrayEquals(bytes, cache.load(proof.key) { bytes })
        cache.clearMemory()
        disk.openSnapshot(proof.key)!!.use {
            assertTrue(AppCrypto.isEncrypted(it.data.toFile().readText()))
        }
        assertArrayEquals(bytes, cache.load(proof.key) { error("Unexpected network request") })
        cache.clearMemory()
        disk.openSnapshot(proof.key)!!.use { it.data.toFile().writeText("bad entry") }
        assertArrayEquals(bytes, cache.load(proof.key) { bytes })
        cache.clearMemory()
        assertArrayEquals(bytes, cache.load(proof.key) { error("Cache was not repaired") })
    }

    @Test fun signOutDuringDownloadDiscardsTheResult() = runBlocking {
        val cache = PaymentProofCache(disk = { null })
        assertNull(cache.load(proof.key) {
            cache.clearMemory()
            bytes
        })
        assertNull(cache.peek(proof.key))
    }
}
