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
import kotlin.math.roundToInt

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

private const val GRADIENT_FULL_GREEN_MINUTES = 6.0 * 24.0 * 60.0 // 6 天及以上全绿

private val DEADLINE_GRADIENT_LIGHT = listOf(
    0.00 to intArrayOf(0xDC, 0x26, 0x26), // <= 0h: 红色
    0.25 to intArrayOf(0xC2, 0x41, 0x0C), // ~1.5d: 深橙
    0.50 to intArrayOf(0xA1, 0x62, 0x07), // ~3.0d: 深琥珀黄
    0.75 to intArrayOf(0x4D, 0x7C, 0x0F), // ~4.5d: 深黄绿
    1.00 to intArrayOf(0x04, 0x78, 0x57)  // >= 6.0d: 深翠绿
)

private val DEADLINE_GRADIENT_DARK = listOf(
    0.00 to intArrayOf(0xF8, 0x71, 0x71), // <= 0h: 柔红
    0.25 to intArrayOf(0xFB, 0x92, 0x3C), // ~1.5d: 柔橙
    0.50 to intArrayOf(0xFA, 0xCC, 0x15), // ~3.0d: 暖黄
    0.75 to intArrayOf(0xA3, 0xE6, 0x35), // ~4.5d: 嫩绿
    1.00 to intArrayOf(0x34, 0xD3, 0x99)  // >= 6.0d: 翠绿
)

/**
 * 计算剩余时间对应的平滑渐变 RGB 颜色（6 天以上为绿，6 天以内平滑渐变至红）。
 */
fun deadlineGradientRgb(minutesLeft: Long, isDark: Boolean): Int {
    val t = (minutesLeft.toDouble() / GRADIENT_FULL_GREEN_MINUTES).coerceIn(0.0, 1.0)
    val stops = if (isDark) DEADLINE_GRADIENT_DARK else DEADLINE_GRADIENT_LIGHT
    for (i in 0 until stops.size - 1) {
        val (t0, c0) = stops[i]
        val (t1, c1) = stops[i + 1]
        if (t <= t1) {
            val local = if (t1 <= t0) 0.0 else (t - t0) / (t1 - t0)
            val r = (c0[0] + (c1[0] - c0[0]) * local).roundToInt().coerceIn(0, 255)
            val g = (c0[1] + (c1[1] - c0[1]) * local).roundToInt().coerceIn(0, 255)
            val b = (c0[2] + (c1[2] - c0[2]) * local).roundToInt().coerceIn(0, 255)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    val c = stops.last().second
    return (0xFF shl 24) or (c[0] shl 16) or (c[1] shl 8) or c[2]
}

/**
 * 返回剩余时间胶囊的 Pair<前景文字色, 柔和背景色>（6 天以上全绿，6 天以内平滑渐变至红）。
 */
fun CloudPalette.deadlineGradientColors(minutesLeft: Long): Pair<Color, Color> {
    val fg = Color(deadlineGradientRgb(minutesLeft, isDark))
    val bg = fg.copy(alpha = if (isDark) 0.16f else 0.12f)
    return fg to bg
}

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
