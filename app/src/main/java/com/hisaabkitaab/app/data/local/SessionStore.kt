package com.hisaabkitaab.app.data.local

import android.content.Context
import com.hisaabkitaab.app.HisaabKitaabApp
import com.hisaabkitaab.app.core.security.AppCrypto
import com.hisaabkitaab.app.data.model.UserDto

class SessionStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences("hk_session_prefs", Context.MODE_PRIVATE)
    }
    private val json get() = HisaabKitaabApp.sharedJson

    @Volatile
    private var memoryAccessToken: String? = null
    @Volatile
    private var tokenLoaded: Boolean = false

    fun warmUp() {
        getAccessToken()
        getCachedUser()
    }

    fun getAccessToken(): String? {
        if (tokenLoaded) return memoryAccessToken
        val stored = prefs.getString(KEY_ACCESS_TOKEN, null)
        val plain = AppCrypto.decryptOrMigrate(stored) { encrypted ->
            prefs.edit().putString(KEY_ACCESS_TOKEN, encrypted).apply()
        }
        memoryAccessToken = plain
        tokenLoaded = true
        return plain
    }

    fun saveAccessToken(token: String) {
        memoryAccessToken = token
        tokenLoaded = true
        val encrypted = AppCrypto.encryptString(token) ?: return
        prefs.edit().putString(KEY_ACCESS_TOKEN, encrypted).apply()
    }

    fun getCachedUser(): UserDto? {
        val stored = prefs.getString(KEY_CACHED_USER, null) ?: return null
        val raw = AppCrypto.decryptOrMigrate(stored) { encrypted ->
            prefs.edit().putString(KEY_CACHED_USER, encrypted).apply()
        } ?: return null
        return runCatching { json.decodeFromString<UserDto>(raw) }.getOrNull()
    }

    fun saveCachedUser(user: UserDto) {
        val encoded = json.encodeToString(UserDto.serializer(), user)
        val encrypted = AppCrypto.encryptString(encoded) ?: return
        prefs.edit().putString(KEY_CACHED_USER, encrypted).apply()
    }

    fun clearAuth() {
        memoryAccessToken = null
        tokenLoaded = true
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_CACHED_USER)
            .remove(KEY_FCM_TOKEN)
            .apply()
    }

    fun getThemeMode(): String = prefs.getString(KEY_THEME, "system") ?: "system"

    fun setThemeMode(mode: String) {
        prefs.edit().putString(KEY_THEME, mode).apply()
    }

    fun getCalendarSystem(): String = prefs.getString(KEY_CALENDAR, "BS") ?: "BS"

    fun setCalendarSystem(cal: String) {
        prefs.edit().putString(KEY_CALENDAR, cal).apply()
    }

    fun getFcmToken(): String? {
        val stored = prefs.getString(KEY_FCM_TOKEN, null) ?: return null
        return AppCrypto.decryptOrMigrate(stored) { encrypted ->
            prefs.edit().putString(KEY_FCM_TOKEN, encrypted).apply()
        }
    }

    fun saveFcmToken(token: String) {
        val encrypted = AppCrypto.encryptString(token) ?: return
        prefs.edit().putString(KEY_FCM_TOKEN, encrypted).apply()
    }

    fun clearFcmToken() {
        prefs.edit().remove(KEY_FCM_TOKEN).apply()
    }

    companion object {
        private const val KEY_ACCESS_TOKEN = "hk_access_token"
        private const val KEY_CACHED_USER = "hk_cached_user"
        private const val KEY_THEME = "hk_theme"
        private const val KEY_CALENDAR = "hk_calendar"
        private const val KEY_FCM_TOKEN = "hk_fcm_token"
    }
}
