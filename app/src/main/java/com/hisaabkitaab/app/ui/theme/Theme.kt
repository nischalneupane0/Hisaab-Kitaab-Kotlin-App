package com.hisaabkitaab.app.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.abs
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hisaabkitaab.app.R
import com.hisaabkitaab.app.core.date.CalendarSystem

/**
 * Standard Android Material 3 icon, avatar, and touch-target dimensions used consistently app-wide.
 */
object HisaabSizes {
    val iconNav = 24.dp        // TopAppBar, NavigationDrawer, primary IconButtons
    val iconButton = 18.dp     // Standard leading icon inside Buttons & FilterChips
    val iconInline = 16.dp     // Compact metadata, arrows, inline status icons
    val iconMicro = 14.dp      // Micro badges inside pills
    val touchTarget = 48.dp    // Standard Android accessible tap target
    val avatarSmall = 28.dp    // Transfer & activity rows
    val avatarMedium = 40.dp   // Members list & payment receipts
    val avatarLarge = 52.dp    // Navigation drawer profile header
    val categoryTile = 44.dp   // Expense category emoji container
    val paymentLogoCard = 24.dp
    val paymentLogoBadge = 16.dp
}

val PlusJakartaSansFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold),
)

val FrauncesDisplayFamily = FontFamily(
    Font(R.font.fraunces_bold, FontWeight.Bold),
    Font(R.font.fraunces_bold, FontWeight.ExtraBold),
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
    Font(R.font.jetbrains_mono_bold, FontWeight.ExtraBold),
)

val HisaabTypography = Typography(
    displayLarge = TextStyle(fontFamily = FrauncesDisplayFamily, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp),
    displayMedium = TextStyle(fontFamily = FrauncesDisplayFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    displaySmall = TextStyle(fontFamily = FrauncesDisplayFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineLarge = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineMedium = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, lineHeight = 27.sp),
    headlineSmall = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleLarge = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 23.sp),
    titleMedium = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 21.sp),
    titleSmall = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 15.sp),
    labelSmall = TextStyle(fontFamily = PlusJakartaSansFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 14.sp),
)

@Immutable
data class HisaabColors(
    val isDark: Boolean,
    val darkProgress: Float,
    val crimson: Color,
    val crimsonDark: Color,
    val crimsonSoft: Color,
    val crimsonText: Color,
    val brandHisaab: Color,
    val settled: Color,
    val settledSoft: Color,
    val settledText: Color,
    val brandKitaab: Color,
    val brass: Color,
    val brassSoft: Color,
    val brassText: Color,
    val canvas: Color,
    val card: Color,
    val cardAlt: Color,
    val border: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
)

val LightHisaabColors = HisaabColors(
    isDark = false,
    darkProgress = 0f,
    crimson = Color(0xFFB3202E),
    crimsonDark = Color(0xFF8C1622),
    crimsonSoft = Color(0xFFFCE8EA),
    crimsonText = Color(0xFFA31826),
    brandHisaab = Color(0xFFB3202E),
    settled = Color(0xFF0A6E4B),
    settledSoft = Color(0xFFE2F5EC),
    settledText = Color(0xFF065438),
    brandKitaab = Color(0xFF0A6E4B),
    brass = Color(0xFFC9922C),
    brassSoft = Color(0xFFFCF2D6),
    brassText = Color(0xFF7A5009),
    canvas = Color(0xFFF6F1E7),
    card = Color(0xFFFFFFFF),
    cardAlt = Color(0xFFFAF4E8),
    border = Color(0xFFD8C4A3),
    inkPrimary = Color(0xFF1A1110),
    inkSecondary = Color(0xFF4A3733),
    inkMuted = Color(0xFF6E5954),
)

val DarkHisaabColors = HisaabColors(
    isDark = true,
    darkProgress = 1f,
    crimson = Color(0xFFD92B3E),
    crimsonDark = Color(0xFFA31B2A),
    crimsonSoft = Color(0xFF421820),
    crimsonText = Color(0xFFFF6B7A),
    brandHisaab = Color(0xFFFF4D5E),
    settled = Color(0xFF0E7A55),
    settledSoft = Color(0xFF103428),
    settledText = Color(0xFF2EE58D),
    brandKitaab = Color(0xFF22E584),
    brass = Color(0xFFEAB84B),
    brassSoft = Color(0xFF3B2A10),
    brassText = Color(0xFFFDE68A),
    canvas = Color(0xFF0E0B0B),
    card = Color(0xFF1A1515),
    cardAlt = Color(0xFF261F1E),
    border = Color(0xFF63514D),
    inkPrimary = Color(0xFFFFFBF4),
    inkSecondary = Color(0xFFE0D2C4),
    inkMuted = Color(0xFFB8A798),
)

@Stable
class ThemeDragController {
    /** Live 0f (Light) .. 1f (Dark) scrub progress while dragging the theme switch, or null at rest. */
    var dragProgress by mutableStateOf<Float?>(null)
    /** Exact progress at the moment the user lifted their finger, preventing any frame-gap snap/replay. */
    var lastReleaseProgress: Float? = null
}

val LocalHisaabColors = compositionLocalOf { LightHisaabColors }
val LocalThemeDragController = staticCompositionLocalOf<ThemeDragController?> { null }
val LocalCalendarSystem = staticCompositionLocalOf { CalendarSystem.AD }
val LocalIsOnline = compositionLocalOf { true }

private fun buildM3ColorScheme(hk: HisaabColors, darkTheme: Boolean): ColorScheme =
    if (darkTheme) {
        darkColorScheme(
            primary = hk.crimson,
            onPrimary = Color.White,
            primaryContainer = hk.crimsonSoft,
            onPrimaryContainer = hk.crimsonText,
            secondary = hk.settled,
            onSecondary = Color.White,
            secondaryContainer = hk.settledSoft,
            onSecondaryContainer = hk.settledText,
            tertiary = hk.brass,
            onTertiary = Color(0xFF1F0C04),
            background = hk.canvas,
            onBackground = hk.inkPrimary,
            surface = hk.card,
            onSurface = hk.inkPrimary,
            surfaceVariant = hk.cardAlt,
            onSurfaceVariant = hk.inkSecondary,
            surfaceContainer = hk.card,
            surfaceContainerHigh = hk.cardAlt,
            surfaceContainerHighest = hk.cardAlt,
            outline = hk.border,
            outlineVariant = hk.border.copy(alpha = 0.6f),
        )
    } else {
        lightColorScheme(
            primary = hk.crimson,
            onPrimary = Color.White,
            primaryContainer = hk.crimsonSoft,
            onPrimaryContainer = hk.crimsonText,
            secondary = hk.settled,
            onSecondary = Color.White,
            secondaryContainer = hk.settledSoft,
            onSecondaryContainer = hk.settledText,
            tertiary = hk.brass,
            onTertiary = Color(0xFF1F0C04),
            background = hk.canvas,
            onBackground = hk.inkPrimary,
            surface = hk.card,
            onSurface = hk.inkPrimary,
            surfaceVariant = hk.cardAlt,
            onSurfaceVariant = hk.inkSecondary,
            surfaceContainer = hk.card,
            surfaceContainerHigh = hk.cardAlt,
            surfaceContainerHighest = hk.cardAlt,
            outline = hk.border,
            outlineVariant = hk.border.copy(alpha = 0.6f),
        )
    }

private val LightM3ColorScheme = buildM3ColorScheme(LightHisaabColors, darkTheme = false)
private val DarkM3ColorScheme = buildM3ColorScheme(DarkHisaabColors, darkTheme = true)

private fun lerpHisaabColors(darkTheme: Boolean, t: Float): HisaabColors {
    if (t <= 0.001f) return LightHisaabColors
    if (t >= 0.999f) return DarkHisaabColors
    return HisaabColors(
        isDark = darkTheme,
        darkProgress = t,
        crimson = lerp(LightHisaabColors.crimson, DarkHisaabColors.crimson, t),
        crimsonDark = lerp(LightHisaabColors.crimsonDark, DarkHisaabColors.crimsonDark, t),
        crimsonSoft = lerp(LightHisaabColors.crimsonSoft, DarkHisaabColors.crimsonSoft, t),
        crimsonText = lerp(LightHisaabColors.crimsonText, DarkHisaabColors.crimsonText, t),
        brandHisaab = lerp(LightHisaabColors.brandHisaab, DarkHisaabColors.brandHisaab, t),
        settled = lerp(LightHisaabColors.settled, DarkHisaabColors.settled, t),
        settledSoft = lerp(LightHisaabColors.settledSoft, DarkHisaabColors.settledSoft, t),
        settledText = lerp(LightHisaabColors.settledText, DarkHisaabColors.settledText, t),
        brandKitaab = lerp(LightHisaabColors.brandKitaab, DarkHisaabColors.brandKitaab, t),
        brass = lerp(LightHisaabColors.brass, DarkHisaabColors.brass, t),
        brassSoft = lerp(LightHisaabColors.brassSoft, DarkHisaabColors.brassSoft, t),
        brassText = lerp(LightHisaabColors.brassText, DarkHisaabColors.brassText, t),
        canvas = lerp(LightHisaabColors.canvas, DarkHisaabColors.canvas, t),
        card = lerp(LightHisaabColors.card, DarkHisaabColors.card, t),
        cardAlt = lerp(LightHisaabColors.cardAlt, DarkHisaabColors.cardAlt, t),
        border = lerp(LightHisaabColors.border, DarkHisaabColors.border, t),
        inkPrimary = lerp(LightHisaabColors.inkPrimary, DarkHisaabColors.inkPrimary, t),
        inkSecondary = lerp(LightHisaabColors.inkSecondary, DarkHisaabColors.inkSecondary, t),
        inkMuted = lerp(LightHisaabColors.inkMuted, DarkHisaabColors.inkMuted, t),
    )
}

@Composable
fun HisaabKitaabTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // Single scalar Animatable + live drag scrubbing:
    // - While dragging the Light/Dark switch, the entire app theme scrubs 1:1 with the thumb (0f..1f)
    // - On release, smoothly continues from the exact release point to 0f or 1f with zero jump
    val dragController = remember { ThemeDragController() }
    val progressAnim = remember { Animatable(if (darkTheme) 1f else 0f) }
    val liveDrag = dragController.dragProgress

    LaunchedEffect(liveDrag) {
        if (liveDrag != null) {
            progressAnim.snapTo(liveDrag.coerceIn(0f, 1f))
        }
    }

    LaunchedEffect(darkTheme, liveDrag == null) {
        if (liveDrag == null) {
            // Sync immediately to the exact finger-lift position so there is never a jump-back or replay
            dragController.lastReleaseProgress?.let { released ->
                progressAnim.snapTo(released.coerceIn(0f, 1f))
                dragController.lastReleaseProgress = null
            }
            val target = if (darkTheme) 1f else 0f
            val distance = abs(target - progressAnim.value)
            if (distance > 0.02f) {
                val duration = (360f * distance).toInt().coerceIn(70, 360)
                progressAnim.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = duration, easing = FastOutSlowInEasing),
                )
            } else {
                progressAnim.snapTo(target)
            }
        }
    }

    val darkProgress = liveDrag?.coerceIn(0f, 1f) ?: progressAnim.value
    val visualDark = darkProgress >= 0.5f
    val hk = remember(visualDark, darkProgress) { lerpHisaabColors(visualDark, darkProgress) }
    val m3Scheme = remember(visualDark, darkProgress) {
        when {
            darkProgress <= 0.001f -> LightM3ColorScheme
            darkProgress >= 0.999f -> DarkM3ColorScheme
            else -> buildM3ColorScheme(hk, visualDark)
        }
    }

    CompositionLocalProvider(
        LocalHisaabColors provides hk,
        LocalThemeDragController provides dragController,
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = HisaabTypography,
            content = content,
        )
    }
}
