package com.hisaabkitaab.app.data.local

import android.content.Context
import com.hisaabkitaab.app.HisaabKitaabApp
import com.hisaabkitaab.app.data.model.UserDto

class SessionStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences("hk_session_prefs", Context.MODE_PRIVATE)
    }
    private val json get() = HisaabKitaabApp.sharedJson

    fun warmUp() {
        prefs.getString(KEY_ACCESS_TOKEN, null)
    }

    fun getAccessToken(): String? = prefs.getString(KEY_ACCESS_TOKEN, null)

    fun saveAccessToken(token: String) {
        prefs.edit().putString(KEY_ACCESS_TOKEN, token).apply()
    }

    fun getCachedUser(): UserDto? {
        val raw = prefs.getString(KEY_CACHED_USER, null) ?: return null
        return runCatching { json.decodeFromString<UserDto>(raw) }.getOrNull()
    }

    fun saveCachedUser(user: UserDto) {
        prefs.edit().putString(KEY_CACHED_USER, json.encodeToString(UserDto.serializer(), user)).apply()
    }

    fun clearAuth() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_CACHED_USER)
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

    fun getFcmToken(): String? = prefs.getString(KEY_FCM_TOKEN, null)

    fun saveFcmToken(token: String) {
        prefs.edit().putString(KEY_FCM_TOKEN, token).apply()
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
