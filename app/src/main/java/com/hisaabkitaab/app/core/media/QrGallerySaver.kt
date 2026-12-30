package com.hisaabkitaab.app.core.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.hisaabkitaab.app.core.security.SecurityValidators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Downloads a signed payment QR image and saves it directly into the device Gallery
 * (`Pictures/Hisaab Kitaab/`) as a crisp white-backed PNG so eSewa, Khalti by IME,
 * and Nepali banking apps can immediately pick and scan it from Gallery.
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
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(outFile.absolutePath),
                        arrayOf("image/png"),
                        null,
                    )
                }
            } finally {
                pngBitmap.recycle()
            }

            fileName
        }
    }
}
