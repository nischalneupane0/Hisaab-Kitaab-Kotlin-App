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

    @Test
    fun `parses github markdown release notes into clean bullet points`() {
        val md = """
            ## What's New in v1.1.7

            - **In-App Updater:** Downloads `Hisaab-Kitaab.apk` with **live progress** and *Install*.
            - **Cleaner Popups:** Removed redundant icons from [GroupDialogs](https://example.com).

            **APK:** `Hisaab-Kitaab-v1.1.7.apk` (12.2 MB)
            **SHA-256:** `abcdef1234`
        """.trimIndent()

        val points = AppUpdateChecker.parseReleaseNotes(md)
        assertEquals(2, points.size)
        assertEquals("In-App Updater", points[0].heading)
        assertEquals("Downloads Hisaab-Kitaab.apk with live progress and Install.", points[0].detail)
        assertEquals("Cleaner Popups", points[1].heading)
        assertEquals("Removed redundant icons from GroupDialogs.", points[1].detail)
    }
}
