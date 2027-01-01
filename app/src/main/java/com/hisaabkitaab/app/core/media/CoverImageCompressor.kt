package com.hisaabkitaab.app.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Compressed output ready to upload directly to `PUT /api/v1/groups/:groupId/cover`.
 */
data class CompressedCoverImage(
    val bytes: ByteArray,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val quality: Int,
) {
    val sizeBytes: Int get() = bytes.size

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CompressedCoverImage) return false
        return bytes.contentEquals(other.bytes) &&
            mimeType == other.mimeType &&
            width == other.width &&
            height == other.height &&
            quality == other.quality
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + quality
        return result
    }
}

/**
 * Pure binary-search quality selection result (JVM-unit-testable without Android framework).
 */
internal data class QualitySearchOutcome<T>(
    val payload: T,
    val sizeBytes: Int,
    val quality: Int,
    val withinSoftTarget: Boolean,
)

/**
 * High-quality, low-footprint in-app cover photo compressor.
 *
 * Strategy:
 * 1. Renders the user's cropped region into an ARGB_8888 8:3 banner (1080x405 — crisp on 3x
 *    displays with zero RGB_565 gradient banding).
 * 2. Encodes using lossy WebP (30-45% smaller than JPEG at equal or better perceptual sharpness,
 *    natively accepted by the Hisaab Kitaab API) with automatic JPEG fallback.
 * 3. Runs a fast adaptive quality search (starting at Q=84) to find the highest quality that
 *    fits comfortably under 140 KB (hard cap 200 KB vs. the 600 KB API ceiling).
 * 4. For unusually dense/noisy photos that still exceed 200 KB at Q=62, smoothly steps down once
 *    to 900x338 and re-optimizes so uploads always stay fast and reliable.
 */
object CoverImageCompressor {
    const val PRIMARY_WIDTH = 1080
    const val PRIMARY_HEIGHT = 405
    const val FALLBACK_WIDTH = 900
    const val FALLBACK_HEIGHT = 338
    const val COVER_ASPECT_RATIO = PRIMARY_WIDTH.toFloat() / PRIMARY_HEIGHT.toFloat()

    const val SOFT_TARGET_BYTES = 140 * 1024 // Ideal crisp cover budget (~60-140 KB)
    const val HARD_MAX_BYTES = 200 * 1024    // Trigger gentle resolution step-down above 200 KB

    const val QR_PRIMARY_MAX_EDGE = 960
    const val QR_FALLBACK_MAX_EDGE = 768
    const val QR_CROP_PRIMARY_SIZE = 900
    const val QR_CROP_FALLBACK_SIZE = 720
    const val QR_SOFT_TARGET_BYTES = 110 * 1024 // Crisp scannable QR target (~30-110 KB)
    const val QR_HARD_MAX_BYTES = 180 * 1024    // Well below the 260 KB API ceiling

    const val PROOF_PRIMARY_MAX_EDGE = 1280
    const val PROOF_FALLBACK_MAX_EDGE = 960
    const val PROOF_SOFT_TARGET_BYTES = 130 * 1024 // Crisp readable transaction screenshot (~50-130 KB)
    const val PROOF_HARD_MAX_BYTES = 240 * 1024    // Well below the 280 KB API ceiling

    const val AVATAR_PRIMARY_SIZE = 512
    const val AVATAR_FALLBACK_SIZE = 384
    const val AVATAR_SOFT_TARGET_BYTES = 55 * 1024 // Crisp compressed profile photo (~18-55 KB)
    const val AVATAR_HARD_MAX_BYTES = 100 * 1024   // Well below the 140 KB API ceiling

    private const val PRIMARY_MAX_QUALITY = 84
    private const val PRIMARY_MIN_QUALITY = 62
    private const val FALLBACK_MAX_QUALITY = 80
    private const val FALLBACK_MIN_QUALITY = 56
    private const val QR_MAX_QUALITY = 86
    private const val QR_MIN_QUALITY = 64

    /**
     * Compresses an already-decoded QR bitmap while preserving its full original aspect ratio
     * (no cropping), rendering onto a pure white quiet zone under 110 KB WebP.
     */
    suspend fun compressPaymentQrBitmap(source: Bitmap): CompressedCoverImage? = withContext(Dispatchers.IO) {
        runCatching {
            if (source.isRecycled) return@runCatching null
            val (w1, h1) = computeScaledDimensions(source.width, source.height, QR_PRIMARY_MAX_EDGE)
            val primaryQr = renderQrBitmap(source, w1, h1)
            val primaryResult = try {
                compressBitmapAdaptive(
                    bitmap = primaryQr,
                    minQuality = QR_MIN_QUALITY,
                    maxQuality = QR_MAX_QUALITY,
                    softTargetBytes = QR_SOFT_TARGET_BYTES,
                )
            } finally {
                primaryQr.recycle()
            }

            if (primaryResult != null && primaryResult.sizeBytes <= QR_HARD_MAX_BYTES) {
                return@runCatching primaryResult
            }

            val (w2, h2) = computeScaledDimensions(source.width, source.height, QR_FALLBACK_MAX_EDGE)
            val fallbackQr = renderQrBitmap(source, w2, h2)
            val fallbackResult = try {
                compressBitmapAdaptive(
                    bitmap = fallbackQr,
                    minQuality = 58,
                    maxQuality = 82,
                    softTargetBytes = QR_SOFT_TARGET_BYTES,
                )
            } finally {
                fallbackQr.recycle()
            }

            fallbackResult ?: primaryResult
        }.getOrNull()
    }

    /**
     * Silently compresses an optional payment screenshot proof for Settle Up without cropping
     * (preserves tall phone screenshot aspect ratio so reference IDs & amounts stay crisp).
     */
    suspend fun compressPaymentProofUri(
        context: Context,
        uri: Uri,
    ): CompressedCoverImage? = withContext(Dispatchers.IO) {
        runCatching {
            val decoded = decodeOrientedBitmapForQr(context, uri, maxDecodeDim = 1800)
                ?: return@runCatching null
            try {
                val (w1, h1) = computeScaledDimensions(decoded.width, decoded.height, PROOF_PRIMARY_MAX_EDGE)
                val primaryProof = renderQrBitmap(decoded, w1, h1)
                val primaryResult = try {
                    compressBitmapAdaptive(
                        bitmap = primaryProof,
                        minQuality = 60,
                        maxQuality = 84,
                        softTargetBytes = PROOF_SOFT_TARGET_BYTES,
                    )
                } finally {
                    primaryProof.recycle()
                }

                if (primaryResult != null && primaryResult.sizeBytes <= PROOF_HARD_MAX_BYTES) {
                    return@runCatching primaryResult
                }

                val (w2, h2) = computeScaledDimensions(decoded.width, decoded.height, PROOF_FALLBACK_MAX_EDGE)
                val fallbackProof = renderQrBitmap(decoded, w2, h2)
                val fallbackResult = try {
                    compressBitmapAdaptive(
                        bitmap = fallbackProof,
                        minQuality = 56,
                        maxQuality = 80,
                        softTargetBytes = PROOF_SOFT_TARGET_BYTES,
                    )
                } finally {
                    fallbackProof.recycle()
                }

                fallbackResult ?: primaryResult
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
        }.getOrNull()
    }

    /**
     * Crops a user-framed 1:1 square QR region from [source] and silently compresses it on
     * [Dispatchers.IO] into a crisp white-backed WebP (or JPEG fallback) under 110 KB.
     */
    suspend fun cropAndCompressQrFromTransform(
        source: Bitmap,
        totalScale: Float,
        cropSizePx: Float,
        offsetX: Float,
        offsetY: Float,
    ): CompressedCoverImage? = withContext(Dispatchers.IO) {
        runCatching {
            if (source.isRecycled || totalScale <= 0f) return@runCatching null
            val bounds = computeCropPixelBounds(
                bitmapWidth = source.width,
                bitmapHeight = source.height,
                totalScale = totalScale,
                cropWidthPx = cropSizePx,
                cropHeightPx = cropSizePx,
                offsetX = offsetX,
                offsetY = offsetY,
            ) ?: return@runCatching null
            val srcRect = Rect(bounds[0], bounds[1], bounds[2], bounds[3])

            val primaryQr = renderQrCroppedBitmap(source, srcRect, QR_CROP_PRIMARY_SIZE)
            val primaryResult = try {
                compressBitmapAdaptive(
                    bitmap = primaryQr,
                    minQuality = QR_MIN_QUALITY,
                    maxQuality = QR_MAX_QUALITY,
                    softTargetBytes = QR_SOFT_TARGET_BYTES,
                )
            } finally {
                primaryQr.recycle()
            }

            if (primaryResult != null && primaryResult.sizeBytes <= QR_HARD_MAX_BYTES) {
                return@runCatching primaryResult
            }

            val fallbackQr = renderQrCroppedBitmap(source, srcRect, QR_CROP_FALLBACK_SIZE)
            val fallbackResult = try {
                compressBitmapAdaptive(
                    bitmap = fallbackQr,
                    minQuality = 58,
                    maxQuality = 82,
                    softTargetBytes = QR_SOFT_TARGET_BYTES,
                )
            } finally {
                fallbackQr.recycle()
            }

            fallbackResult ?: primaryResult
        }.getOrNull()
    }

    /**
     * Crops a user-framed 1:1 square profile photo from [source] and compresses it on
     * [Dispatchers.IO] into a crisp WebP avatar (512x512 primary, <= 55 KB soft target).
     */
    suspend fun cropAndCompressAvatarFromTransform(
        source: Bitmap,
        totalScale: Float,
        cropSizePx: Float,
        offsetX: Float,
        offsetY: Float,
    ): CompressedCoverImage? = withContext(Dispatchers.IO) {
        runCatching {
            if (source.isRecycled || totalScale <= 0f) return@runCatching null
            val bounds = computeCropPixelBounds(
                bitmapWidth = source.width,
                bitmapHeight = source.height,
                totalScale = totalScale,
                cropWidthPx = cropSizePx,
                cropHeightPx = cropSizePx,
                offsetX = offsetX,
                offsetY = offsetY,
            ) ?: return@runCatching null
            val srcRect = Rect(bounds[0], bounds[1], bounds[2], bounds[3])

            val primaryAvatar = renderQrCroppedBitmap(source, srcRect, AVATAR_PRIMARY_SIZE)
            val primaryResult = try {
                compressBitmapAdaptive(
                    bitmap = primaryAvatar,
                    minQuality = 58,
                    maxQuality = 86,
                    softTargetBytes = AVATAR_SOFT_TARGET_BYTES,
                )
            } finally {
                primaryAvatar.recycle()
            }

            if (primaryResult != null && primaryResult.sizeBytes <= AVATAR_HARD_MAX_BYTES) {
                return@runCatching primaryResult
            }

            val fallbackAvatar = renderQrCroppedBitmap(source, srcRect, AVATAR_FALLBACK_SIZE)
            val fallbackResult = try {
                compressBitmapAdaptive(
                    bitmap = fallbackAvatar,
                    minQuality = 54,
                    maxQuality = 80,
                    softTargetBytes = AVATAR_SOFT_TARGET_BYTES,
                )
            } finally {
                fallbackAvatar.recycle()
            }

            fallbackResult ?: primaryResult
        }.getOrNull()
    }

    private fun renderQrCroppedBitmap(
        source: Bitmap,
        srcRect: Rect,
        targetSize: Int,
    ): Bitmap {
        val output = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, srcRect, Rect(0, 0, targetSize, targetSize), paint)
        return output
    }

    /**
     * Pure JVM-testable proportional resize math that preserves full aspect ratio
     * while capping the longest edge at [maxEdge].
     */
    internal fun computeScaledDimensions(srcWidth: Int, srcHeight: Int, maxEdge: Int): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0 || maxEdge <= 0) return 1 to 1
        val largest = max(srcWidth, srcHeight)
        if (largest <= maxEdge) return srcWidth to srcHeight
        val scale = maxEdge.toFloat() / largest.toFloat()
        return (srcWidth * scale).roundToInt().coerceAtLeast(1) to
            (srcHeight * scale).roundToInt().coerceAtLeast(1)
    }

    /**
     * Compresses any user payment QR photo (eSewa, Khalti by IME, Bank) from [uri] on [Dispatchers.IO].
     *
     * Preserves the full aspect ratio and scannable quiet zone on a pure white backdrop,
     * keeping every QR module razor-sharp while shrinking multi-MB screenshots down to ~30-110 KB WebP.
     */
    suspend fun compressPaymentQrUri(
        context: Context,
        uri: Uri,
    ): CompressedCoverImage? = withContext(Dispatchers.IO) {
        runCatching {
            val decoded = decodeOrientedBitmapForQr(context, uri, maxDecodeDim = 1600)
                ?: return@runCatching null
            try {
                val (w1, h1) = computeScaledDimensions(decoded.width, decoded.height, QR_PRIMARY_MAX_EDGE)
                val primaryQr = renderQrBitmap(decoded, w1, h1)
                val primaryResult = try {
                    compressBitmapAdaptive(
                        bitmap = primaryQr,
                        minQuality = QR_MIN_QUALITY,
                        maxQuality = QR_MAX_QUALITY,
                        softTargetBytes = QR_SOFT_TARGET_BYTES,
                    )
                } finally {
                    primaryQr.recycle()
                }

                if (primaryResult != null && primaryResult.sizeBytes <= QR_HARD_MAX_BYTES) {
                    return@runCatching primaryResult
                }

                val (w2, h2) = computeScaledDimensions(decoded.width, decoded.height, QR_FALLBACK_MAX_EDGE)
                val fallbackQr = renderQrBitmap(decoded, w2, h2)
                val fallbackResult = try {
                    compressBitmapAdaptive(
                        bitmap = fallbackQr,
                        minQuality = 58,
                        maxQuality = 82,
                        softTargetBytes = QR_SOFT_TARGET_BYTES,
                    )
                } finally {
                    fallbackQr.recycle()
                }

                fallbackResult ?: primaryResult
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
        }.getOrNull()
    }

    private fun decodeOrientedBitmapForQr(
        context: Context,
        uri: Uri,
        maxDecodeDim: Int,
    ): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val (tw, th) = computeScaledDimensions(info.size.width, info.size.height, maxDecodeDim)
                if (tw != info.size.width || th != info.size.height) {
                    decoder.setTargetSize(tw, th)
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (max(bounds.outWidth / (sample * 2), bounds.outHeight / (sample * 2)) >= maxDecodeDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }
    }

    private fun renderQrBitmap(
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap {
        val output = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        // Crisp white backdrop preserves QR contrast and quiet zone even for transparent PNGs
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(
            source,
            Rect(0, 0, source.width, source.height),
            Rect(0, 0, targetWidth, targetHeight),
            paint,
        )
        return output
    }

    /**
     * Crops [source] to [srcRect] and compresses it on [Dispatchers.IO] into an optimized
     * WebP (or JPEG fallback) banner ready for upload.
     */
    suspend fun cropAndCompress(
        source: Bitmap,
        srcRect: Rect,
    ): CompressedCoverImage? = withContext(Dispatchers.IO) {
        runCatching {
            if (source.isRecycled || srcRect.width() <= 0 || srcRect.height() <= 0) {
                return@runCatching null
            }

            // Pass 1: Crisp 1080x405 ARGB_8888 banner
            val primaryBanner = renderBanner(source, srcRect, PRIMARY_WIDTH, PRIMARY_HEIGHT)
            val primaryResult = try {
                compressBitmapAdaptive(
                    bitmap = primaryBanner,
                    minQuality = PRIMARY_MIN_QUALITY,
                    maxQuality = PRIMARY_MAX_QUALITY,
                )
            } finally {
                primaryBanner.recycle()
            }

            if (primaryResult != null && primaryResult.sizeBytes <= HARD_MAX_BYTES) {
                return@runCatching primaryResult
            }

            // Pass 2 (extreme high-detail fallback): Gently step down to 900x338 and re-optimize
            val fallbackBanner = renderBanner(source, srcRect, FALLBACK_WIDTH, FALLBACK_HEIGHT)
            val fallbackResult = try {
                compressBitmapAdaptive(
                    bitmap = fallbackBanner,
                    minQuality = FALLBACK_MIN_QUALITY,
                    maxQuality = FALLBACK_MAX_QUALITY,
                )
            } finally {
                fallbackBanner.recycle()
            }

            fallbackResult ?: primaryResult
        }.getOrNull()
    }

    /**
     * Pure JVM-testable crop-rect math that maps the interactive cropper's zoom and pan offsets
     * back to exact source bitmap pixel bounds `[left, top, right, bottom]`.
     */
    internal fun computeCropPixelBounds(
        bitmapWidth: Int,
        bitmapHeight: Int,
        totalScale: Float,
        cropWidthPx: Float,
        cropHeightPx: Float,
        offsetX: Float,
        offsetY: Float,
    ): IntArray? {
        if (bitmapWidth <= 0 || bitmapHeight <= 0 || totalScale <= 0f) return null

        val bmpW = bitmapWidth.toFloat()
        val bmpH = bitmapHeight.toFloat()

        val srcW = (cropWidthPx / totalScale).coerceIn(1f, bmpW)
        val srcH = (cropHeightPx / totalScale).coerceIn(1f, bmpH)
        val srcLeft = ((bmpW - srcW) / 2f - (offsetX / totalScale))
            .coerceIn(0f, (bmpW - srcW).coerceAtLeast(0f))
        val srcTop = ((bmpH - srcH) / 2f - (offsetY / totalScale))
            .coerceIn(0f, (bmpH - srcH).coerceAtLeast(0f))

        val left = srcLeft.roundToInt().coerceIn(0, bitmapWidth - 1)
        val top = srcTop.roundToInt().coerceIn(0, bitmapHeight - 1)
        val right = (srcLeft + srcW).roundToInt().coerceIn(left + 1, bitmapWidth)
        val bottom = (srcTop + srcH).roundToInt().coerceIn(top + 1, bitmapHeight)
        return intArrayOf(left, top, right, bottom)
    }

    /**
     * Convenience wrapper computing [srcRect] from interactive cropper transform parameters.
     */
    suspend fun cropAndCompressFromTransform(
        source: Bitmap,
        totalScale: Float,
        cropWidthPx: Float,
        cropHeightPx: Float,
        offsetX: Float,
        offsetY: Float,
    ): CompressedCoverImage? {
        if (source.isRecycled || totalScale <= 0f) return null
        val bounds = computeCropPixelBounds(
            bitmapWidth = source.width,
            bitmapHeight = source.height,
            totalScale = totalScale,
            cropWidthPx = cropWidthPx,
            cropHeightPx = cropHeightPx,
            offsetX = offsetX,
            offsetY = offsetY,
        ) ?: return null
        return cropAndCompress(source, Rect(bounds[0], bounds[1], bounds[2], bounds[3]))
    }

    private fun renderBanner(
        source: Bitmap,
        srcRect: Rect,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap {
        val output = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        // Neutral dark backdrop prevents transparent PNGs from producing harsh black/artifact borders
        canvas.drawColor(Color.rgb(24, 18, 18))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(source, srcRect, Rect(0, 0, targetWidth, targetHeight), paint)
        return output
    }

    @Suppress("DEPRECATION")
    private fun preferredWebpFormat(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }

    private fun compressBitmapAdaptive(
        bitmap: Bitmap,
        minQuality: Int,
        maxQuality: Int,
        softTargetBytes: Int = SOFT_TARGET_BYTES,
    ): CompressedCoverImage? {
        val webpFormat = preferredWebpFormat()

        val webpOutcome = selectOptimalQuality(
            minQuality = minQuality,
            maxQuality = maxQuality,
            softTargetBytes = softTargetBytes,
            encode = { q -> encodeBitmap(bitmap, webpFormat, q) },
            sizeOf = { it.size },
        )

        if (webpOutcome != null && webpOutcome.sizeBytes > 0) {
            return CompressedCoverImage(
                bytes = webpOutcome.payload,
                mimeType = "image/webp",
                width = bitmap.width,
                height = bitmap.height,
                quality = webpOutcome.quality,
            )
        }

        // Fallback to JPEG if WebP encoding is unavailable on an exotic device ROM
        val jpegOutcome = selectOptimalQuality(
            minQuality = minQuality,
            maxQuality = maxQuality,
            softTargetBytes = softTargetBytes,
            encode = { q -> encodeBitmap(bitmap, Bitmap.CompressFormat.JPEG, q) },
            sizeOf = { it.size },
        ) ?: return null

        return CompressedCoverImage(
            bytes = jpegOutcome.payload,
            mimeType = "image/jpeg",
            width = bitmap.width,
            height = bitmap.height,
            quality = jpegOutcome.quality,
        )
    }

    private fun encodeBitmap(
        bitmap: Bitmap,
        format: Bitmap.CompressFormat,
        quality: Int,
    ): ByteArray? {
        val out = ByteArrayOutputStream()
        val ok = runCatching { bitmap.compress(format, quality, out) }.getOrDefault(false)
        if (!ok || out.size() == 0) return null
        return out.toByteArray()
    }

    /**
     * Finds the highest quality in [minQuality..maxQuality] whose encoded size is <= [softTargetBytes].
     *
     * - Fast path: tests [maxQuality] first; if already under budget, finishes in a single encode.
     * - Otherwise binary searches [minQuality..(maxQuality - 1)] in <= 5 probes so we preserve
     *   the maximum visual sharpness possible within the size budget.
     * - If even [minQuality] exceeds [softTargetBytes], returns the [minQuality] result with
     *   `withinSoftTarget = false` so the caller can decide whether to accept or downscale.
     */
    internal fun <T> selectOptimalQuality(
        minQuality: Int,
        maxQuality: Int,
        softTargetBytes: Int,
        encode: (Int) -> T?,
        sizeOf: (T) -> Int,
    ): QualitySearchOutcome<T>? {
        require(minQuality in 1..maxQuality && maxQuality <= 100)

        // 1. Fast path: highest quality first
        val topPayload = encode(maxQuality) ?: return null
        val topSize = sizeOf(topPayload)
        if (topSize <= softTargetBytes) {
            return QualitySearchOutcome(
                payload = topPayload,
                sizeBytes = topSize,
                quality = maxQuality,
                withinSoftTarget = true,
            )
        }

        // 2. Check lower bound before binary searching
        val floorPayload = encode(minQuality) ?: return QualitySearchOutcome(
            payload = topPayload,
            sizeBytes = topSize,
            quality = maxQuality,
            withinSoftTarget = false,
        )
        val floorSize = sizeOf(floorPayload)
        if (floorSize > softTargetBytes) {
            return QualitySearchOutcome(
                payload = floorPayload,
                sizeBytes = floorSize,
                quality = minQuality,
                withinSoftTarget = false,
            )
        }

        // 3. Binary search between (minQuality + 1) and (maxQuality - 1) for the sharpest fit
        var bestPayload: T = floorPayload
        var bestSize = floorSize
        var bestQuality = minQuality

        var lo = minQuality + 1
        var hi = maxQuality - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val candidate = encode(mid)
            if (candidate == null) {
                hi = mid - 1
                continue
            }
            val candidateSize = sizeOf(candidate)
            if (candidateSize <= softTargetBytes) {
                bestPayload = candidate
                bestSize = candidateSize
                bestQuality = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }

        return QualitySearchOutcome(
            payload = bestPayload,
            sizeBytes = bestSize,
            quality = bestQuality,
            withinSoftTarget = true,
        )
    }
}
