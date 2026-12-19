package com.hualala.linyu.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.material.ripple
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import com.hualala.linyu.utils.BackgroundState

enum class ThemeMode { SYSTEM, LIGHT, DARK }

internal fun parseThemeMode(raw: String?): ThemeMode =
    runCatching { ThemeMode.valueOf(raw ?: ThemeMode.SYSTEM.name) }.getOrDefault(ThemeMode.SYSTEM)

internal fun resolveDarkTheme(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}

val LightColors = AppColorSet(
    Background = Color(0xFFFFF3E7),
    Card = Color(0xECFFFAF4),
    SolidSurface = Color(0xFFFFFAF4),
    Primary = Color(0xFF37170E),
    Accent = Color(0xFFC54A0A),
    TextPrimary = Color(0xFF37170E),
    TextSecondary = Color(0xFF705041),
    Success = Color(0xFF347340), Warning = Color(0xFFA45509),
    Danger = Color(0xFFBA3B22), ActiveBg = Color(0xFFFFE8D0),
    SurfaceVariant = Color(0xFFFFE9D4),
    Border = Color(0xF2FFFFFF),
    isDark = false
)

val DarkColors = AppColorSet(
    Background = Color(0xFF2D1C17),
    Card = Color(0xEA38251B),
    SolidSurface = Color(0xFF3D271E),
    Primary = Color(0xFFFFEEE4),
    Accent = Color(0xFFFFAD75),
    TextPrimary = Color(0xFFFFEEE4),
    TextSecondary = Color(0xFFD7AF9A),
    Success = Color(0xFF9AC881), Warning = Color(0xFFFFB45D),
    Danger = Color(0xFFFF9881), ActiveBg = Color(0xFF4C2D20),
    SurfaceVariant = Color(0xFF4C3125),
    Border = Color(0x3DFFC7A4),
    isDark = true
)

data class AppColorSet(
    val Background: Color, val Card: Color,
    val SolidSurface: Color = Color.White,
    val Primary: Color, val Accent: Color,
    val TextPrimary: Color, val TextSecondary: Color,
    val Success: Color, val Warning: Color,
    val Danger: Color, val ActiveBg: Color,
    val SurfaceVariant: Color,
    val Border: Color = Color(0x18FFFFFF),
    val isDark: Boolean = false
)

val LocalAppColors = staticCompositionLocalOf { LightColors }
val LocalThemeMode = compositionLocalOf { mutableStateOf(ThemeMode.SYSTEM) }

/** Convenience: use AppColors.xxx in composable functions */
object AppColors {
    val Background: Color @Composable get() = LocalAppColors.current.Background
    val Card: Color @Composable get() = LocalAppColors.current.Card
    val SolidSurface: Color @Composable get() = LocalAppColors.current.SolidSurface
    val Primary: Color @Composable get() = LocalAppColors.current.Primary
    val Accent: Color @Composable get() = LocalAppColors.current.Accent
    val TextPrimary: Color @Composable get() = LocalAppColors.current.TextPrimary
    val TextSecondary: Color @Composable get() = LocalAppColors.current.TextSecondary
    val Success: Color @Composable get() = LocalAppColors.current.Success
    val Warning: Color @Composable get() = LocalAppColors.current.Warning
    val Danger: Color @Composable get() = LocalAppColors.current.Danger
    val ActiveBg: Color @Composable get() = LocalAppColors.current.ActiveBg
    val Border: Color @Composable get() = LocalAppColors.current.Border
    val isDark: Boolean @Composable get() = LocalAppColors.current.isDark
}

/**
 * 按「指定模式」渲染主题。
 * 与 [LinYuTheme] 的区别：它不读取全局状态，而是渲染传入的 mode，
 * 供主题切换动画同时叠加两层（旧主题 + 新主题）使用。
 */
@Composable
fun LinYuThemeSpecific(mode: ThemeMode, content: @Composable () -> Unit) {
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = resolveDarkTheme(mode, systemDark)
    val base = if (dark) DarkColors else LightColors
    val isCumulus = LocalCumulusEnabled.current
    val customAccent = LocalCumulusBackdropScope.current?.let(BackgroundState::config)
        ?.takeIf { it.enabled }?.themeColor?.let { Color(it) }
    val set = if (isCumulus) cumulusColors(dark)
        else if (customAccent != null) base.copy(Accent = customAccent) else base
    val scheme = if (dark) darkColorScheme(
        primary = set.Accent, background = set.Background, surface = set.SolidSurface,
        surfaceContainer = set.SolidSurface, surfaceContainerHigh = set.SolidSurface,
        surfaceContainerHighest = set.SolidSurface,
        onPrimary = if(isCumulus) Wishdrift.Dark.canvas else Color(0xFF392016), secondary = set.TextSecondary,
        surfaceVariant = set.SurfaceVariant, onSurface = set.TextPrimary,
        onBackground = set.TextPrimary, onSurfaceVariant = set.TextSecondary, error = set.Danger
    ) else lightColorScheme(
        primary = set.Accent, background = set.Background, surface = set.SolidSurface,
        surfaceContainer = set.SolidSurface, surfaceContainerHigh = set.SolidSurface,
        surfaceContainerHighest = set.SolidSurface,
        onPrimary = Color.White, secondary = set.TextSecondary,
        surfaceVariant = set.SurfaceVariant, onSurface = set.TextPrimary,
        onBackground = set.TextPrimary, onSurfaceVariant = set.TextSecondary, error = set.Danger
    )
    CompositionLocalProvider(
        LocalAppColors provides set,
        // 全局提供更明显的点击涟漪（默认涟漪太淡，感知不到）
        LocalIndication provides ripple(color = set.Accent.copy(alpha = 0.35f))
    ) {
        if (isCumulus) MaterialTheme(colorScheme = scheme, shapes = Wishdrift.Shapes,
            typography = Wishdrift.Typography, content = content)
        else MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** 跟随 [LocalThemeMode] 的常规入口 */
@Composable
fun LinYuTheme(content: @Composable () -> Unit) {
    val themeMode by LocalThemeMode.current
    LinYuThemeSpecific(themeMode, content)
}
