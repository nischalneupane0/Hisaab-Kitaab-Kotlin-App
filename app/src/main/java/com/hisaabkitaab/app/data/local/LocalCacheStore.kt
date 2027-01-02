package com.hisaabkitaab.app.data.local

import android.content.Context
import android.util.Base64
import coil.Coil
import com.hisaabkitaab.app.HisaabKitaabApp
import com.hisaabkitaab.app.core.security.AppCrypto
import com.hisaabkitaab.app.core.security.SecurityValidators
import com.hisaabkitaab.app.data.model.ExpenseDto
import com.hisaabkitaab.app.data.model.BalanceBreakdown
import com.hisaabkitaab.app.data.model.GroupDetailResponse
import com.hisaabkitaab.app.data.model.GroupSummaryDto
import com.hisaabkitaab.app.data.model.NotificationDto
import com.hisaabkitaab.app.data.model.PaymentQrDto
import com.hisaabkitaab.app.data.model.SettlementDto
import com.hisaabkitaab.app.data.remote.ApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.Request
import java.io.File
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
 * Two-tier (in-memory + encrypted disk) Stale-While-Revalidate cache so Dashboard and Group screens
 * render in 0 ms on open while silently refreshing fresh data in the background.
 *
 * All financial group data, balances, expenses, and notifications persisted to disk are
 * AES-256-GCM encrypted using AndroidKeyStore via [AppCrypto].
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
    @Volatile
    private var memoryPaymentQrs: List<PaymentQrDto>? = null
    private val memoryBundles = ConcurrentHashMap<String, CachedGroupBundle>()
    private val memoryMemberQrs = ConcurrentHashMap<String, List<PaymentQrDto>>()
    private val memoryQrImages = ConcurrentHashMap<String, ByteArray>()
    private val qrCacheDir: File by lazy { File(appContext.filesDir, "qr_cache") }
    internal val paymentProofs = PaymentProofCache(disk = { Coil.imageLoader(appContext).diskCache })

    fun warmUp() {
        getGroups()
        getNotifications()
    }

    private fun readEncrypted(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return AppCrypto.decryptOrMigrate(stored) { encrypted ->
            prefs.edit().putString(key, encrypted).apply()
        }
    }

    private fun writeEncryptedAsync(key: String, plaintext: String) {
        ioScope.launch {
            val encrypted = AppCrypto.encryptString(plaintext) ?: return@launch
            prefs.edit().putString(key, encrypted).apply()
        }
    }

    fun getGroups(): List<GroupSummaryDto>? {
        memoryGroups?.let { return it }
        val raw = readEncrypted(KEY_GROUPS) ?: return null
        val parsed = runCatching {
            json.decodeFromString(ListSerializer(GroupSummaryDto.serializer()), raw)
        }.getOrNull()
        if (parsed != null) memoryGroups = sortGroupsWithPins(parsed)
        return memoryGroups
    }

    fun saveGroups(groups: List<GroupSummaryDto>) {
        val sorted = sortGroupsWithPins(groups)
        memoryGroups = sorted
        // Offload JSON serialization, encryption & disk write off the Main UI thread
        ioScope.launch {
            val encoded = runCatching {
                json.encodeToString(ListSerializer(GroupSummaryDto.serializer()), sorted)
            }.getOrNull() ?: return@launch
            val encrypted = AppCrypto.encryptString(encoded) ?: return@launch
            prefs.edit().putString(KEY_GROUPS, encrypted).apply()
        }
    }

    fun patchGroupPin(groupId: String, isPinned: Boolean, pinnedAt: String?) {
        val current = getGroups() ?: return
        val updated = current.map { group ->
            if (group.id == groupId) group.copy(isPinned = isPinned, pinnedAt = pinnedAt) else group
        }
        saveGroups(updated)
    }

    /**
     * Immediately updates a user's avatarUrl inside all cached group bundles so their new profile
     * photo appears across group headers, member lists, expenses, and settlements right away
     * without performing disk decryption on the Main UI thread.
     */
    fun patchUserAvatarInCachedGroups(userId: String, avatarUrl: String?) {
        // 1. Patch hot in-memory bundles immediately on caller thread (zero I/O)
        val patchedIds = HashSet<String>()
        for ((gid, bundle) in memoryBundles.entries) {
            var changed = false
            val updatedMembers = bundle.detail.members.map { m ->
                if (m.userId == userId && m.avatarUrl != avatarUrl) {
                    changed = true
                    m.copy(avatarUrl = avatarUrl)
                } else {
                    m
                }
            }
            if (changed) {
                patchedIds += gid
                saveGroupBundle(gid, bundle.copy(detail = bundle.detail.copy(members = updatedMembers)))
            }
        }
        // 2. Patch any remaining cold disk-cached bundles asynchronously on IO
        ioScope.launch {
            val allGroupIds = getGroups()?.map { it.id }.orEmpty()
            for (gid in allGroupIds) {
                if (gid in patchedIds) continue
                val bundle = getGroupBundle(gid) ?: continue
                var changed = false
                val updatedMembers = bundle.detail.members.map { m ->
                    if (m.userId == userId && m.avatarUrl != avatarUrl) {
                        changed = true
                        m.copy(avatarUrl = avatarUrl)
                    } else {
                        m
                    }
                }
                if (changed) {
                    saveGroupBundle(gid, bundle.copy(detail = bundle.detail.copy(members = updatedMembers)))
                }
            }
        }
    }

    fun getGroupBundle(groupId: String): CachedGroupBundle? {
        memoryBundles[groupId]?.let { return it }
        val raw = readEncrypted("$KEY_GROUP_PREFIX$groupId") ?: return null
        val parsed = runCatching {
            json.decodeFromString(CachedGroupBundle.serializer(), raw)
        }.getOrNull()
        if (parsed != null) memoryBundles[groupId] = parsed
        return parsed
    }

    fun saveGroupBundle(groupId: String, bundle: CachedGroupBundle) {
        memoryBundles[groupId] = bundle
        // Offload JSON serialization, encryption & disk write off the Main UI thread
        ioScope.launch {
            val encoded = runCatching {
                json.encodeToString(CachedGroupBundle.serializer(), bundle)
            }.getOrNull() ?: return@launch
            val encrypted = AppCrypto.encryptString(encoded) ?: return@launch
            if (memoryBundles[groupId] === bundle) {
                prefs.edit().putString("$KEY_GROUP_PREFIX$groupId", encrypted).apply()
            }
        }
    }

    fun getNotifications(): CachedNotifications? {
        memoryNotifications?.let { return it }
        val raw = readEncrypted(KEY_NOTIFICATIONS) ?: return null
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
            writeEncryptedAsync(KEY_NOTIFICATIONS, encoded)
        }
    }

    /**
     * Quietly prefetches up to 6 active groups into the encrypted disk cache in the background
     * while online so every group's expenses, balances, and receipts can be viewed smoothly offline.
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

    fun getBreakdown(groupId: String): BalanceBreakdown? {
        val raw = readEncrypted("balance_$groupId") ?: return null
        return runCatching { json.decodeFromString(BalanceBreakdown.serializer(), raw) }.getOrNull()
    }

    fun saveBreakdown(data: BalanceBreakdown) {
        val raw = json.encodeToString(BalanceBreakdown.serializer(), data)
        val encrypted = AppCrypto.encryptString(raw) ?: return
        prefs.edit().putString("balance_${data.groupId}", encrypted).apply()
    }

    fun invalidateGroupBundle(groupId: String) {
        memoryBundles.remove(groupId)
        prefs.edit().remove("$KEY_GROUP_PREFIX$groupId").remove("balance_$groupId").apply()
    }

    fun removeGroup(groupId: String) {
        invalidateGroupBundle(groupId)
        val current = getGroups()
        if (current != null) {
            saveGroups(current.filterNot { it.id == groupId })
        }
    }

    fun getMyPaymentQrs(): List<PaymentQrDto>? {
        memoryPaymentQrs?.let { return it }
        val raw = readEncrypted(KEY_PAYMENT_QRS) ?: return null
        val parsed = runCatching {
            json.decodeFromString(ListSerializer(PaymentQrDto.serializer()), raw)
        }.getOrNull()
        if (parsed != null) memoryPaymentQrs = parsed
        return parsed
    }

    fun saveMyPaymentQrs(qrs: List<PaymentQrDto>) {
        memoryPaymentQrs = qrs
        ioScope.launch {
            val encoded = runCatching {
                json.encodeToString(ListSerializer(PaymentQrDto.serializer()), qrs)
            }.getOrNull() ?: return@launch
            writeEncryptedAsync(KEY_PAYMENT_QRS, encoded)
        }
    }

    fun getMemberPaymentQrs(groupId: String, memberId: String): List<PaymentQrDto>? {
        val key = "${groupId}_$memberId"
        memoryMemberQrs[key]?.let { return it }
        val raw = readEncrypted("$KEY_MEMBER_QR_PREFIX$key") ?: return null
        val parsed = runCatching {
            json.decodeFromString(ListSerializer(PaymentQrDto.serializer()), raw)
        }.getOrNull()
        if (parsed != null) memoryMemberQrs[key] = parsed
        return parsed
    }

    fun saveMemberPaymentQrs(groupId: String, memberId: String, qrs: List<PaymentQrDto>) {
        val key = "${groupId}_$memberId"
        memoryMemberQrs[key] = qrs
        ioScope.launch {
            val encoded = runCatching {
                json.encodeToString(ListSerializer(PaymentQrDto.serializer()), qrs)
            }.getOrNull() ?: return@launch
            writeEncryptedAsync("$KEY_MEMBER_QR_PREFIX$key", encoded)
        }
    }

    private fun qrSafeFile(cacheKey: String): File {
        val safe = cacheKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(qrCacheDir, "$safe.qrenc")
    }

    /**
     * Reads an AES-256-GCM encrypted QR image blob from local storage so QRs render in 0 ms
     * even in full offline / airplane mode after app restarts.
     */
    fun getQrImageBytes(cacheKey: String, expectedVersion: String? = null): ByteArray? {
        val storedVer = prefs.getString("$KEY_QR_VER_PREFIX$cacheKey", null)
        if (!expectedVersion.isNullOrBlank() && storedVer != null && storedVer != expectedVersion) {
            return null
        }
        memoryQrImages[cacheKey]?.let { return it }
        val file = qrSafeFile(cacheKey)
        if (!file.exists()) return null
        val decoded = runCatching {
            val cipherText = file.readText(Charsets.UTF_8)
            val b64 = AppCrypto.decryptString(cipherText) ?: return@runCatching null
            Base64.decode(b64, Base64.NO_WRAP)
        }.getOrNull()
        if (decoded != null && decoded.isNotEmpty()) {
            memoryQrImages[cacheKey] = decoded
        }
        return decoded
    }

    fun saveQrImageBytes(cacheKey: String, version: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        memoryQrImages[cacheKey] = bytes
        ioScope.launch {
            runCatching {
                qrCacheDir.mkdirs()
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                val encrypted = AppCrypto.encryptString(b64) ?: return@runCatching
                qrSafeFile(cacheKey).writeText(encrypted, Charsets.UTF_8)
                prefs.edit().putString("$KEY_QR_VER_PREFIX$cacheKey", version).apply()
            }
        }
    }

    fun removeQrImage(cacheKey: String) {
        memoryQrImages.remove(cacheKey)
        ioScope.launch {
            runCatching { qrSafeFile(cacheKey).delete() }
            prefs.edit().remove("$KEY_QR_VER_PREFIX$cacheKey").apply()
        }
    }

    /**
     * Returns locally cached QR bytes if up-to-date, otherwise downloads over HTTPS via
     * [ApiClient.imageHttpClient], encrypts to disk, and returns the bytes.
     */
    suspend fun ensureQrImageCached(
        api: ApiClient,
        cacheKey: String,
        version: String,
        qrUrl: String?,
    ): ByteArray? = withContext(Dispatchers.IO) {
        getQrImageBytes(cacheKey, expectedVersion = version)?.let { return@withContext it }
        val fullUrl = api.resolveAssetUrl(qrUrl)
        if (fullUrl.isNullOrBlank() || !SecurityValidators.isHttpsUrl(fullUrl)) {
            return@withContext getQrImageBytes(cacheKey)
        }
        val fetched = runCatching {
            val req = Request.Builder().url(fullUrl).get().build()
            api.imageHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val body = res.body ?: return@use null
                if (body.contentLength() > 2L * 1024L * 1024L) return@use null
                val bytes = body.bytes()
                bytes.takeIf { it.isNotEmpty() && it.size <= 2 * 1024 * 1024 }
            }
        }.getOrNull()

        if (fetched != null) {
            saveQrImageBytes(cacheKey, version, fetched)
            return@withContext fetched
        }
        getQrImageBytes(cacheKey)
    }

    /**
     * Quietly prefetches the signed-in user's own payment QRs (metadata + encrypted image bytes)
     * in the background while online so My Payment QRs is always viewable offline.
     */
    fun prefetchMyPaymentQrs(api: ApiClient) {
        ioScope.launch {
            runCatching {
                val res = api.listMyPaymentQrs()
                saveMyPaymentQrs(res.qrs)
                for (qr in res.qrs) {
                    val key = "my_${qr.method.uppercase()}"
                    ensureQrImageCached(api, key, qr.updatedAt, qr.qrUrl)
                }
            }
        }
    }

    fun clearAll() {
        memoryGroups = null
        memoryNotifications = null
        memoryPaymentQrs = null
        memoryBundles.clear()
        memoryMemberQrs.clear()
        memoryQrImages.clear()
        paymentProofs.clearMemory()
        prefs.edit().clear().apply()
        ioScope.launch {
            runCatching { qrCacheDir.deleteRecursively() }
        }
    }

    companion object {
        private const val KEY_GROUPS = "groups_list"
        private const val KEY_NOTIFICATIONS = "notifications_bundle"
        private const val KEY_PAYMENT_QRS = "my_payment_qrs"
        private const val KEY_GROUP_PREFIX = "group_bundle_"
        private const val KEY_MEMBER_QR_PREFIX = "member_qrs_"
        private const val KEY_QR_VER_PREFIX = "qr_img_ver_"

        fun sortGroupsWithPins(groups: List<GroupSummaryDto>): List<GroupSummaryDto> =
            groups.sortedWith(
                compareByDescending<GroupSummaryDto> { it.isPinned }
                    .thenByDescending { if (it.isPinned) it.pinnedAt.orEmpty() else "" }
                    .thenByDescending { it.createdAt }
            )
    }
}
