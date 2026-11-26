package cn.edu.bupt.cloud.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class CloudPalette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val border: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val accent: Color,
    val accentSoft: Color,
    val ok: Color,
    val okSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val holidayBg: Color,
    val holidayInk: Color
)

private val LightPalette = CloudPalette(
    isDark = false,
    bg = Color(0xFFF7F7F7),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFEFEFF0),
    border = Color(0xFFE8E8EA),
    ink = Color(0xFF1A1A1A),
    ink2 = Color(0xFF666666),
    ink3 = Color(0xFF999999),
    accent = Color(0xFF3482FF),
    accentSoft = Color(0xFFE8F1FF),
    ok = Color(0xFF1FA15D),
    okSoft = Color(0xFFE7F7EE),
    warn = Color(0xFFEB6E1F),
    warnSoft = Color(0xFFFFF1E6),
    danger = Color(0xFFE53935),
    dangerSoft = Color(0xFFFDECEC),
    holidayBg = Color(0xFFE3F0FF),
    holidayInk = Color(0xFF256AD6)
)

private val DarkPalette = CloudPalette(
    isDark = true,
    bg = Color(0xFF000000),
    surface = Color(0xFF1C1C1E),
    surfaceMuted = Color(0xFF262629),
    border = Color(0xFF2C2C2E),
    ink = Color(0xFFF2F2F7),
    ink2 = Color(0xFF98989F),
    ink3 = Color(0xFF636366),
    accent = Color(0xFF277AF7),
    accentSoft = Color(0xFF132645),
    ok = Color(0xFF34C759),
    okSoft = Color(0xFF132B1D),
    warn = Color(0xFFFF9F0A),
    warnSoft = Color(0xFF302210),
    danger = Color(0xFFFF453A),
    dangerSoft = Color(0xFF331616),
    holidayBg = Color(0xFF132642),
    holidayInk = Color(0xFF7CB4FF)
)

val LocalCloudPalette = staticCompositionLocalOf { LightPalette }

val TabularStyle = TextStyle(fontFeatureSettings = "tnum")

private val MiuixTypography = Typography(
    titleLarge = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
)

private val MiuixShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

/**
 * Deterministic calm MIUIX course block palette (returns Pair<BackgroundColor, TextColor>).
 */
fun courseBlockColors(courseName: String, isDark: Boolean): Pair<Color, Color> {
    val lightPairs = listOf(
        Color(0xFFEAF2FF) to Color(0xFF1F63D8),
        Color(0xFFE8F7EE) to Color(0xFF177D47),
        Color(0xFFFFF1E6) to Color(0xFFB85414),
        Color(0xFFF1EFFF) to Color(0xFF5344B8),
        Color(0xFFE8F6F8) to Color(0xFF15727E),
        Color(0xFFFCECEF) to Color(0xFFA82C4C),
        Color(0xFFF4F5E6) to Color(0xFF5E661A)
    )
    val darkPairs = listOf(
        Color(0xFF132645) to Color(0xFF8AB8FF),
        Color(0xFF132B1E) to Color(0xFF7BE0A3),
        Color(0xFF302114) to Color(0xFFFFB273),
        Color(0xFF211E3C) to Color(0xFFB4AAFF),
        Color(0xFF142A2E) to Color(0xFF78D5E0),
        Color(0xFF311921) to Color(0xFFFF96B2),
        Color(0xFF262717) to Color(0xFFD5D982)
    )
    val idx = (courseName.hashCode() and 0x7FFFFFFF) % lightPairs.size
    return if (isDark) darkPairs[idx] else lightPairs[idx]
}

@Composable
fun BuptCloudTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            background = palette.bg,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.ink2,
            outline = palette.border,
            error = palette.danger
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            background = palette.bg,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.ink2,
            outline = palette.border,
            error = palette.danger
        )
    }

    CompositionLocalProvider(LocalCloudPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MiuixTypography,
            shapes = MiuixShapes,
            content = content
        )
    }
}
