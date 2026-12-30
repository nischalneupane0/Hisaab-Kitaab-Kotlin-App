package com.hisaabkitaab.app.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {
    @Test
    fun `detects newer semantic versions across major minor and patch`() {
        assertTrue(AppUpdateChecker.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.1.0", "1.0.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.10.0", "1.2.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("2.0.0", "1.9.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.1.0.1", "1.1.0"))
    }

    @Test
    fun `rejects equal or older versions`() {
        assertFalse(AppUpdateChecker.isNewerVersion("v1.1.0", "1.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("1.0.0", "1.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v0.9.9", "1.0.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("", "1.0.0"))
    }

    @Test
    fun `normalizes version prefixes and prerelease tags`() {
        assertEquals("1.2.3", AppUpdateChecker.normalizeVersion("v1.2.3"))
        assertEquals("1.2.3", AppUpdateChecker.normalizeVersion("V1.2.3-beta.1"))
    }
}
