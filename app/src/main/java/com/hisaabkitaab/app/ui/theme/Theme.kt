package com.hisaabkitaab.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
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
    val crimson: Color,
    val crimsonDark: Color,
    val crimsonSoft: Color,
    val crimsonText: Color,
    val settled: Color,
    val settledSoft: Color,
    val settledText: Color,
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
    crimson = Color(0xFFB3202E),
    crimsonDark = Color(0xFF8C1622),
    crimsonSoft = Color(0xFFFCE8EA),
    crimsonText = Color(0xFFA31826),
    settled = Color(0xFF0A6E4B),
    settledSoft = Color(0xFFE2F5EC),
    settledText = Color(0xFF065438),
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
    crimson = Color(0xFFD92B3E),
    crimsonDark = Color(0xFFA31B2A),
    crimsonSoft = Color(0xFF421820),
    crimsonText = Color(0xFFFFA4AE),
    settled = Color(0xFF0E7A55),
    settledSoft = Color(0xFF103428),
    settledText = Color(0xFF6EE7B7),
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

val LocalHisaabColors = compositionLocalOf { LightHisaabColors }
val LocalCalendarSystem = staticCompositionLocalOf { CalendarSystem.AD }

@Composable
private fun animateThemeColor(target: Color): Color {
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing),
        label = "themeColor",
    )
    return color
}

@Composable
fun HisaabKitaabTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val target = if (darkTheme) DarkHisaabColors else LightHisaabColors
    val hk = HisaabColors(
        isDark = darkTheme,
        crimson = animateThemeColor(target.crimson),
        crimsonDark = animateThemeColor(target.crimsonDark),
        crimsonSoft = animateThemeColor(target.crimsonSoft),
        crimsonText = animateThemeColor(target.crimsonText),
        settled = animateThemeColor(target.settled),
        settledSoft = animateThemeColor(target.settledSoft),
        settledText = animateThemeColor(target.settledText),
        brass = animateThemeColor(target.brass),
        brassSoft = animateThemeColor(target.brassSoft),
        brassText = animateThemeColor(target.brassText),
        canvas = animateThemeColor(target.canvas),
        card = animateThemeColor(target.card),
        cardAlt = animateThemeColor(target.cardAlt),
        border = animateThemeColor(target.border),
        inkPrimary = animateThemeColor(target.inkPrimary),
        inkSecondary = animateThemeColor(target.inkSecondary),
        inkMuted = animateThemeColor(target.inkMuted),
    )
    val m3Scheme = if (darkTheme) {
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

    CompositionLocalProvider(LocalHisaabColors provides hk) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = HisaabTypography,
            content = content,
        )
    }
}
