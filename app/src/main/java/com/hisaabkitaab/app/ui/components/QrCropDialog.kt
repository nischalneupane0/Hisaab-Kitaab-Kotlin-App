package com.hisaabkitaab.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hisaabkitaab.app.core.media.CompressedCoverImage
import com.hisaabkitaab.app.core.media.CoverImageCompressor
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive pinch-to-zoom & drag-to-pan 1:1 square cropper for payment QRs
 * (eSewa, Khalti by IME, Bank Transfer). Uses [Modifier.requiredSize] so tall
 * screenshots are never squished and the cropped output matches the framed square 1:1.
 */
@Composable
fun QrCropDialog(
    imageUri: Uri,
    platformLabel: String,
    confirmLabel: String = "Upload QR",
    onDismiss: () -> Unit,
    onCropped: (CompressedCoverImage) -> Unit,
) {
    val hk = LocalHisaabColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(imageUri) { mutableStateOf<String?>(null) }
    var cropping by remember { mutableStateOf(false) }

    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var keepOriginal by remember(imageUri) { mutableStateOf(false) }
    var zoom by remember(imageUri) { mutableFloatStateOf(1f) }
    var offsetX by remember(imageUri) { mutableFloatStateOf(0f) }
    var offsetY by remember(imageUri) { mutableFloatStateOf(0f) }

    LaunchedEffect(imageUri) {
        loadError = null
        val loaded = loadOrientedQrBitmap(context, imageUri)
        if (loaded == null) {
            loadError = "Could not load the selected image. Please try another photo."
        } else {
            sourceBitmap = loaded
        }
    }

    val insetPx = with(LocalDensity.current) { 24.dp.toPx() }
    val cropSidePx = (min(stageSize.width, stageSize.height) - insetPx * 2f).coerceAtLeast(1f)

    val bmp = sourceBitmap
    val baseScale = if (bmp != null && cropSidePx > 1f) {
        max(cropSidePx / bmp.width.toFloat(), cropSidePx / bmp.height.toFloat())
    } else 1f

    fun clampOffsets(targetZoom: Float, rawX: Float, rawY: Float): Pair<Float, Float> {
        val b = sourceBitmap ?: return 0f to 0f
        val dispW = b.width * baseScale * targetZoom
        val dispH = b.height * baseScale * targetZoom
        val maxX = ((dispW - cropSidePx) / 2f).coerceAtLeast(0f)
        val maxY = ((dispH - cropSidePx) / 2f).coerceAtLeast(0f)
        return rawX.coerceIn(-maxX, maxX) to rawY.coerceIn(-maxY, maxY)
    }

    Dialog(
        onDismissRequest = { if (!cropping) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = hk.card,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 420.dp)
                .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Crop,
                            contentDescription = null,
                            tint = hk.crimsonText,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(
                                text = "Crop $platformLabel QR",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = hk.inkPrimary,
                            )
                            Text(
                                text = "Drag and pinch to frame the QR code",
                                fontSize = 11.5.sp,
                                color = hk.inkSecondary,
                            )
                        }
                    }

                    TextButton(
                        enabled = !cropping && !keepOriginal && bmp != null && (zoom != 1f || offsetX != 0f || offsetY != 0f),
                        onClick = {
                            zoom = 1f
                            offsetX = 0f
                            offsetY = 0f
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            Icons.Rounded.RestartAlt,
                            contentDescription = "Reset crop",
                            tint = if (!keepOriginal && (zoom != 1f || offsetX != 0f || offsetY != 0f)) hk.crimsonText else hk.inkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Reset",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (!keepOriginal && (zoom != 1f || offsetX != 0f || offsetY != 0f)) hk.crimsonText else hk.inkMuted,
                        )
                    }
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))

                // Mode Switcher: Crop 1:1 vs Original Size (no crop)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.card)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(hk.cardAlt)
                            .border(1.dp, hk.border, RoundedCornerShape(12.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(false to "Crop 1:1", true to "Original Size").forEach { (isOrig, label) ->
                            val selected = keepOriginal == isOrig
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (selected) hk.crimson else Color.Transparent)
                                    .clickable(enabled = !cropping) { keepOriginal = isOrig }
                                    .padding(vertical = 8.dp),
                            ) {
                                Icon(
                                    imageVector = if (isOrig) Icons.Rounded.CropFree else Icons.Rounded.Crop,
                                    contentDescription = null,
                                    tint = if (selected) Color.White else hk.inkPrimary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) Color.White else hk.inkPrimary,
                                )
                            }
                        }
                    }
                }

                // Stage (Full Original Preview OR Interactive 1:1 Square Cropper)
                if (keepOriginal) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(316.dp)
                            .background(Color(0xFF100E0E))
                            .padding(18.dp),
                    ) {
                        when {
                            loadError != null -> {
                                Text(loadError!!, color = Color.White, fontSize = 13.sp)
                            }
                            bmp == null -> {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                            }
                            else -> {
                                val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White)
                                        .padding(10.dp),
                                ) {
                                    Image(
                                        bitmap = imageBitmap,
                                        contentDescription = "Original QR preview",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                } else {
                // Interactive Square Crop Stage
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(316.dp)
                        .background(Color(0xFF100E0E))
                        .clipToBounds()
                        .onSizeChanged { stageSize = it }
                        .pointerInput(bmp, baseScale, cropSidePx) {
                            if (bmp == null) return@pointerInput
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                                val zoomRatio = if (zoom > 0f) nextZoom / zoom else 1f
                                val candidateX = offsetX * zoomRatio + pan.x
                                val candidateY = offsetY * zoomRatio + pan.y
                                val (clampedX, clampedY) = clampOffsets(nextZoom, candidateX, candidateY)
                                zoom = nextZoom
                                offsetX = clampedX
                                offsetY = clampedY
                            }
                        },
                ) {
                    when {
                        loadError != null -> {
                            Text(
                                text = loadError!!,
                                color = Color.White,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(20.dp),
                            )
                        }
                        bmp == null || stageSize.width == 0 || stageSize.height == 0 -> {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                        }
                        else -> {
                            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            val density = LocalDensity.current
                            val baseWidthDp = with(density) { (bmp.width * baseScale).toDp() }
                            val baseHeightDp = with(density) { (bmp.height * baseScale).toDp() }

                            Image(
                                bitmap = imageBitmap,
                                contentDescription = "QR crop preview",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .requiredSize(width = baseWidthDp, height = baseHeightDp)
                                    .graphicsLayer {
                                        scaleX = zoom
                                        scaleY = zoom
                                        translationX = offsetX
                                        translationY = offsetY
                                    },
                            )

                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val left = (size.width - cropSidePx) / 2f
                                val top = (size.height - cropSidePx) / 2f
                                val right = left + cropSidePx
                                val bottom = top + cropSidePx
                                val scrim = Color.Black.copy(alpha = 0.62f)

                                drawRect(scrim, topLeft = Offset.Zero, size = Size(size.width, top.coerceAtLeast(0f)))
                                drawRect(scrim, topLeft = Offset(0f, bottom), size = Size(size.width, (size.height - bottom).coerceAtLeast(0f)))
                                drawRect(scrim, topLeft = Offset(0f, top), size = Size(left.coerceAtLeast(0f), cropSidePx))
                                drawRect(scrim, topLeft = Offset(right, top), size = Size((size.width - right).coerceAtLeast(0f), cropSidePx))

                                val gridColor = Color.White.copy(alpha = 0.25f)
                                val third = cropSidePx / 3f
                                drawLine(gridColor, Offset(left + third, top), Offset(left + third, bottom), strokeWidth = 1f)
                                drawLine(gridColor, Offset(left + third * 2f, top), Offset(left + third * 2f, bottom), strokeWidth = 1f)
                                drawLine(gridColor, Offset(left, top + third), Offset(right, top + third), strokeWidth = 1f)
                                drawLine(gridColor, Offset(left, top + third * 2f), Offset(right, top + third * 2f), strokeWidth = 1f)

                                drawRect(
                                    color = Color.White,
                                    topLeft = Offset(left, top),
                                    size = Size(cropSidePx, cropSidePx),
                                    style = Stroke(width = 2.dp.toPx()),
                                )
                            }
                        }
                    }
                }

                // One-Handed Zoom Slider
                if (bmp != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(hk.card)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.ZoomOut,
                            contentDescription = "Zoom out",
                            tint = hk.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Slider(
                            value = zoom,
                            onValueChange = { newZoom ->
                                val ratio = if (zoom > 0f) newZoom / zoom else 1f
                                val (cx, cy) = clampOffsets(newZoom, offsetX * ratio, offsetY * ratio)
                                zoom = newZoom
                                offsetX = cx
                                offsetY = cy
                            },
                            valueRange = 1f..4f,
                            colors = SliderDefaults.colors(
                                thumbColor = hk.crimson,
                                activeTrackColor = hk.crimson,
                                inactiveTrackColor = hk.border,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            Icons.Rounded.ZoomIn,
                            contentDescription = "Zoom in",
                            tint = hk.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                }

                // Footer Actions
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        enabled = !cropping,
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, hk.border),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = hk.card,
                            contentColor = hk.inkSecondary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                    ) {
                        Text("Cancel", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    }

                    Button(
                        enabled = !cropping && bmp != null && (keepOriginal || cropSidePx > 1f),
                        onClick = {
                            val currentBmp = bmp ?: return@Button
                            cropping = true
                            val useOriginal = keepOriginal
                            val totalScale = baseScale * zoom
                            val capturedCropSide = cropSidePx
                            val capturedOffsetX = offsetX
                            val capturedOffsetY = offsetY
                            scope.launch {
                                val compressed = if (useOriginal) {
                                    CoverImageCompressor.compressPaymentQrBitmap(currentBmp)
                                } else {
                                    CoverImageCompressor.cropAndCompressQrFromTransform(
                                        source = currentBmp,
                                        totalScale = totalScale,
                                        cropSizePx = capturedCropSide,
                                        offsetX = capturedOffsetX,
                                        offsetY = capturedOffsetY,
                                    )
                                }
                                cropping = false
                                if (compressed != null) {
                                    onCropped(compressed)
                                } else {
                                    loadError = "Failed to process image. Please try another photo."
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = hk.crimson,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                    ) {
                        if (cropping) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Saving...", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(confirmLabel, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        }
                    }
                }
            }
        }
    }
}

private suspend fun loadOrientedQrBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val maxPreviewDim = 1800
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val largest = max(w, h)
                if (largest > maxPreviewDim) {
                    val ratio = maxPreviewDim.toFloat() / largest.toFloat()
                    decoder.setTargetSize(
                        (w * ratio).roundToInt().coerceAtLeast(1),
                        (h * ratio).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sample = 1
            while (max(bounds.outWidth / (sample * 2), bounds.outHeight / (sample * 2)) >= maxPreviewDim) {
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
    }.getOrNull()
}
