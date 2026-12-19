package com.hualala.linyu.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Android mapping of the unmodified, upstream DESIGN.md. Use roles rather than raw hex. */
internal object Wishdrift {
    val Action = Color(0xFF0B5BE4)
    val ActionDeep = Color(0xFF0846B8)
    val ActionHighlight = Color(0xFF1466F0)
    val Data = Action
    val RingStart = Color(0xFF89B9FF)
    val OnAction = Color.White
    val HeroStops = listOf(Color(0xFF3B7CFF), Action, ActionDeep)
    val Shadow = Color(0xFF1B2A55)
    val LightBodyInk = Color(0xFF5F6675)
    val LightOkInk = Color(0xFF116C4D)
    val LightWarnInk = Color(0xFF8F4B0D)
    val LightAlertInk = Color(0xFFAA4739)
    val CourseLight = listOf(0xFFE7EEE3, 0xFFE4ECFD, 0xFFF8F1DA, 0xFFF8EAE6, 0xFFE8EDF9, 0xFFF4EFE6)
    val CourseDark = listOf(0xFF253F38, 0xFF20365E, 0xFF493B24, 0xFF4D302F, 0xFF303555, 0xFF3B3741)
    val CourseMark = listOf(0xFF386448, 0xFF0B5BE4, 0xFF916115, 0xFFAA4739, 0xFF515E91, 0xFF715F44)
    val Margin = 20.dp
    val CardPadding = 18.dp
    val CardGap = 14.dp
    val GridGap = 12.dp
    val SectionGap = 26.dp
    val ActionHeight = 56.dp
    val NavHeight = 64.dp
    val ChipHeight = 36.dp
    val BadgeSize = 28.dp
    val IconTileSize = 40.dp
    val Stroke = 1.dp
    val Tile = RoundedCornerShape(18.dp)
    val Card = RoundedCornerShape(26.dp)
    val Hero = RoundedCornerShape(30.dp)
    val Pill = RoundedCornerShape(percent = 50)
    val Shapes = Shapes(
        extraSmall = RoundedCornerShape(8.dp), small = Tile, medium = Card,
        large = Card, extraLarge = Hero
    )

    data class Palette(
        val canvas: Color, val surface: Color, val tile: Color, val hairline: Color,
        val skyTop: Color, val skyMid: Color, val skyLow: Color,
        val haze: Color, val peach: Color, val cloud: Color,
        val ink: Color, val secondary: Color, val tertiary: Color, val link: Color,
        val ok: Color, val okFill: Color, val warn: Color, val warnFill: Color,
        val alert: Color, val alertFill: Color
    )
    private fun c(value: Long) = Color(value)
    val Light = Palette(
        c(0xFFF3F6FE), Color.White, c(0xFFE4ECFD), c(0xFFC9D0E0),
        Color.White, c(0xFFF3F6FE), c(0xFFDDE5FB),
        c(0xFFE8EDF9), c(0xFFF8EAE6), Color.White,
        c(0xFF0D1017), LightBodyInk, c(0xFF9AA1B2), Action,
        c(0xFF1FA971), c(0xFFDDF4E9), c(0xFFE29D35), c(0xFFF8F1DA),
        c(0xFFF0705A), c(0xFFFDE7E2)
    )
    val Dark = Palette(
        c(0xFF101525), c(0xFF1B2336), c(0xFF233860), c(0xFF37445D),
        c(0xFF0B0F1A), c(0xFF11192B), c(0xFF19294B),
        c(0xFF23345A), c(0xFF4D302F), c(0xFF23304A),
        c(0xFFF4F7FF), c(0xFFB0BAD0), c(0xFF8490AB), c(0xFF90B9FF),
        c(0xFF61D4A6), c(0xFF163C34), c(0xFFF3C36B), c(0xFF45341F),
        c(0xFFFF9480), c(0xFF4F2A2A)
    )
    val HeroFigure = style(46, 48, FontWeight.Bold, -1.6).copy(fontFeatureSettings = "tnum")
    val Meta = style(13, 17, FontWeight.Normal)
    val Tag = style(12, 16, FontWeight.SemiBold)
    val Wordmark = style(50, 53, FontWeight.Black, -2.2)
    val Display = style(34, 38, FontWeight.Bold, -1.0)
    val Section = style(20, 24, FontWeight.ExtraBold, -0.4)
    val Figure = style(24, 26, FontWeight.Bold, -0.5)
    val RowTitle = style(15, 20, FontWeight.SemiBold, -0.2)
    val Body = style(15, 21, FontWeight.Normal)
    val ActionLabel = style(17, 22, FontWeight.Bold)
    private fun style(size: Int, height: Int, weight: FontWeight, spacing: Double = 0.0) =
        TextStyle(fontFamily = FontFamily.SansSerif, fontSize = size.sp,
            lineHeight = height.sp, fontWeight = weight, letterSpacing = spacing.sp)
    val Typography = Typography(
        displayLarge = Wordmark, displayMedium = Display,
        headlineLarge = style(30, 35, FontWeight.ExtraBold, -1.0),
        headlineMedium = Section, titleLarge = Section, titleMedium = RowTitle,
        bodyLarge = style(16, 23, FontWeight.Normal),
        bodyMedium = Body, bodySmall = style(12, 17, FontWeight.Normal),
        labelLarge = ActionLabel, labelMedium = style(13, 17, FontWeight.SemiBold)
    )
}

internal val LocalCumulusEnabled = staticCompositionLocalOf { true }
internal val CumulusPalette: Wishdrift.Palette
    @Composable get() = if (AppColors.isDark) Wishdrift.Dark else Wishdrift.Light

internal val LocalSetCumulus = staticCompositionLocalOf<(Boolean) -> Unit> { {} }
internal val LocalCumulusBackdropScope = staticCompositionLocalOf<String?> { null }
internal fun cumulusColors(dark: Boolean): AppColorSet {
    val p = if (dark) Wishdrift.Dark else Wishdrift.Light
    return AppColorSet(p.canvas, p.surface, p.surface, p.ink, p.link, p.ink, if (dark) p.secondary else Wishdrift.LightBodyInk,
        if (dark) p.ok else Wishdrift.LightOkInk,
        if (dark) p.warn else Wishdrift.LightWarnInk,
        if (dark) p.alert else Wishdrift.LightAlertInk, p.tile, p.tile, p.hairline, dark)
}

