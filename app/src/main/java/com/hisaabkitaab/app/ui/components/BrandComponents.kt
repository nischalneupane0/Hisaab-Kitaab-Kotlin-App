package com.hisaabkitaab.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil.request.ImageRequest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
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
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors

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
    val meta = getExpenseCategoryUi(category)
    val bg by animateColorAsState(
        targetValue = if (hk.isDark) meta.darkBg else meta.lightBg,
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "catTileBg",
    )
    val tint by animateColorAsState(
        targetValue = if (hk.isDark) meta.darkTint else meta.lightTint,
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "catTileTint",
    )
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
    PaymentMethodUi("KHALTI", "Khalti", Color(0xFF5C2D91)),
    PaymentMethodUi("IMEPAY", "IME Pay", Color(0xFFE31E24)),
    PaymentMethodUi("CASH", "Cash", Color(0xFF0E7A55)),
)

fun formatPaymentMethodLabel(method: String): String =
    PAYMENT_METHOD_OPTIONS.firstOrNull { it.id.equals(method, ignoreCase = true) }?.label ?: method

/**
 * Crisp native Compose vector logos matching the official eSewa, Khalti, IME Pay, Bank, and Cash brand icons.
 */
@Composable
fun PaymentMethodLogo(
    method: String,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier,
) {
    when (method.uppercase()) {
        "ESEWA" -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawCircle(color = Color(0xFF60BB46), radius = w * 0.48f)
            val stroke = Stroke(width = w * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawArc(
                color = Color.White,
                startAngle = -140f,
                sweepAngle = 310f,
                useCenter = false,
                topLeft = Offset(w * 0.25f, h * 0.26f),
                size = Size(w * 0.48f, h * 0.48f),
                style = stroke,
            )
            drawLine(
                color = Color.White,
                start = Offset(w * 0.26f, h * 0.54f),
                end = Offset(w * 0.72f, h * 0.41f),
                strokeWidth = w * 0.09f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color.White,
                start = Offset(w * 0.78f, h * 0.50f),
                end = Offset(w * 0.96f, h * 0.50f),
                strokeWidth = w * 0.085f,
                cap = StrokeCap.Round,
            )
        }

        "KHALTI" -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            // Side amber-gold pocket tab
            val tab = Path().apply {
                moveTo(w * 0.20f, h * 0.27f)
                lineTo(w * 0.06f, h * 0.29f)
                lineTo(w * 0.09f, h * 0.51f)
                lineTo(w * 0.22f, h * 0.49f)
                close()
            }
            drawPath(tab, color = Color(0xFFF5A623))
            // Purple pocket shield
            val pocket = Path().apply {
                moveTo(w * 0.20f, h * 0.16f)
                lineTo(w * 0.86f, h * 0.16f)
                lineTo(w * 0.81f, h * 0.65f)
                lineTo(w * 0.53f, h * 0.85f)
                lineTo(w * 0.25f, h * 0.65f)
                close()
            }
            drawPath(pocket, color = Color(0xFF5C2D91))
            val stroke = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawLine(Color.White, Offset(w * 0.40f, h * 0.29f), Offset(w * 0.40f, h * 0.65f), stroke.width, StrokeCap.Round)
            drawLine(Color.White, Offset(w * 0.64f, h * 0.29f), Offset(w * 0.44f, h * 0.47f), stroke.width, StrokeCap.Round)
            drawLine(Color.White, Offset(w * 0.44f, h * 0.47f), Offset(w * 0.65f, h * 0.65f), stroke.width, StrokeCap.Round)
        }

        "IMEPAY" -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawRoundRect(
                color = Color(0xFFE31E24),
                cornerRadius = CornerRadius(w * 0.20f, h * 0.20f),
            )
            // Iconic soaring white paper plane
            val plane = Path().apply {
                moveTo(w * 0.78f, h * 0.22f)
                lineTo(w * 0.20f, h * 0.40f)
                lineTo(w * 0.39f, h * 0.54f)
                lineTo(w * 0.67f, h * 0.33f)
                lineTo(w * 0.46f, h * 0.59f)
                lineTo(w * 0.62f, h * 0.74f)
                close()
            }
            drawPath(plane, color = Color.White)
            val tail = Path().apply {
                moveTo(w * 0.40f, h * 0.56f)
                lineTo(w * 0.40f, h * 0.74f)
                lineTo(w * 0.50f, h * 0.64f)
                close()
            }
            drawPath(tail, color = Color(0xFFFFCDD2))
        }

        "BANK" -> Canvas(modifier = modifier.size(size)) {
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
) {
    val hk = LocalHisaabColors.current
    val ring = ringColor ?: hk.brass.copy(alpha = 0.55f)
    if (!avatarUrl.isNullOrBlank()) {
        val context = LocalContext.current
        val px = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(48) }
        val request = remember(avatarUrl, px) {
            ImageRequest.Builder(context)
                .data(avatarUrl)
                .size(px, px)
                .crossfade(100)
                .memoryCacheKey("${avatarUrl}_$px")
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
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
    modifier: Modifier = Modifier,
) {
    val progress by animateFloatAsState(
        targetValue = if (isDark) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = 280f,
        ),
        label = "themeIconProgress",
    )
    val iconColor by animateColorAsState(
        targetValue = if (isDark) moonColor else sunColor,
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "themeIconColor",
    )

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val clamped = progress.coerceIn(0f, 1f)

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
 * Works cleanly on both dark/crimson headers (onHero = true) and standard light/dark surfaces.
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

    val thumbOffset by animateDpAsState(
        targetValue = if (isDark) trackWidth - thumbSize - 4.dp else 4.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = 340f,
        ),
        label = "themeThumbOffset",
    )
    val trackColor by animateColorAsState(
        targetValue = when {
            isDark && onHero -> Color(0xFF1F1629)
            isDark -> Color(0xFF231C30)
            onHero -> Color(0xFFFDE68A).copy(alpha = 0.34f)
            else -> Color(0xFFFCE8C3)
        },
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "themeTrackColor",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isDark -> Color(0xFFF6D277).copy(alpha = 0.55f)
            onHero -> Color.White.copy(alpha = 0.5f)
            else -> Color(0xFFD99B26).copy(alpha = 0.55f)
        },
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "themeBorderColor",
    )
    val thumbBg by animateColorAsState(
        targetValue = if (isDark) Color(0xFF342A47) else Color.White,
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "themeThumbBg",
    )
    val decorProgress by animateFloatAsState(
        targetValue = if (isDark) 1f else 0f,
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "themeDecor",
    )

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
            val nightAlpha = decorProgress.coerceIn(0f, 1f)
            val dayAlpha = (1f - nightAlpha).coerceIn(0f, 1f)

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
                isDark = isDark,
                size = 18.dp,
                sunColor = Color(0xFFD97706),
                moonColor = Color(0xFFF6D277),
            )
        }
    }
}
