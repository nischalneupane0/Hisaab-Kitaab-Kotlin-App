package com.hisaabkitaab.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import kotlin.math.abs
import coil.request.ImageRequest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.R
import com.hisaabkitaab.app.core.banks.NepalBanks
import com.hisaabkitaab.app.core.date.CalendarSystem
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import com.hisaabkitaab.app.ui.theme.LocalThemeDragController

@Composable
fun OfflineModeBanner(
    isOnline: Boolean,
    modifier: Modifier = Modifier,
) {
    if (isOnline) return
    val hk = LocalHisaabColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .background(hk.brassSoft)
            .border(0.5.dp, hk.brass.copy(alpha = 0.5f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.WifiOff,
            contentDescription = "Offline",
            tint = hk.brassText,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = "Offline mode · Viewing saved data. Reconnect to add expenses or settle up.",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 15.sp,
            color = hk.brassText,
            modifier = Modifier.weight(1f),
        )
    }
}

@Immutable
data class ExpenseCategoryUi(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val lightBg: Color,
    val lightTint: Color,
    val darkBg: Color,
    val darkTint: Color,
)

val EXPENSE_CATEGORIES: List<ExpenseCategoryUi> = listOf(
    ExpenseCategoryUi("food", "Food", Icons.Rounded.Restaurant, Color(0xFFFCE8EA), Color(0xFFB3202E), Color(0xFF42181F), Color(0xFFFF8894)),
    ExpenseCategoryUi("drinks", "Chiya", Icons.Rounded.LocalCafe, Color(0xFFFCF0D2), Color(0xFF965B08), Color(0xFF3A280D), Color(0xFFF8CF72)),
    ExpenseCategoryUi("transport", "Transport", Icons.Rounded.DirectionsCar, Color(0xFFE6EEFC), Color(0xFF1E40AF), Color(0xFF162547), Color(0xFF93C5FD)),
    ExpenseCategoryUi("stay", "Stay", Icons.Rounded.Hotel, Color(0xFFE2F5EC), Color(0xFF0A6E4B), Color(0xFF103327), Color(0xFF5CE6AE)),
    ExpenseCategoryUi("groceries", "Groceries", Icons.Rounded.ShoppingCart, Color(0xFFE3F5E8), Color(0xFF166534), Color(0xFF12301C), Color(0xFF86EFAC)),
    ExpenseCategoryUi("tickets", "Tickets", Icons.Rounded.ConfirmationNumber, Color(0xFFF3E8FF), Color(0xFF6B21A8), Color(0xFF2D1645), Color(0xFFD8B4FE)),
    ExpenseCategoryUi("utilities", "Utilities", Icons.Rounded.Bolt, Color(0xFFFEF3C7), Color(0xFFB45309), Color(0xFF3B270B), Color(0xFFFCD34D)),
    ExpenseCategoryUi("shopping", "Shopping", Icons.Rounded.ShoppingBag, Color(0xFFFCE7F3), Color(0xFFBE185D), Color(0xFF3D162C), Color(0xFFF9A8D4)),
    ExpenseCategoryUi("general", "General", Icons.AutoMirrored.Rounded.ReceiptLong, Color(0xFFF3ECE0), Color(0xFF5C443D), Color(0xFF2E2523), Color(0xFFD6C7B8)),
)

fun getExpenseCategoryUi(category: String?): ExpenseCategoryUi {
    val key = category?.trim()?.lowercase() ?: "general"
    return EXPENSE_CATEGORIES.firstOrNull { it.id == key }
        ?: EXPENSE_CATEGORIES.last()
}

@Composable
fun ExpenseCategoryTile(category: String?) {
    val hk = LocalHisaabColors.current
    val meta = remember(category) { getExpenseCategoryUi(category) }
    val bg = lerp(meta.lightBg, meta.darkBg, hk.darkProgress)
    val tint = lerp(meta.lightTint, meta.darkTint, hk.darkProgress)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(HisaabSizes.categoryTile)
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .border(1.dp, tint.copy(alpha = 0.28f), RoundedCornerShape(13.dp)),
    ) {
        Icon(
            imageVector = meta.icon,
            contentDescription = meta.label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Immutable
data class PaymentMethodUi(
    val id: String,
    val label: String,
    val accentColor: Color,
)

val PAYMENT_METHOD_OPTIONS: List<PaymentMethodUi> = listOf(
    PaymentMethodUi("BANK", "Bank", Color(0xFF1E3A8A)),
    PaymentMethodUi("ESEWA", "eSewa", Color(0xFF60BB46)),
    PaymentMethodUi("KHALTI", "Khalti by IME", Color(0xFFDB1F26)),
    PaymentMethodUi("CASH", "Cash", Color(0xFF0E7A55)),
)

fun formatPaymentMethodLabel(method: String): String = when (method.uppercase()) {
    "KHALTI", "IMEPAY" -> "Khalti by IME"
    else -> PAYMENT_METHOD_OPTIONS.firstOrNull { it.id.equals(method, ignoreCase = true) }?.label ?: method
}

/**
 * Crisp brand icons matching the official eSewa, Khalti by IME, Bank (or selected Nepal bank),
 * and Cash payment options.
 */
@Composable
fun PaymentMethodLogo(
    method: String,
    size: Dp = 22.dp,
    bankName: String? = null,
    modifier: Modifier = Modifier,
) {
    when (method.uppercase()) {
        "ESEWA" -> Image(
            painter = painterResource(id = R.drawable.ic_esewa_logo),
            contentDescription = "eSewa",
            contentScale = ContentScale.Fit,
            modifier = modifier.size(size),
        )

        "KHALTI", "IMEPAY" -> Image(
            painter = painterResource(id = R.drawable.ic_khalti_ime_logo),
            contentDescription = "Khalti by IME",
            contentScale = ContentScale.Fit,
            modifier = modifier.size(size),
        )

        "BANK" -> {
            val bankLogoRes = remember(bankName) { NepalBanks.logoResForBank(bankName) }
            if (bankLogoRes != null) {
                Image(
                    painter = painterResource(id = bankLogoRes),
                    contentDescription = bankName ?: "Bank",
                    contentScale = ContentScale.Fit,
                    modifier = modifier.size(size),
                )
            } else {
                Canvas(modifier = modifier.size(size)) {
                    val w = this.size.width
                    val h = this.size.height
                    drawRoundRect(
                        color = Color(0xFF1E3A8A),
                        cornerRadius = CornerRadius(w * 0.20f, h * 0.20f),
                    )
                    val roof = Path().apply {
                        moveTo(w * 0.50f, h * 0.19f)
                        lineTo(w * 0.18f, h * 0.37f)
                        lineTo(w * 0.82f, h * 0.37f)
                        close()
                    }
                    drawPath(roof, color = Color(0xFFF6D277))
                    drawRect(Color.White, Offset(w * 0.26f, h * 0.44f), Size(w * 0.09f, h * 0.25f))
                    drawRect(Color.White, Offset(w * 0.455f, h * 0.44f), Size(w * 0.09f, h * 0.25f))
                    drawRect(Color.White, Offset(w * 0.65f, h * 0.44f), Size(w * 0.09f, h * 0.25f))
                    drawRoundRect(
                        color = Color(0xFFF6D277),
                        topLeft = Offset(w * 0.18f, h * 0.73f),
                        size = Size(w * 0.64f, h * 0.08f),
                        cornerRadius = CornerRadius(w * 0.04f, h * 0.04f),
                    )
                }
            }
        }

        else -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawRoundRect(
                color = Color(0xFF0E7A55),
                cornerRadius = CornerRadius(w * 0.20f, h * 0.20f),
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(w * 0.17f, h * 0.29f),
                size = Size(w * 0.66f, h * 0.42f),
                cornerRadius = CornerRadius(w * 0.07f, h * 0.07f),
                style = Stroke(width = w * 0.065f),
            )
            drawCircle(Color(0xFFF6D277), radius = w * 0.11f, center = Offset(w * 0.50f, h * 0.50f))
        }
    }
}

@Composable
fun PaymentMethodBadge(method: String) {
    val hk = LocalHisaabColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(hk.cardAlt)
            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        PaymentMethodLogo(method = method, size = HisaabSizes.paymentLogoBadge)
        Text(
            text = formatPaymentMethodLabel(method),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = hk.inkPrimary,
        )
    }
}

@Composable
fun MemberAvatar(
    name: String,
    avatarUrl: String?,
    size: Dp = 36.dp,
    ringColor: Color? = null,
    photoFadeMs: Int = 0,
) {
    val hk = LocalHisaabColors.current
    val ring = ringColor ?: hk.brass.copy(alpha = 0.55f)
    val resolvedAvatarUrl = remember(avatarUrl) {
        val raw = avatarUrl?.trim().orEmpty()
        when {
            raw.isEmpty() -> null
            raw.startsWith("https://", ignoreCase = true) -> raw
            raw.startsWith("http://", ignoreCase = true) -> "https://" + raw.substring(7)
            else -> {
                val base = BuildConfig.API_BASE_URL.trimEnd('/')
                val clean = if (raw.startsWith("/")) raw else "/$raw"
                "$base$clean"
            }
        }
    }
    var loadFailed by remember(resolvedAvatarUrl) { mutableStateOf(false) }
    if (!resolvedAvatarUrl.isNullOrBlank() && !loadFailed) {
        val context = LocalContext.current
        val px = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(48) }
        val request = remember(resolvedAvatarUrl, px, photoFadeMs) {
            ImageRequest.Builder(context)
                .data(resolvedAvatarUrl)
                .size(px, px)
                .crossfade(photoFadeMs)
                .memoryCacheKey("${resolvedAvatarUrl}_$px")
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            onError = { loadFailed = true },
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(hk.cardAlt)
                .border(1.5.dp, ring, CircleShape),
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(hk.crimsonDark)
                .border(1.5.dp, ring, CircleShape),
        ) {
            Text(
                text = name.trim().take(2).uppercase().ifEmpty { "?" },
                color = Color(0xFFFFF8EC),
                fontSize = (size.value * 0.34f).sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
    val hints = mapOf(EncodeHintType.MARGIN to 1)
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val darkColor = 0xFF4D0B12.toInt()
    val lightColor = 0xFFFFFFFF.toInt()
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bmp.setPixel(x, y, if (matrix[x, y]) darkColor else lightColor)
        }
    }
    bmp
}.getOrNull()

/**
 * Custom animated Sun <-> Crescent Moon + Stars vector icon.
 * Smoothly morphs between a radiant sun (light mode) and a sculpted crescent moon with stars (dark mode).
 */
@Composable
fun AnimatedThemeIcon(
    isDark: Boolean,
    size: Dp = 22.dp,
    sunColor: Color = Color(0xFFD97706),
    moonColor: Color = Color(0xFFF6D277),
    progressOverride: Float? = null,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = if (isDark) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = 280f,
        ),
        label = "themeIconProgress",
    )
    val animatedColor by animateColorAsState(
        targetValue = if (isDark) moonColor else sunColor,
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "themeIconColor",
    )
    val effectiveProgress = (progressOverride ?: animatedProgress).coerceIn(0f, 1f)
    val iconColor = if (progressOverride != null) {
        lerp(sunColor, moonColor, effectiveProgress)
    } else {
        animatedColor
    }

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val clamped = effectiveProgress

        // Core disc grows slightly when becoming the crescent moon
        val discRadius = w * (0.23f + 0.13f * clamped)

        // Sun rays retract and rotate smoothly as it morphs into the moon
        val rayAlpha = (1f - clamped * 1.45f).coerceIn(0f, 1f)
        if (rayAlpha > 0.01f) {
            rotate(degrees = clamped * 60f, pivot = Offset(cx, cy)) {
                val innerR = w * 0.34f
                val outerR = w * (0.45f - 0.08f * clamped)
                val strokeW = w * 0.082f
                for (i in 0 until 8) {
                    val angle = (i * 45.0) * PI / 180.0
                    val sx = cx + (cos(angle) * innerR).toFloat()
                    val sy = cy + (sin(angle) * innerR).toFloat()
                    val ex = cx + (cos(angle) * outerR).toFloat()
                    val ey = cy + (sin(angle) * outerR).toFloat()
                    drawLine(
                        color = iconColor.copy(alpha = rayAlpha),
                        start = Offset(sx, sy),
                        end = Offset(ex, ey),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        // Main sun/moon circle
        drawCircle(
            color = iconColor,
            radius = discRadius,
            center = Offset(cx, cy),
        )

        // Crescent cutout mask slides smoothly in from the top-right
        if (clamped > 0.05f) {
            val cutOffsetX = w * (0.52f - 0.36f * clamped)
            val cutOffsetY = -h * (0.48f - 0.34f * clamped)
            val cutRadius = discRadius * 0.86f * clamped
            drawCircle(
                color = Color.Black,
                radius = cutRadius,
                center = Offset(cx + cutOffsetX, cy + cutOffsetY),
                blendMode = BlendMode.DstOut,
            )
        }

        // Twinkling mini stars appear in Dark Mode
        val starAlpha = ((clamped - 0.45f) / 0.55f).coerceIn(0f, 1f)
        if (starAlpha > 0.01f) {
            val starScale = 0.5f + 0.5f * starAlpha
            drawCircle(
                color = iconColor.copy(alpha = starAlpha),
                radius = w * 0.052f * starScale,
                center = Offset(w * 0.78f, h * 0.25f),
            )
            drawCircle(
                color = iconColor.copy(alpha = starAlpha * 0.85f),
                radius = w * 0.036f * starScale,
                center = Offset(w * 0.85f, h * 0.44f),
            )
        }
    }
}

/**
 * Tactile animated Day/Night toggle switch with sliding thumb and morphing Sun <-> Moon icon.
 * Supports both tap and smooth touch-drag sliding, consuming horizontal drags so it works cleanly inside drawers.
 */
@Composable
fun AnimatedThemeSwitch(
    isDark: Boolean,
    onToggle: () -> Unit,
    onHero: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val trackWidth = 62.dp
    val trackHeight = 34.dp
    val thumbSize = 26.dp
    val travelDp = trackWidth - thumbSize - 8.dp
    val travelPx = with(LocalDensity.current) { travelDp.toPx() }

    val currentIsDark by rememberUpdatedState(isDark)
    val currentOnToggle by rememberUpdatedState(onToggle)
    val themeDrag = LocalThemeDragController.current
    val scope = rememberCoroutineScope()
    val thumbAnim = remember { Animatable(if (isDark) 1f else 0f) }
    var isDragging by remember { mutableStateOf(false) }

    // Only animate when NOT actively dragging, and only for the remaining distance (zero replay after a full drag!)
    LaunchedEffect(isDark, isDragging) {
        if (!isDragging) {
            val target = if (isDark) 1f else 0f
            if (abs(target - thumbAnim.value) > 0.02f) {
                thumbAnim.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = 340f,
                    ),
                )
            } else {
                thumbAnim.snapTo(target)
            }
        }
    }

    val fraction = thumbAnim.value.coerceIn(0f, 1f)
    val thumbOffset = 4.dp + travelDp * fraction

    val lightTrack = if (onHero) Color(0xFFFDE68A).copy(alpha = 0.34f) else Color(0xFFFCE8C3)
    val darkTrack = if (onHero) Color(0xFF1F1629) else Color(0xFF231C30)
    val trackColor = lerp(lightTrack, darkTrack, fraction)

    val lightBorder = if (onHero) Color.White.copy(alpha = 0.5f) else Color(0xFFD99B26).copy(alpha = 0.55f)
    val darkBorder = Color(0xFFF6D277).copy(alpha = 0.55f)
    val borderColor = lerp(lightBorder, darkBorder, fraction)

    val thumbBg = lerp(Color.White, Color(0xFF342A47), fraction)
    val previewDark = fraction >= 0.5f

    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
            .border(1.2.dp, borderColor, RoundedCornerShape(999.dp))
            .semantics {
                contentDescription = if (isDark) "Switch to light mode" else "Switch to dark mode"
            }
            .pointerInput(travelPx, themeDrag) {
                var runningFraction = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        runningFraction = thumbAnim.value.coerceIn(0f, 1f)
                        themeDrag?.dragProgress = runningFraction
                    },
                    onDragCancel = {
                        themeDrag?.lastReleaseProgress = runningFraction
                        themeDrag?.dragProgress = null
                        isDragging = false
                    },
                    onDragEnd = {
                        val targetDark = runningFraction >= 0.5f
                        themeDrag?.lastReleaseProgress = runningFraction
                        if (targetDark != currentIsDark) {
                            currentOnToggle()
                        }
                        themeDrag?.dragProgress = null
                        isDragging = false
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        if (travelPx > 0f) {
                            runningFraction = (runningFraction + dragAmount / travelPx).coerceIn(0f, 1f)
                            scope.launch { thumbAnim.snapTo(runningFraction) }
                            themeDrag?.dragProgress = runningFraction
                        }
                    },
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onClick = onToggle,
            ),
    ) {
        // Subtle sky clouds (day) <-> starry dots (night) inside the opposite side of the track
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val nightAlpha = fraction
            val dayAlpha = 1f - fraction

            if (nightAlpha > 0.02f) {
                drawCircle(Color(0xFFF6D277).copy(alpha = nightAlpha * 0.9f), radius = 1.8.dp.toPx(), center = Offset(w * 0.22f, h * 0.34f))
                drawCircle(Color.White.copy(alpha = nightAlpha * 0.75f), radius = 1.3.dp.toPx(), center = Offset(w * 0.35f, h * 0.64f))
                drawCircle(Color(0xFFF6D277).copy(alpha = nightAlpha * 0.65f), radius = 1.1.dp.toPx(), center = Offset(w * 0.16f, h * 0.62f))
            }
            if (dayAlpha > 0.02f) {
                val cloudColor = (if (onHero) Color.White else Color(0xFFD97706)).copy(alpha = dayAlpha * 0.45f)
                drawCircle(cloudColor, radius = 3.2.dp.toPx(), center = Offset(w * 0.70f, h * 0.56f))
                drawCircle(cloudColor, radius = 4.0.dp.toPx(), center = Offset(w * 0.77f, h * 0.48f))
                drawCircle(cloudColor, radius = 2.8.dp.toPx(), center = Offset(w * 0.84f, h * 0.56f))
            }
        }

        // Sliding circular thumb carrying the morphing Sun <-> Moon icon
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = thumbOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbBg),
        ) {
            AnimatedThemeIcon(
                isDark = previewDark,
                size = 18.dp,
                sunColor = Color(0xFFD97706),
                moonColor = Color(0xFFF6D277),
                progressOverride = fraction,
            )
        }
    }
}

/**
 * Tactile animated AD <-> BS pill switch matching AnimatedThemeSwitch's exact 62dp x 34dp shape,
 * bouncy spring thumb, and smooth touch-drag + tap interaction.
 */
@Composable
fun AnimatedCalendarSwitch(
    calendarSystem: CalendarSystem,
    onSelect: (CalendarSystem) -> Unit,
    thumbAnim: Animatable<Float, AnimationVector1D>,
    modifier: Modifier = Modifier,
) {
    val hk = LocalHisaabColors.current
    val isBs = calendarSystem == CalendarSystem.BS
    val trackWidth = 62.dp
    val trackHeight = 34.dp
    val thumbSize = 26.dp
    val travelDp = trackWidth - thumbSize - 8.dp
    val travelPx = with(LocalDensity.current) { travelDp.toPx() }

    val currentIsBs by rememberUpdatedState(isBs)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val scope = rememberCoroutineScope()
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(isBs, isDragging) {
        if (!isDragging) {
            val target = if (isBs) 1f else 0f
            if (abs(target - thumbAnim.value) > 0.02f) {
                thumbAnim.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = 340f,
                    ),
                )
            } else {
                thumbAnim.snapTo(target)
            }
        }
    }

    val fraction = thumbAnim.value.coerceIn(0f, 1f)
    val thumbOffset = 4.dp + travelDp * fraction

    val trackColor = lerp(hk.crimsonSoft, hk.settledSoft, fraction)
    val borderColor = lerp(hk.crimson.copy(alpha = 0.55f), hk.settled.copy(alpha = 0.55f), fraction)
    val thumbBg = lerp(hk.crimson, hk.settled, fraction)
    val previewBs = fraction >= 0.5f

    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
            .border(1.2.dp, borderColor, RoundedCornerShape(999.dp))
            .semantics {
                contentDescription = if (isBs) "Switch calendar to AD" else "Switch calendar to BS"
            }
            .pointerInput(travelPx) {
                var runningFraction = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        runningFraction = thumbAnim.value.coerceIn(0f, 1f)
                    },
                    onDragCancel = {
                        isDragging = false
                    },
                    onDragEnd = {
                        val targetBs = runningFraction >= 0.5f
                        if (targetBs != currentIsBs) {
                            currentOnSelect(if (targetBs) CalendarSystem.BS else CalendarSystem.AD)
                        }
                        isDragging = false
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        if (travelPx > 0f) {
                            runningFraction = (runningFraction + dragAmount / travelPx).coerceIn(0f, 1f)
                            scope.launch { thumbAnim.snapTo(runningFraction) }
                        }
                    },
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onClick = {
                    onSelect(if (isBs) CalendarSystem.AD else CalendarSystem.BS)
                },
            ),
    ) {
        // Inactive side label fades smoothly as the thumb glides across
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "AD",
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = hk.settledText.copy(alpha = (fraction * 0.7f).coerceIn(0f, 0.7f)),
            )
            Text(
                text = "BS",
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = hk.crimsonText.copy(alpha = ((1f - fraction) * 0.7f).coerceIn(0f, 0.7f)),
            )
        }

        // Sliding circular thumb displaying active AD or BS label
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = thumbOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbBg),
        ) {
            Text(
                text = if (previewBs) "BS" else "AD",
                fontSize = 10.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
            )
        }
    }
}

@Composable
fun AutoConfirmSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val hk = LocalHisaabColors.current
    val isOn = checked
    val thumbAnim = remember { Animatable(if (checked) 1f else 0f) }
    val trackWidth = 72.dp
    val trackHeight = 34.dp
    val thumbSize = 26.dp
    val travelDp = trackWidth - thumbSize - 8.dp
    val travelPx = with(LocalDensity.current) { travelDp.toPx() }

    val currentChecked by rememberUpdatedState(isOn)
    val currentOnSelect by rememberUpdatedState(onCheckedChange)
    val scope = rememberCoroutineScope()
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(isOn, isDragging) {
        if (!isDragging) {
            val target = if (isOn) 1f else 0f
            if (abs(target - thumbAnim.value) > 0.02f) {
                thumbAnim.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = 340f,
                    ),
                )
            } else {
                thumbAnim.snapTo(target)
            }
        }
    }

    val fraction = thumbAnim.value.coerceIn(0f, 1f)
    val thumbOffset = 4.dp + travelDp * fraction

    val trackColor = lerp(hk.crimsonSoft, hk.settledSoft, fraction)
    val borderColor = lerp(hk.crimson.copy(alpha = 0.55f), hk.settled.copy(alpha = 0.55f), fraction)
    val thumbBg = lerp(hk.crimson, hk.settled, fraction)
    val previewOn = fraction >= 0.5f

    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
            .border(1.2.dp, borderColor, RoundedCornerShape(999.dp))
            .semantics {
                contentDescription = "Auto-confirm settlements"
                stateDescription = if (checked) "On" else "Off"
                toggleableState = androidx.compose.ui.state.ToggleableState(checked)
                if (!enabled) disabled()
            }
            .pointerInput(travelPx, enabled) {
                if (!enabled) return@pointerInput
                var runningFraction = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        runningFraction = thumbAnim.value.coerceIn(0f, 1f)
                    },
                    onDragCancel = {
                        isDragging = false
                    },
                    onDragEnd = {
                        val targetChecked = runningFraction >= 0.5f
                        if (targetChecked != currentChecked) {
                            currentOnSelect(targetChecked)
                        }
                        isDragging = false
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        if (travelPx > 0f) {
                            runningFraction = (runningFraction + dragAmount / travelPx).coerceIn(0f, 1f)
                            scope.launch { thumbAnim.snapTo(runningFraction) }
                        }
                    },
                )
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onClick = {
                    onCheckedChange(!checked)
                },
            ),
    ) {
        // Inactive side label fades smoothly as the thumb glides across
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "OFF",
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = hk.settledText.copy(alpha = (fraction * 0.7f).coerceIn(0f, 0.7f)),
            )
            Text(
                text = "ON",
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = hk.crimsonText.copy(alpha = ((1f - fraction) * 0.7f).coerceIn(0f, 0.7f)),
            )
        }

        // Sliding circular thumb displaying active OFF or ON label
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = thumbOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbBg),
        ) {
            Text(
                text = if (previewOn) "ON" else "OFF",
                fontSize = 10.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
            )
        }
    }
}

/**
 * Single-clock GPU-friendly shimmer brush that smoothly pulses across skeleton placeholders.
 * Uses one shared animation clock per container so even older phones stay locked at 60fps.
 */
@Composable
fun rememberShimmerBrush(): Brush {
    val hk = LocalHisaabColors.current
    val base = if (hk.isDark) Color(0xFF282022) else Color(0xFFEBE2D3)
    val highlight = if (hk.isDark) Color(0xFF3D3135) else Color(0xFFF9F4EA)
    val transition = rememberInfiniteTransition(label = "hkShimmer")
    val translate by transition.animateFloat(
        initialValue = -320f,
        targetValue = 960f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "hkShimmerOffset",
    )
    return Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(translate, 0f),
        end = Offset(translate + 320f, 180f),
    )
}

@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    brush: Brush = rememberShimmerBrush(),
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(brush),
    )
}

/**
 * Smooth shimmer skeleton matching the Dashboard group cards while initial data loads.
 */
@Composable
fun DashboardGroupCardSkeleton(
    brush: Brush,
    modifier: Modifier = Modifier,
) {
    val hk = LocalHisaabColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(hk.card)
            .border(1.dp, hk.border.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ShimmerBox(Modifier.width(156.dp).height(16.dp), brush = brush)
                ShimmerBox(Modifier.width(104.dp).height(11.dp), brush = brush)
            }
            ShimmerBox(Modifier.width(44.dp).height(22.dp), shape = RoundedCornerShape(999.dp), brush = brush)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ShimmerBox(Modifier.width(74.dp).height(10.dp), brush = brush)
                ShimmerBox(Modifier.width(126.dp).height(22.dp), brush = brush)
            }
            ShimmerBox(Modifier.width(56.dp).height(18.dp), shape = RoundedCornerShape(999.dp), brush = brush)
        }
    }
}

/**
 * Full-screen shimmer skeleton matching GroupDetailScreen layout while opening an uncached group.
 */
@Composable
fun GroupDetailSkeleton(modifier: Modifier = Modifier) {
    val hk = LocalHisaabColors.current
    val brush = rememberShimmerBrush()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header skeleton
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
                .background(hk.card)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ShimmerBox(Modifier.fillMaxWidth().height(116.dp), shape = RoundedCornerShape(16.dp), brush = brush)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ShimmerBox(Modifier.width(190.dp).height(22.dp), brush = brush)
                ShimmerBox(Modifier.width(130.dp).height(12.dp), brush = brush)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ShimmerBox(Modifier.weight(1f).height(42.dp), shape = RoundedCornerShape(12.dp), brush = brush)
                ShimmerBox(Modifier.weight(1f).height(42.dp), shape = RoundedCornerShape(12.dp), brush = brush)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ShimmerBox(Modifier.width(110.dp).height(13.dp), brush = brush)
                ShimmerBox(Modifier.width(140.dp).height(15.dp), brush = brush)
            }
        }

        // Settlement plan skeleton
        Column(
            modifier = Modifier
                .padding(horizontal = 14.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(hk.card)
                .border(1.dp, hk.border.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ShimmerBox(Modifier.width(170.dp).height(16.dp), brush = brush)
                ShimmerBox(Modifier.width(72.dp).height(22.dp), shape = RoundedCornerShape(999.dp), brush = brush)
            }
            ShimmerBox(Modifier.fillMaxWidth().height(38.dp), shape = RoundedCornerShape(12.dp), brush = brush)
            ShimmerBox(Modifier.fillMaxWidth().height(68.dp), shape = RoundedCornerShape(14.dp), brush = brush)
        }

        // Expense card skeletons
        repeat(2) {
            LoadMoreShimmerCard(
                label = null,
                brush = brush,
                modifier = Modifier.padding(horizontal = 14.dp),
            )
        }
    }
}

/**
 * Compact shimmer card displayed at the bottom of Expenses, Settlements, Activity, or Notifications
 * while smoothly loading the next batch as the user scrolls.
 */
@Composable
fun LoadMoreShimmerCard(
    label: String? = "Loading more...",
    brush: Brush = rememberShimmerBrush(),
    modifier: Modifier = Modifier,
) {
    val hk = LocalHisaabColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(hk.card)
            .border(1.dp, hk.border.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ShimmerBox(Modifier.size(40.dp), shape = RoundedCornerShape(12.dp), brush = brush)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ShimmerBox(Modifier.fillMaxWidth(0.65f).height(14.dp), brush = brush)
                ShimmerBox(Modifier.fillMaxWidth(0.42f).height(10.dp), brush = brush)
            }
            ShimmerBox(Modifier.width(68.dp).height(16.dp), brush = brush)
        }
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = hk.inkMuted,
            )
        }
    }
}
