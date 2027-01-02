package com.hisaabkitaab.app.push

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.Spannable
import android.text.SpannableString
import android.text.style.StyleSpan
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.hisaabkitaab.app.HisaabKitaabApp
import com.hisaabkitaab.app.MainActivity
import com.hisaabkitaab.app.R
import com.hisaabkitaab.app.core.security.SecurityValidators
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Request
import java.util.concurrent.TimeUnit

class HisaabMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = application as? HisaabKitaabApp ?: return
        app.sessionStore.saveFcmToken(token)
        if (app.sessionStore.getAccessToken().isNullOrBlank()) return

        serviceScope.launch {
            runCatching {
                app.apiClient.registerDeviceToken(platform = "ANDROID_FCM", endpointOrToken = token)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val app = application as? HisaabKitaabApp ?: return

        // Ignore pushes if the user is signed out on this device
        if (app.sessionStore.getAccessToken().isNullOrBlank()) return

        val data = message.data
        val groupId = data["groupId"].orEmpty()
        val type = data["type"].orEmpty().ifBlank { "GROUP_ACTIVITY" }
        val title = data["title"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.title
            ?: "Hisaab Kitaab"
        val body = data["body"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.body
            ?: "New activity in your group"
        val actorName = data["actorName"]?.takeIf { it.isNotBlank() }
        val actorAvatarUrl = data["actorAvatarUrl"]?.takeIf { it.isNotBlank() }
        val targetTab = if (type == "SETTLEMENT_PENDING") "pending" else data["targetTab"]?.takeIf { it.isNotBlank() }
            ?: HisaabPushManager.targetTabForType(type)
        val expenseId = data["expenseId"]?.takeIf { it.isNotBlank() }
        val receiptId = data["receiptId"]?.takeIf { it.isNotBlank() }
            ?: data["settlementId"]?.takeIf { type == "SETTLEMENT_PENDING" && it.isNotBlank() }
        val notificationIdKey = data["notificationId"]?.takeIf { it.isNotBlank() }
            ?: "${groupId}_${System.currentTimeMillis()}"

        // Suppress duplicate OS tray notification if user is actively viewing this exact group on screen
        if (HisaabPushManager.isViewingGroup(groupId)) {
            LedgerSound.playInApp(this, type, notificationIdKey)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        HisaabPushManager.ensureNotificationChannels(this)
        if (!LedgerSound.alerts.claim(notificationIdKey)) return

        val channelId = HisaabPushManager.channelForType(type)
        val avatarBitmap = loadCircularAvatarBitmap(app, actorAvatarUrl, actorName ?: title)
        val styledBody = buildBoldActorText(body, actorName)

        val notifId = notificationIdKey.hashCode()
        val tapIntent = Intent(this, MainActivity::class.java).apply {
            action = "com.hisaabkitaab.app.OPEN_PUSH_$notifId"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (groupId.isNotBlank()) putExtra(HisaabPushManager.EXTRA_GROUP_ID, groupId)
            putExtra(HisaabPushManager.EXTRA_TARGET_TAB, targetTab)
            if (expenseId != null) putExtra(HisaabPushManager.EXTRA_EXPENSE_ID, expenseId)
            if (receiptId != null) putExtra(HisaabPushManager.EXTRA_RECEIPT_ID, receiptId)
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            notifId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val groupKey = if (groupId.isNotBlank()) "hk_group_$groupId" else "hk_general"
        val accentCrimson = AndroidColor.parseColor("#A61C2B")

        // Redacted lock-screen version prevents leaking rupee amounts or member names while locked
        val publicPlaceholder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_hisaab)
            .setColor(accentCrimson)
            .setContentTitle("Hisaab Kitaab")
            .setContentText("New group activity")
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_hisaab)
            .setColor(accentCrimson)
            .setContentTitle(title)
            .setContentText(styledBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(styledBody))
            .setLargeIcon(avatarBitmap)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicPlaceholder)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_LIGHTS or NotificationCompat.DEFAULT_VIBRATE)
            .setSound(LedgerSound.uri(this))
            .setOnlyAlertOnce(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setGroup(groupKey)
            .setContentIntent(pendingIntent)
            .build()

        val manager = NotificationManagerCompat.from(this)
        manager.notify(notifId, notification)

        // Post/update group summary so multiple group notifications stack neatly in the shade
        if (groupId.isNotBlank()) {
            val summaryId = groupKey.hashCode()
            val summary = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.drawable.ic_stat_hisaab)
                .setColor(accentCrimson)
                .setContentTitle("Hisaab Kitaab")
                .setContentText("New group activity")
                .setGroup(groupKey)
                .setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                .setSilent(true)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
            manager.notify(summaryId, summary)
        }
    }

    private fun buildBoldActorText(body: String, actorName: String?): CharSequence {
        val clean = actorName?.trim() ?: return body
        val idx = body.indexOf(clean)
        if (idx < 0) return body
        return SpannableString(body).apply {
            setSpan(
                StyleSpan(Typeface.BOLD),
                idx,
                idx + clean.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
    }

    private fun loadCircularAvatarBitmap(
        app: HisaabKitaabApp,
        avatarUrl: String?,
        fallbackLabel: String,
    ): Bitmap {
        val sizePx = (48 * resources.displayMetrics.density).toInt().coerceIn(96, 192)
        val resolvedUrl = app.apiClient.resolveAssetUrl(avatarUrl)
        if (!resolvedUrl.isNullOrBlank() && SecurityValidators.isHttpsUrl(resolvedUrl)) {
            val downloaded = runCatching {
                val quickClient = app.apiClient.imageHttpClient.newBuilder()
                    .connectTimeout(2500, TimeUnit.MILLISECONDS)
                    .readTimeout(2500, TimeUnit.MILLISECONDS)
                    .build()
                val req = Request.Builder().url(resolvedUrl).get().build()
                quickClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val body = res.body ?: return@use null
                    val contentLen = body.contentLength()
                    if (contentLen > 2L * 1024L * 1024L) return@use null
                    val bytes = body.bytes()
                    if (bytes.size > 2 * 1024 * 1024) return@use null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }.getOrNull()

            if (downloaded != null) {
                val circular = cropToCircle(downloaded, sizePx)
                if (circular != downloaded) downloaded.recycle()
                return circular
            }
        }
        return createInitialsAvatar(fallbackLabel, sizePx)
    }

    private fun cropToCircle(source: Bitmap, sizePx: Int): Bitmap {
        val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = sizePx / 2f

        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawCircle(radius, radius, radius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)

        val minDim = minOf(source.width, source.height)
        val left = (source.width - minDim) / 2
        val top = (source.height - minDim) / 2
        val srcRect = Rect(left, top, left + minDim, top + minDim)
        val dstRect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
        canvas.drawBitmap(source, srcRect, dstRect, paint)
        return output
    }

    private fun createInitialsAvatar(label: String, sizePx: Int): Bitmap {
        val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#8C1622")
        }
        val radius = sizePx / 2f
        canvas.drawCircle(radius, radius, radius, bgPaint)

        val initials = label.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "HK" }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = sizePx * 0.42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val textY = radius - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(initials, radius, textY, textPaint)
        return output
    }
}
