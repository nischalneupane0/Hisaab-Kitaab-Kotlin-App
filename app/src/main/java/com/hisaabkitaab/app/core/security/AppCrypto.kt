package com.hisaabkitaab.app.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed AES-256-GCM encryption utility powered by AndroidKeyStore (API 24+).
 *
 * Used to encrypt authentication tokens, user profiles, and offline financial caches at rest
 * with zero third-party dependency overhead. Every encryption call generates a fresh 96-bit
 * random IV and authenticates ciphertext with a 128-bit GCM tag.
 */
object AppCrypto {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "hk_master_aes_gcm_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128
    internal const val ENCRYPTED_PREFIX = "enc:v1:"

    private val secureRandom = SecureRandom()

    @Volatile
    private var cachedKey: SecretKey? = null

    fun isEncrypted(value: String?): Boolean =
        value != null && value.startsWith(ENCRYPTED_PREFIX)

    /**
     * Encrypts [plaintext] using the hardware-backed AndroidKeyStore AES-256-GCM key.
     * Returns null only if the platform Keystore is unavailable.
     */
    fun encryptString(plaintext: String): String? = runCatching {
        val key = getOrCreateKey()
        encryptWithKey(plaintext, key, useKeystoreIv = true)
    }.getOrNull()

    /**
     * Decrypts an `"enc:v1:..."` value produced by [encryptString].
     * Returns null if tampered, corrupted, or the key was invalidated.
     */
    fun decryptString(encoded: String): String? = runCatching {
        if (!isEncrypted(encoded)) return@runCatching null
        val key = getOrCreateKey()
        decryptWithKey(encoded, key)
    }.getOrNull()

    /**
     * Transparently reads encrypted values and upgrades any legacy plaintext value from
     * earlier app versions to encrypted storage on first read (zero forced logouts).
     */
    fun decryptOrMigrate(
        stored: String?,
        onMigrated: (encryptedValue: String) -> Unit,
    ): String? {
        if (stored.isNullOrEmpty()) return null
        if (isEncrypted(stored)) {
            return decryptString(stored)
        }
        // Legacy plaintext entry from pre-v1.2.7: re-encrypt immediately in place
        encryptString(stored)?.let(onMigrated)
        return stored
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        cachedKey?.let { return it }
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) {
            cachedKey = existing
            return existing
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey().also { cachedKey = it }
    }

    /**
     * Pure JVM-testable AES-GCM encryption helper.
     * On AndroidKeyStore keys, `randomizedEncryptionRequired = true` requires the Keystore
     * provider to generate the IV internally; for raw JVM [SecretKey] tests, we supply a
     * fresh [SecureRandom] 12-byte IV.
     */
    internal fun encryptWithKey(
        plaintext: String,
        key: SecretKey,
        useKeystoreIv: Boolean = false,
    ): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val iv: ByteArray
        if (useKeystoreIv) {
            cipher.init(Cipher.ENCRYPT_MODE, key)
            iv = cipher.iv
        } else {
            iv = ByteArray(GCM_IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        }

        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        val b64 = Base64.getEncoder().encodeToString(combined)
        return "$ENCRYPTED_PREFIX$b64"
    }

    internal fun decryptWithKey(encoded: String, key: SecretKey): String? {
        if (!isEncrypted(encoded)) return null
        return runCatching {
            val payload = encoded.removePrefix(ENCRYPTED_PREFIX)
            val combined = Base64.getDecoder().decode(payload)
            if (combined.size <= GCM_IV_LENGTH_BYTES + (GCM_TAG_LENGTH_BITS / 8)) {
                return@runCatching null
            }
            val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
            val ciphertext = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            val plainBytes = cipher.doFinal(ciphertext)
            String(plainBytes, Charsets.UTF_8)
        }.getOrNull()
    }
}
