package com.hisaabkitaab.app.push

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationManagerCompat
import com.hisaabkitaab.app.R

internal class RecentAlerts {
    private val ids = linkedSetOf<String>()

    @Synchronized
    fun claim(id: String?): Boolean {
        if (id.isNullOrEmpty()) return true
        if (!ids.add(id)) return false
        if (ids.size > 128) ids.remove(ids.first())
        return true
    }
}

internal object LedgerSound {
    val alerts = RecentAlerts()
    val attributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    // Resource names remain stable across Android releases even when numeric IDs change.
    fun uri(context: Context): Uri = Uri.parse("android.resource://${context.packageName}/raw/ledger")

    private var player: MediaPlayer? = null

    fun playInApp(context: Context, type: String, notificationId: String?) {
        val app = context.applicationContext
        Handler(Looper.getMainLooper()).post {
            if (!alerts.claim(notificationId)) return@post
            val audio = app.getSystemService(AudioManager::class.java) ?: return@post
            if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL ||
                audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION) == 0 ||
                !NotificationManagerCompat.from(app).areNotificationsEnabled()
            ) return@post
            val manager = app.getSystemService(NotificationManager::class.java) ?: return@post
            if (manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return@post
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = manager.getNotificationChannel(HisaabPushManager.channelForType(type))
                if (channel != null && (channel.sound == null || channel.importance < NotificationManager.IMPORTANCE_DEFAULT)) {
                    return@post
                }
            }
            if (player != null) return@post
            val sound = runCatching {
                MediaPlayer.create(app, R.raw.ledger, attributes, AudioManager.AUDIO_SESSION_ID_GENERATE)
            }.getOrNull() ?: return@post
            player = sound
            fun release() {
                if (player === sound) {
                    player = null
                    sound.release()
                }
            }
            sound.setOnCompletionListener { release() }
            sound.setOnErrorListener { _, _, _ -> release(); true }
            runCatching { sound.start() }.onFailure { release() }
        }
    }
}
