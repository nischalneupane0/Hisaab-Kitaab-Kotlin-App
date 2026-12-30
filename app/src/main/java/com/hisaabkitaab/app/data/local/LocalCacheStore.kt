package com.hisaabkitaab.app.data.local

import android.content.Context
import com.hisaabkitaab.app.HisaabKitaabApp
import com.hisaabkitaab.app.data.model.ExpenseDto
import com.hisaabkitaab.app.data.model.GroupDetailResponse
import com.hisaabkitaab.app.data.model.GroupSummaryDto
import com.hisaabkitaab.app.data.model.SettlementDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class CachedGroupBundle(
    val detail: GroupDetailResponse,
    val expenses: List<ExpenseDto>,
    val settlements: List<SettlementDto>,
    val cachedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Two-tier (in-memory + disk) Stale-While-Revalidate cache so Dashboard and Group screens
 * render in 0 ms on open while silently refreshing fresh data in the background.
 */
class LocalCacheStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences("hk_swr_cache", Context.MODE_PRIVATE)
    }
    private val json get() = HisaabKitaabApp.sharedJson
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var memoryGroups: List<GroupSummaryDto>? = null
    private val memoryBundles = ConcurrentHashMap<String, CachedGroupBundle>()

    fun warmUp() {
        getGroups()
    }

    fun getGroups(): List<GroupSummaryDto>? {
        memoryGroups?.let { return it }
        val raw = prefs.getString(KEY_GROUPS, null) ?: return null
        val parsed = runCatching {
            json.decodeFromString(ListSerializer(GroupSummaryDto.serializer()), raw)
        }.getOrNull()
        if (parsed != null) memoryGroups = parsed
        return parsed
    }

    fun saveGroups(groups: List<GroupSummaryDto>) {
        memoryGroups = groups
        // Offload JSON serialization & disk write off the Main UI thread so frames never drop
        ioScope.launch {
            val encoded = runCatching {
                json.encodeToString(ListSerializer(GroupSummaryDto.serializer()), groups)
            }.getOrNull() ?: return@launch
            prefs.edit().putString(KEY_GROUPS, encoded).apply()
        }
    }

    fun getGroupBundle(groupId: String): CachedGroupBundle? {
        memoryBundles[groupId]?.let { return it }
        val raw = prefs.getString("$KEY_GROUP_PREFIX$groupId", null) ?: return null
        val parsed = runCatching {
            json.decodeFromString(CachedGroupBundle.serializer(), raw)
        }.getOrNull()
        if (parsed != null) memoryBundles[groupId] = parsed
        return parsed
    }

    fun saveGroupBundle(groupId: String, bundle: CachedGroupBundle) {
        memoryBundles[groupId] = bundle
        // Offload JSON serialization & disk write off the Main UI thread so scrolling stays 60/120 fps
        ioScope.launch {
            val encoded = runCatching {
                json.encodeToString(CachedGroupBundle.serializer(), bundle)
            }.getOrNull() ?: return@launch
            prefs.edit().putString("$KEY_GROUP_PREFIX$groupId", encoded).apply()
        }
    }

    fun clearAll() {
        memoryGroups = null
        memoryBundles.clear()
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_GROUPS = "groups_list"
        private const val KEY_GROUP_PREFIX = "group_bundle_"
    }
}
