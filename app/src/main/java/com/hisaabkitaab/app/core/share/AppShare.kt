package com.hisaabkitaab.app.core.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.R
import java.io.File

internal object AppShare {
    // The landing page resolves the latest signed APK when the recipient opens it.
    val message = "Let’s use Hisaab Kitaab to split expenses and see who owes what.\n\n" +
        "Download the latest Android app here\n${BuildConfig.API_BASE_URL.trimEnd('/')}/app"

    fun chooser(context: Context): Intent {
        val title = context.getString(R.string.app_name)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TITLE, title)
            putExtra(Intent.EXTRA_TEXT, message)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Keep a plain, clickable link even when the target ignores the preview.
                runCatching { previewIcon(context) }.getOrNull()?.let { uri ->
                    clipData = ClipData.newUri(context.contentResolver, title, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        }
        return Intent.createChooser(send, "Share $title")
    }

    private fun previewIcon(context: Context): Uri {
        val file = File(context.cacheDir, "share/hisaab-kitaab.png")
        file.parentFile?.mkdirs()
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val logo = checkNotNull(ContextCompat.getDrawable(context, R.drawable.ic_hisaab_logo))
        logo.setBounds(0, 0, bitmap.width, bitmap.height)
        logo.draw(Canvas(bitmap))
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
}
