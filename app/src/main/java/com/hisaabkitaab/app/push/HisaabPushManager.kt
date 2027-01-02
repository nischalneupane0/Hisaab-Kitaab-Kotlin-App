package com.hisaabkitaab.app.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.hisaabkitaab.app.data.local.SessionStore
import com.hisaabkitaab.app.data.remote.ApiClient
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

object HisaabPushManager {
    const val CHANNEL_EXPENSES = "hk_expenses_ledger"
    const val CHANNEL_SETTLEMENTS = "hk_settlements_ledger"
    const val CHANNEL_REMINDERS = "hk_reminders_ledger"
    const val CHANNEL_GROUP_ACTIVITY = "hk_group_activity_ledger"
    const val CHANNEL_DOWNLOADS = "hk_downloads"

    const val EXTRA_GROUP_ID = "hk_extra_group_id"
    const val EXTRA_TARGET_TAB = "hk_extra_target_tab"
    const val EXTRA_EXPENSE_ID = "hk_extra_expense_id"
    const val EXTRA_RECEIPT_ID = "hk_extra_receipt_id"

    fun targetTabForType(type: String): String = when {
        type == "EXPENSE_DELETED" || type == "GROUP_RENAMED" || type == "GROUP_UPDATED" -> "activity"
        type == "DEBT_REMINDER" -> "plan"
        type == "SETTLEMENT_PENDING" -> "pending"
        type.startsWith("SETTLEMENT_") -> "settlements"
        type.startsWith("MEMBER_") || type == "ADDED_TO_GROUP" -> "members"
        else -> "expenses"
    }

    private val activeGroupId = AtomicReference<String?>(null)

    fun setActiveGroup(groupId: String?) {
        activeGroupId.set(groupId)
    }

    fun isViewingGroup(groupId: String?): Boolean {
        if (groupId.isNullOrBlank()) return false
        return activeGroupId.get() == groupId
    }

    fun channelForType(type: String): String = when {
        type.startsWith("EXPENSE_") -> CHANNEL_EXPENSES
        type.startsWith("SETTLEMENT_") -> CHANNEL_SETTLEMENTS
        type == "DEBT_REMINDER" -> CHANNEL_REMINDERS
        else -> CHANNEL_GROUP_ACTIVITY
    }

    fun ensureNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val channels = listOf(
            NotificationChannel(
                CHANNEL_EXPENSES,
                "Expenses",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Alerts when someone adds, edits, or removes a group expense."
                enableVibration(true)
            },
            NotificationChannel(
                CHANNEL_SETTLEMENTS,
                "Settlements & Receipts",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Payment confirmations, pending settlements, and verified receipts."
                enableVibration(true)
            },
            NotificationChannel(
                CHANNEL_REMINDERS,
                "Payment Reminders",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Friendly reminders from friends to settle balances."
                enableVibration(true)
            },
            NotificationChannel(
                CHANNEL_GROUP_ACTIVITY,
                "Group Activity",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "New members joining, group renames, and cover updates."
            },
        )
        // Android fixes a channel's sound at creation. Carry over mute and custom choices on upgrade.
        channels.forEach { channel ->
            val previous = nm.getNotificationChannel(channel.id.removeSuffix("_ledger"))
            if (previous != null) {
                channel.importance = previous.importance
                channel.enableVibration(previous.shouldVibrate())
            }
            val sound = when {
                previous == null -> LedgerSound.uri(context)
                previous.sound == android.provider.Settings.System.DEFAULT_NOTIFICATION_URI -> LedgerSound.uri(context)
                else -> previous.sound
            }
            channel.setSound(sound, LedgerSound.attributes)
        }
        val downloadsChannel = NotificationChannel(
            CHANNEL_DOWNLOADS,
            "Downloads",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Notifications when payment QRs are saved to your Gallery."
            enableVibration(true)
        }
        nm.createNotificationChannels(channels + downloadsChannel)
    }

    private fun isFirebaseConfigured(context: Context): Boolean {
        return runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    }

    private suspend fun fetchFcmToken(context: Context): String? {
        if (!isFirebaseConfigured(context)) return null
        return runCatching {
            suspendCancellableCoroutine<String?> { cont ->
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        if (cont.isActive) cont.resume(token?.takeIf { it.isNotBlank() })
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }.getOrNull()
    }

    suspend fun syncTokenWithBackend(
        context: Context,
        api: ApiClient,
        sessionStore: SessionStore,
    ) {
        if (sessionStore.getAccessToken().isNullOrBlank()) return
        val token = fetchFcmToken(context) ?: return
        sessionStore.saveFcmToken(token)
        runCatching {
            api.registerDeviceToken(platform = "ANDROID_FCM", endpointOrToken = token)
        }
    }

    suspend fun unregisterTokenOnLogout(
        context: Context,
        api: ApiClient,
        sessionStore: SessionStore,
    ) {
        val token = sessionStore.getFcmToken() ?: fetchFcmToken(context)
        if (!token.isNullOrBlank()) {
            runCatching { api.unregisterDeviceToken(token) }
        }
        sessionStore.clearFcmToken()
    }
}
