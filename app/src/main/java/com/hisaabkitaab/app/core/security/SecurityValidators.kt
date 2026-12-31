package com.hisaabkitaab.app.core.security

import java.net.URI

/**
 * Strict input, URL, and navigation validators to prevent deep-link route injection,
 * cleartext downgrade, untrusted update download hosts, and oversized avatar fetches.
 */
object SecurityValidators {
    private val SAFE_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val SAFE_INVITE_CODE_REGEX = Regex("^[A-Za-z0-9_-]{4,32}$")
    private val ALLOWED_GROUP_TABS = setOf("expenses", "settlements", "pending", "plan", "members", "activity")

    private val TRUSTED_UPDATE_HOSTS = setOf(
        "hisaab-kitaab-api.hisaab-kitaab-nischal.workers.dev",
        "github.com",
        "api.github.com",
        "release-assets.githubusercontent.com",
        "objects.githubusercontent.com",
    )

    fun sanitizeEntityId(raw: String?): String? {
        val clean = raw?.trim() ?: return null
        return clean.takeIf { SAFE_ID_REGEX.matches(it) }
    }

    fun sanitizeInviteCode(raw: String?): String? {
        val clean = raw?.trim()?.uppercase() ?: return null
        return clean.takeIf { SAFE_INVITE_CODE_REGEX.matches(it) }
    }

    fun sanitizeGroupTab(raw: String?): String? {
        val clean = raw?.trim()?.lowercase() ?: return null
        return clean.takeIf { it in ALLOWED_GROUP_TABS }
    }

    fun isHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return runCatching {
            val uri = URI(url.trim())
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    /**
     * Ensures in-app APK update downloads only ever connect over HTTPS to our Cloudflare Edge
     * proxy or official GitHub Releases hosts.
     */
    fun isTrustedUpdateUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return runCatching {
            val uri = URI(url.trim())
            if (!uri.scheme.equals("https", ignoreCase = true)) return@runCatching false
            val host = uri.host?.lowercase() ?: return@runCatching false
            host in TRUSTED_UPDATE_HOSTS
        }.getOrDefault(false)
    }
}
