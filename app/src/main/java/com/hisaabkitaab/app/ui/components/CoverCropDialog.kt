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
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Crop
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
import androidx.compose.ui.graphics.StrokeCap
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
import kotlin.math.roundToInt

/**
 * Interactive pinch-to-zoom & drag-to-pan cover photo cropper matching the exact
 * 8:3 Hisaab Kitaab group banner ratio, backed by [CoverImageCompressor].
 */
@Composable
fun CoverCropDialog(
    imageUri: Uri,
    confirmLabel: String = "Use Cover",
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
    var zoom by remember(imageUri) { mutableFloatStateOf(1f) }
    var offsetX by remember(imageUri) { mutableFloatStateOf(0f) }
    var offsetY by remember(imageUri) { mutableFloatStateOf(0f) }

    LaunchedEffect(imageUri) {
        loadError = null
        val loaded = loadOrientedBitmap(context, imageUri)
        if (loaded == null) {
            loadError = "Could not load the selected image. Please try another photo."
        } else {
            sourceBitmap = loaded
        }
    }

    val horizontalInsetPx = with(LocalDensity.current) { 14.dp.toPx() }
    val cropWidthPx = (stageSize.width - horizontalInsetPx * 2f).coerceAtLeast(1f)
    val cropHeightPx = (cropWidthPx / CoverImageCompressor.COVER_ASPECT_RATIO)
        .coerceAtMost((stageSize.height - horizontalInsetPx * 2f).coerceAtLeast(1f))
    val effectiveCropWidthPx = cropHeightPx * CoverImageCompressor.COVER_ASPECT_RATIO

    val bmp = sourceBitmap
    val baseScale = if (bmp != null && effectiveCropWidthPx > 1f && cropHeightPx > 1f) {
        max(effectiveCropWidthPx / bmp.width.toFloat(), cropHeightPx / bmp.height.toFloat())
    } else 1f

    fun clampOffsets(targetZoom: Float, rawX: Float, rawY: Float): Pair<Float, Float> {
        val b = sourceBitmap ?: return 0f to 0f
        val dispW = b.width * baseScale * targetZoom
        val dispH = b.height * baseScale * targetZoom
        val maxX = ((dispW - effectiveCropWidthPx) / 2f).coerceAtLeast(0f)
        val maxY = ((dispH - cropHeightPx) / 2f).coerceAtLeast(0f)
        return rawX.coerceIn(-maxX, maxX) to rawY.coerceIn(-maxY, maxY)
    }

    Dialog(
        onDismissRequest = { if (!cropping) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth(0.94f),
        ) {
            val stageHeight = (maxHeight * 0.44f).coerceIn(180.dp, 300.dp)
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.92f)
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
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Crop,
                            contentDescription = null,
                            tint = hk.crimsonText,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Crop Cover Photo",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = hk.inkPrimary,
                        )
                    }

                    TextButton(
                        enabled = !cropping && bmp != null && (zoom != 1f || offsetX != 0f || offsetY != 0f),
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
                            tint = if (zoom != 1f || offsetX != 0f || offsetY != 0f) hk.crimsonText else hk.inkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Reset",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (zoom != 1f || offsetX != 0f || offsetY != 0f) hk.crimsonText else hk.inkMuted,
                        )
                    }
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))

                // Interactive Crop Stage
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(stageHeight)
                        .background(Color(0xFF100E0E))
                        .clipToBounds()
                        .onSizeChanged { stageSize = it }
                        .pointerInput(bmp, baseScale, effectiveCropWidthPx, cropHeightPx) {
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

                            // Use requiredSize so Compose NEVER clamps/squishes tall portrait or wide
                            // panoramic photos to the 300dp stage Box; clipToBounds clips the overflow
                            // while preserving 1:1 exact framing between preview and exported crop.
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = "Cover preview",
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

                            // Scrim + Crisp Crop Frame + Rule-of-Thirds Guides
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val left = (size.width - effectiveCropWidthPx) / 2f
                                val top = (size.height - cropHeightPx) / 2f
                                val right = left + effectiveCropWidthPx
                                val bottom = top + cropHeightPx
                                val scrim = Color.Black.copy(alpha = 0.62f)

                                // 4 darkened outer strips around the exact 8:3 cover frame
                                drawRect(scrim, topLeft = Offset.Zero, size = Size(size.width, top.coerceAtLeast(0f)))
                                drawRect(scrim, topLeft = Offset(0f, bottom), size = Size(size.width, (size.height - bottom).coerceAtLeast(0f)))
                                drawRect(scrim, topLeft = Offset(0f, top), size = Size(left.coerceAtLeast(0f), cropHeightPx))
                                drawRect(scrim, topLeft = Offset(right, top), size = Size((size.width - right).coerceAtLeast(0f), cropHeightPx))

                                // Rule-of-thirds grid lines
                                val gridColor = Color.White.copy(alpha = 0.30f)
                                val thirdW = effectiveCropWidthPx / 3f
                                val thirdH = cropHeightPx / 3f
                                drawLine(gridColor, Offset(left + thirdW, top), Offset(left + thirdW, bottom), strokeWidth = 1f)
                                drawLine(gridColor, Offset(left + thirdW * 2f, top), Offset(left + thirdW * 2f, bottom), strokeWidth = 1f)
                                drawLine(gridColor, Offset(left, top + thirdH), Offset(right, top + thirdH), strokeWidth = 1f)
                                drawLine(gridColor, Offset(left, top + thirdH * 2f), Offset(right, top + thirdH * 2f), strokeWidth = 1f)

                                // Bright crisp crop border + corner brackets
                                drawRect(
                                    color = Color.White.copy(alpha = 0.75f),
                                    topLeft = Offset(left, top),
                                    size = Size(effectiveCropWidthPx, cropHeightPx),
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                                val hLen = 18.dp.toPx()
                                val hStroke = 3.dp.toPx()
                                drawLine(Color.White, Offset(left, top), Offset(left + hLen, top), hStroke, StrokeCap.Square)
                                drawLine(Color.White, Offset(left, top), Offset(left, top + hLen), hStroke, StrokeCap.Square)
                                drawLine(Color.White, Offset(right - hLen, top), Offset(right, top), hStroke, StrokeCap.Square)
                                drawLine(Color.White, Offset(right, top), Offset(right, top + hLen), hStroke, StrokeCap.Square)
                                drawLine(Color.White, Offset(left, bottom), Offset(left + hLen, bottom), hStroke, StrokeCap.Square)
                                drawLine(Color.White, Offset(left, bottom - hLen), Offset(left, bottom), hStroke, StrokeCap.Square)
                                drawLine(Color.White, Offset(right - hLen, bottom), Offset(right, bottom), hStroke, StrokeCap.Square)
                                drawLine(Color.White, Offset(right, bottom - hLen), Offset(right, bottom), hStroke, StrokeCap.Square)
                            }
                        }
                    }
                }

                // One-Handed Zoom Slider Bar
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
                        enabled = !cropping && bmp != null && effectiveCropWidthPx > 1f && cropHeightPx > 1f,
                        onClick = {
                            val currentBmp = bmp ?: return@Button
                            cropping = true
                            val totalScale = baseScale * zoom
                            val capturedCropW = effectiveCropWidthPx
                            val capturedCropH = cropHeightPx
                            val capturedOffsetX = offsetX
                            val capturedOffsetY = offsetY
                            scope.launch {
                                val compressed = CoverImageCompressor.cropAndCompressFromTransform(
                                    source = currentBmp,
                                    totalScale = totalScale,
                                    cropWidthPx = capturedCropW,
                                    cropHeightPx = capturedCropH,
                                    offsetX = capturedOffsetX,
                                    offsetY = capturedOffsetY,
                                )
                                cropping = false
                                if (compressed != null) {
                                    onCropped(compressed)
                                } else {
                                    loadError = "Failed to crop image. Please try another photo."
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
}

private suspend fun loadOrientedBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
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
