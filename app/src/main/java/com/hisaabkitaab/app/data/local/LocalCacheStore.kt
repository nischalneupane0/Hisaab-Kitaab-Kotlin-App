package com.hisaabkitaab.app.data.local

import android.content.Context
import com.hisaabkitaab.app.HisaabKitaabApp
import com.hisaabkitaab.app.data.model.ExpenseDto
import com.hisaabkitaab.app.data.model.GroupDetailResponse
import com.hisaabkitaab.app.data.model.GroupSummaryDto
import com.hisaabkitaab.app.data.model.NotificationDto
import com.hisaabkitaab.app.data.model.SettlementDto
import com.hisaabkitaab.app.data.remote.ApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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

@Serializable
data class CachedNotifications(
    val notifications: List<NotificationDto>,
    val unreadCount: Int,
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
    @Volatile
    private var memoryNotifications: CachedNotifications? = null
    private val memoryBundles = ConcurrentHashMap<String, CachedGroupBundle>()

    fun warmUp() {
        getGroups()
        getNotifications()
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

    fun getNotifications(): CachedNotifications? {
        memoryNotifications?.let { return it }
        val raw = prefs.getString(KEY_NOTIFICATIONS, null) ?: return null
        val parsed = runCatching {
            json.decodeFromString(CachedNotifications.serializer(), raw)
        }.getOrNull()
        if (parsed != null) memoryNotifications = parsed
        return parsed
    }

    fun saveNotifications(notifications: List<NotificationDto>, unreadCount: Int) {
        val item = CachedNotifications(notifications, unreadCount)
        memoryNotifications = item
        ioScope.launch {
            val encoded = runCatching {
                json.encodeToString(CachedNotifications.serializer(), item)
            }.getOrNull() ?: return@launch
            prefs.edit().putString(KEY_NOTIFICATIONS, encoded).apply()
        }
    }

    /**
     * Quietly prefetches up to 6 active groups into the disk cache in the background while online
     * so every group's expenses, balances, and receipts can be viewed smoothly offline.
     */
    fun prefetchGroupBundles(api: ApiClient, groupIds: List<String>) {
        if (groupIds.isEmpty()) return
        ioScope.launch {
            val now = System.currentTimeMillis()
            val freshThresholdMs = 10L * 60L * 1000L // skip groups cached < 10 min ago
            for (gid in groupIds.take(6)) {
                val existing = getGroupBundle(gid)
                if (existing != null && (now - existing.cachedAtMs) < freshThresholdMs) continue
                runCatching {
                    coroutineScope {
                        val d = async { api.getGroupDetail(gid) }
                        val e = async { api.listExpenses(gid) }
                        val s = async { api.listSettlements(gid) }
                        saveGroupBundle(gid, CachedGroupBundle(d.await(), e.await().expenses, s.await().settlements))
                    }
                }
            }
        }
    }

    fun removeGroup(groupId: String) {
        memoryBundles.remove(groupId)
        val current = getGroups()
        if (current != null) {
            saveGroups(current.filterNot { it.id == groupId })
        }
        ioScope.launch {
            prefs.edit().remove("$KEY_GROUP_PREFIX$groupId").apply()
        }
    }

    fun clearAll() {
        memoryGroups = null
        memoryNotifications = null
        memoryBundles.clear()
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_GROUPS = "groups_list"
        private const val KEY_NOTIFICATIONS = "notifications_bundle"
        private const val KEY_GROUP_PREFIX = "group_bundle_"
    }
}
