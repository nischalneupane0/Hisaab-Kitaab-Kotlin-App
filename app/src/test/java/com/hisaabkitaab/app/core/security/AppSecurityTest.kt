package com.hisaabkitaab.app.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator

class AppSecurityTest {

    private fun testAesKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun `AES-256-GCM encrypt and decrypt roundtrip preserves UTF-8 financial data`() {
        val key = testAesKey()
        val secret = """{"token":"eyJhbGciOi...","group":"Pokhara Trip","amount":450000,"note":"खर्च"}"""

        val encrypted = AppCrypto.encryptWithKey(secret, key)
        assertTrue(AppCrypto.isEncrypted(encrypted))
        assertFalse(encrypted.contains("Pokhara Trip"))
        assertFalse(encrypted.contains("eyJhbGciOi"))

        val decrypted = AppCrypto.decryptWithKey(encrypted, key)
        assertEquals(secret, decrypted)
    }

    @Test
    fun `encrypting identical plaintext twice produces unique random IV ciphertexts`() {
        val key = testAesKey()
        val plain = "same-jwt-token-value"

        val c1 = AppCrypto.encryptWithKey(plain, key)
        val c2 = AppCrypto.encryptWithKey(plain, key)

        assertNotEquals(c1, c2)
        assertEquals(plain, AppCrypto.decryptWithKey(c1, key))
        assertEquals(plain, AppCrypto.decryptWithKey(c2, key))
    }

    @Test
    fun `tampered ciphertext or wrong key fails GCM authentication cleanly`() {
        val key1 = testAesKey()
        val key2 = testAesKey()
        val encrypted = AppCrypto.encryptWithKey("sensitive-payload", key1)

        // Wrong key must return null
        assertNull(AppCrypto.decryptWithKey(encrypted, key2))

        // Flip a character inside the base64 ciphertext
        val chars = encrypted.toCharArray()
        val idx = chars.lastIndex - 2
        chars[idx] = if (chars[idx] == 'A') 'B' else 'A'
        assertNull(AppCrypto.decryptWithKey(String(chars), key1))

        // Non-encrypted input returns null from decryptWithKey
        assertNull(AppCrypto.decryptWithKey("plaintext-not-encrypted", key1))
    }

    @Test
    fun `SecurityValidators blocks deep-link route traversal and malicious tabs`() {
        assertEquals("grp_123-abc", SecurityValidators.sanitizeEntityId("grp_123-abc"))
        assertNull(SecurityValidators.sanitizeEntityId("../admin"))
        assertNull(SecurityValidators.sanitizeEntityId("abc/def"))
        assertNull(SecurityValidators.sanitizeEntityId("abc?tab=members"))
        assertNull(SecurityValidators.sanitizeEntityId(""))

        assertEquals("K7M9P2", SecurityValidators.sanitizeInviteCode(" k7m9p2 "))
        assertNull(SecurityValidators.sanitizeInviteCode("../../etc"))
        assertNull(SecurityValidators.sanitizeInviteCode("ab"))

        assertEquals("settlements", SecurityValidators.sanitizeGroupTab("Settlements"))
        assertNull(SecurityValidators.sanitizeGroupTab("evil_tab"))
    }

    @Test
    fun `SecurityValidators allows only trusted HTTPS update hosts`() {
        assertTrue(
            SecurityValidators.isTrustedUpdateUrl(
                "https://hisaab-kitaab-api.hisaab-kitaab-nischal.workers.dev/api/v1/updates/download/v1.2.7"
            )
        )
        assertTrue(
            SecurityValidators.isTrustedUpdateUrl(
                "https://github.com/nischalneupane0/Hisaab-Kitaab-Kotlin-App/releases/download/v1.2.7/app.apk"
            )
        )
        assertTrue(
            SecurityValidators.isTrustedUpdateUrl(
                "https://release-assets.githubusercontent.com/some-asset"
            )
        )

        // Cleartext HTTP and untrusted domains must be rejected
        assertFalse(
            SecurityValidators.isTrustedUpdateUrl(
                "http://hisaab-kitaab-api.hisaab-kitaab-nischal.workers.dev/api/v1/updates/download/v1.2.7"
            )
        )
        assertFalse(SecurityValidators.isTrustedUpdateUrl("https://evil.example.com/fake.apk"))
        assertFalse(SecurityValidators.isTrustedUpdateUrl("file:///sdcard/evil.apk"))
        assertFalse(SecurityValidators.isHttpsUrl("http://example.com/avatar.jpg"))
        assertTrue(SecurityValidators.isHttpsUrl("https://lh3.googleusercontent.com/a/photo"))
    }
}
