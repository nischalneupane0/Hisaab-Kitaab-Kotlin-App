package com.hisaabkitaab.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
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
import androidx.compose.ui.zIndex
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
 * Full-screen Google Photos-style profile photo cropper with circular preview,
 * 3x3 rule-of-thirds grid, corner handles, 90° rotation, pinch-to-zoom, and drag-to-pan.
 */
@Composable
fun ProfilePhotoCropDialog(
    imageUri: Uri,
    onDismiss: () -> Unit,
    onCropped: (CompressedCoverImage) -> Unit,
) {
    val hk = LocalHisaabColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var originalBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var workingBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var rotationSteps by remember(imageUri) { mutableIntStateOf(0) }
    var loadError by remember(imageUri) { mutableStateOf<String?>(null) }
    var cropping by remember { mutableStateOf(false) }

    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember(imageUri) { mutableFloatStateOf(1f) }
    var offsetX by remember(imageUri) { mutableFloatStateOf(0f) }
    var offsetY by remember(imageUri) { mutableFloatStateOf(0f) }

    LaunchedEffect(imageUri) {
        loadError = null
        val loaded = loadOrientedAvatarBitmap(context, imageUri)
        if (loaded == null) {
            loadError = "Could not load the selected photo. Please try another image."
        } else {
            originalBitmap = loaded
            workingBitmap = loaded
            rotationSteps = 0
        }
    }

    val insetPx = with(LocalDensity.current) { 28.dp.toPx() }
    val cropSidePx = (min(stageSize.width, stageSize.height) - insetPx * 2f).coerceAtLeast(1f)

    val bmp = workingBitmap
    val baseScale = if (bmp != null && cropSidePx > 1f) {
        max(cropSidePx / bmp.width.toFloat(), cropSidePx / bmp.height.toFloat())
    } else 1f

    fun clampOffsets(targetZoom: Float, rawX: Float, rawY: Float): Pair<Float, Float> {
        val b = workingBitmap ?: return 0f to 0f
        val dispW = b.width * baseScale * targetZoom
        val dispH = b.height * baseScale * targetZoom
        val maxX = ((dispW - cropSidePx) / 2f).coerceAtLeast(0f)
        val maxY = ((dispH - cropSidePx) / 2f).coerceAtLeast(0f)
        return rawX.coerceIn(-maxX, maxX) to rawY.coerceIn(-maxY, maxY)
    }

    fun rotateQuarterTurnLeft() {
        val current = workingBitmap ?: return
        if (cropping) return
        scope.launch {
            val rotated = withContext(Dispatchers.Default) {
                val matrix = Matrix().apply { postRotate(-90f) }
                Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
            }
            workingBitmap = rotated
            rotationSteps = (rotationSteps + 3) % 4
            zoom = 1f
            offsetX = 0f
            offsetY = 0f
        }
    }

    val isModified = zoom != 1f || offsetX != 0f || offsetY != 0f || rotationSteps != 0

    BackHandler(enabled = !cropping) { onDismiss() }

    Surface(
        color = Color.Black,
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            // Top Bar (Google Photos dark style)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF121212))
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    enabled = !cropping,
                    onClick = onDismiss,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Cancel",
                        tint = Color.White,
                    )
                }
                Text(
                    text = "Crop",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = !cropping && bmp != null,
                    onClick = { rotateQuarterTurnLeft() },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.RotateLeft,
                        contentDescription = "Rotate 90 degrees",
                        tint = if (bmp != null) Color.White else Color.White.copy(alpha = 0.35f),
                    )
                }
                TextButton(
                    enabled = !cropping && bmp != null && isModified,
                    onClick = {
                        workingBitmap = originalBitmap
                        rotationSteps = 0
                        zoom = 1f
                        offsetX = 0f
                        offsetY = 0f
                    },
                ) {
                    Text(
                        text = "Reset",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isModified) Color(0xFFF6D277) else Color.White.copy(alpha = 0.35f),
                    )
                }
            }

            // Full-Screen Interactive Crop Stage with 3x3 Grid & Corner Handles
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black)
                    .clipToBounds()
                    .onSizeChanged { stageSize = it }
                    .pointerInput(bmp, baseScale, cropSidePx) {
                        if (bmp == null) return@pointerInput
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            val nextZoom = (zoom * gestureZoom).coerceIn(1f, 5f)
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
                            fontSize = 14.sp,
                            modifier = Modifier.padding(24.dp),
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
                            contentDescription = "Profile photo preview",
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

                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
                        ) {
                            val radius = cropSidePx / 2f
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val left = center.x - radius
                            val top = center.y - radius
                            val right = center.x + radius
                            val bottom = center.y + radius

                            // Dark scrim with circular aperture
                            drawRect(Color.Black.copy(alpha = 0.65f))
                            drawCircle(
                                color = Color.Transparent,
                                radius = radius,
                                center = center,
                                blendMode = BlendMode.Clear,
                            )

                            // 3x3 Rule-of-Thirds Grid (Google Photos style)
                            val gridColor = Color.White.copy(alpha = 0.42f)
                            val gridStroke = 1.dp.toPx()
                            val third = cropSidePx / 3f
                            drawLine(gridColor, Offset(left + third, top), Offset(left + third, bottom), strokeWidth = gridStroke)
                            drawLine(gridColor, Offset(left + third * 2f, top), Offset(left + third * 2f, bottom), strokeWidth = gridStroke)
                            drawLine(gridColor, Offset(left, top + third), Offset(right, top + third), strokeWidth = gridStroke)
                            drawLine(gridColor, Offset(left, top + third * 2f), Offset(right, top + third * 2f), strokeWidth = gridStroke)

                            // Subtle bounding square + crisp circular avatar outline
                            drawRect(
                                color = Color.White.copy(alpha = 0.48f),
                                topLeft = Offset(left, top),
                                size = Size(cropSidePx, cropSidePx),
                                style = Stroke(width = 1.dp.toPx()),
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.92f),
                                radius = radius,
                                center = center,
                                style = Stroke(width = 1.5.dp.toPx()),
                            )

                            // Bold L-shaped Google Photos corner brackets
                            val handleLen = 22.dp.toPx()
                            val handleStroke = 3.dp.toPx()
                            val bracketColor = Color.White
                            // Top-left
                            drawLine(bracketColor, Offset(left, top), Offset(left + handleLen, top), handleStroke, StrokeCap.Square)
                            drawLine(bracketColor, Offset(left, top), Offset(left, top + handleLen), handleStroke, StrokeCap.Square)
                            // Top-right
                            drawLine(bracketColor, Offset(right - handleLen, top), Offset(right, top), handleStroke, StrokeCap.Square)
                            drawLine(bracketColor, Offset(right, top), Offset(right, top + handleLen), handleStroke, StrokeCap.Square)
                            // Bottom-left
                            drawLine(bracketColor, Offset(left, bottom), Offset(left + handleLen, bottom), handleStroke, StrokeCap.Square)
                            drawLine(bracketColor, Offset(left, bottom - handleLen), Offset(left, bottom), handleStroke, StrokeCap.Square)
                            // Bottom-right
                            drawLine(bracketColor, Offset(right - handleLen, bottom), Offset(right, bottom), handleStroke, StrokeCap.Square)
                            drawLine(bracketColor, Offset(right, bottom - handleLen), Offset(right, bottom), handleStroke, StrokeCap.Square)
                        }
                    }
                }
            }

            // Bottom Action Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF121212))
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    enabled = !cropping,
                    onClick = onDismiss,
                ) {
                    Text(
                        text = "Cancel",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Button(
                    enabled = !cropping && bmp != null && cropSidePx > 1f,
                    onClick = {
                        val currentBmp = bmp ?: return@Button
                        cropping = true
                        val totalScale = baseScale * zoom
                        val capturedCropSide = cropSidePx
                        val capturedOffsetX = offsetX
                        val capturedOffsetY = offsetY
                        scope.launch {
                            val compressed = CoverImageCompressor.cropAndCompressAvatarFromTransform(
                                source = currentBmp,
                                totalScale = totalScale,
                                cropSizePx = capturedCropSide,
                                offsetX = capturedOffsetX,
                                offsetY = capturedOffsetY,
                            )
                            cropping = false
                            if (compressed != null) {
                                onCropped(compressed)
                            } else {
                                loadError = "Could not save photo. Please try another image."
                            }
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = hk.crimson,
                        contentColor = Color.White,
                    ),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                ) {
                    if (cropping) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Saving...", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    } else {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

private suspend fun loadOrientedAvatarBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val maxPreviewDim = 1600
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
