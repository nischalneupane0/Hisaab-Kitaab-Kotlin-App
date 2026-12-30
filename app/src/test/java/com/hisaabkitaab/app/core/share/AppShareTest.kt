package com.hisaabkitaab.app.core.share

import com.hisaabkitaab.app.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppShareTest {
    @Test
    fun sharesOneLatestDownloadLinkIndependentOfInstalledVersion() {
        val message = AppShare.message
        assertTrue(message.contains("Hisaab Kitaab"))
        assertFalse(message.contains(BuildConfig.VERSION_NAME))
        val links = Regex("https://\\S+").findAll(message).map { it.value }.toList()
        assertEquals(listOf("${BuildConfig.API_BASE_URL.trimEnd('/')}/app"), links)
    }
}
