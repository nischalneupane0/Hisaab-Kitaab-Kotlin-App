package com.hisaabkitaab.app.core.media

import android.Manifest
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.hisaabkitaab.app.R
import com.hisaabkitaab.app.core.security.SecurityValidators
import com.hisaabkitaab.app.push.HisaabPushManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Downloads a signed payment QR image, saves it into the device Gallery
 * (`Pictures/Hisaab Kitaab/`) as a crisp white-backed PNG, and posts a system
 * notification that opens the saved image directly in the device's image viewer.
 */
object QrGallerySaver {
    private const val MAX_DOWNLOAD_BYTES = 2 * 1024 * 1024

    suspend fun saveQrToGallery(
        context: Context,
        imageHttpClient: OkHttpClient,
        qrImageUrl: String?,
        displayName: String,
        methodLabel: String,
        cachedBytes: ByteArray? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = if (cachedBytes != null && cachedBytes.isNotEmpty()) {
                cachedBytes
            } else {
                if (qrImageUrl.isNullOrBlank() || !SecurityValidators.isHttpsUrl(qrImageUrl)) {
                    throw IOException("Invalid QR image link.")
                }

                val req = Request.Builder().url(qrImageUrl).get().build()
                imageHttpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        throw IOException("Could not download QR (HTTP ${res.code}).")
                    }
                    val body = res.body ?: throw IOException("Empty QR image response.")
                    if (body.contentLength() > MAX_DOWNLOAD_BYTES) {
                        throw IOException("QR image is unexpectedly large.")
                    }
                    val bytes = body.bytes()
                    if (bytes.isEmpty() || bytes.size > MAX_DOWNLOAD_BYTES) {
                        throw IOException("Invalid QR image payload.")
                    }
                    bytes
                }
            }

            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: throw IOException("Could not decode QR image.")

            // Re-render onto a clean white PNG so every banking/wallet gallery scanner reads it reliably
            val pngBitmap = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(pngBitmap)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(decoded, 0f, 0f, null)
            } finally {
                decoded.recycle()
            }

            val safeName = displayName.trim().replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifBlank { "Friend" }
            val safeMethod = methodLabel.trim().replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifBlank { "QR" }
            val fileName = "HisaabKitaab_${safeName}_${safeMethod}_QR_${System.currentTimeMillis() % 10000}.png"

            var savedUri: Uri? = null
            var previewBitmap: Bitmap? = null
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Hisaab Kitaab")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: throw IOException("Unable to access phone Gallery.")

                    try {
                        resolver.openOutputStream(uri)?.use { out ->
                            if (!pngBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                                throw IOException("Failed to save QR image.")
                            }
                        } ?: throw IOException("Unable to write QR image.")

                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                        savedUri = uri
                    } catch (e: Exception) {
                        resolver.delete(uri, null, null)
                        throw e
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val picturesDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "Hisaab Kitaab",
                    ).apply { mkdirs() }
                    val outFile = File(picturesDir, fileName)
                    FileOutputStream(outFile).use { out ->
                        if (!pngBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                            throw IOException("Failed to save QR image.")
                        }
                    }
                    savedUri = scanSavedImageUri(context, outFile)
                        ?: runCatching {
                            FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                outFile,
                            )
                        }.getOrNull()
                }

                previewBitmap = createNotificationPreview(pngBitmap)
            } finally {
                pngBitmap.recycle()
            }

            try {
                if (savedUri != null) {
                    postDownloadNotification(
                        context = context,
                        savedUri = savedUri,
                        displayName = displayName,
                        methodLabel = methodLabel,
                        previewBitmap = previewBitmap,
                    )
                }
            } finally {
                previewBitmap?.recycle()
            }

            fileName
        }
    }

    private suspend fun scanSavedImageUri(context: Context, file: File): Uri? =
        suspendCancellableCoroutine { cont ->
            MediaScannerConnection.scanFile(
                context,
                arrayOf(file.absolutePath),
                arrayOf("image/png"),
            ) { _, uri ->
                if (cont.isActive) cont.resume(uri)
            }
        }

    private fun createNotificationPreview(source: Bitmap): Bitmap? = runCatching {
        val maxDim = 512
        val largest = max(source.width, source.height)
        if (largest <= maxDim) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            val ratio = maxDim.toFloat() / largest.toFloat()
            Bitmap.createScaledBitmap(
                source,
                (source.width * ratio).roundToInt().coerceAtLeast(1),
                (source.height * ratio).roundToInt().coerceAtLeast(1),
                true,
            )
        }
    }.getOrNull()

    private fun postDownloadNotification(
        context: Context,
        savedUri: Uri,
        displayName: String,
        methodLabel: String,
        previewBitmap: Bitmap?,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        HisaabPushManager.ensureNotificationChannels(context)

        val notifId = ("qr_download_${savedUri}_${System.currentTimeMillis()}").hashCode()
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(savedUri, "image/png")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            viewIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val cleanName = displayName.trim().ifBlank { "Payment" }
        val cleanMethod = methodLabel.trim().ifBlank { "QR" }
        val title = "$cleanName's $cleanMethod QR downloaded"
        val body = "Tap to open in Gallery"

        val builder = NotificationCompat.Builder(context, HisaabPushManager.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_stat_hisaab)
            .setColor(Color.parseColor("#A61C2B"))
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (previewBitmap != null) {
            builder
                .setLargeIcon(previewBitmap)
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(previewBitmap)
                        .bigLargeIcon(null as Bitmap?),
                )
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        }
    }
}
