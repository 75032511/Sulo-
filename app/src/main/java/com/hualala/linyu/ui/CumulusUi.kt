package com.hualala.linyu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hualala.linyu.ui.theme.*
import kotlin.math.*

@Composable
internal fun Modifier.cumulusSky(hero: Boolean = false): Modifier {
    val p = CumulusPalette
    return drawBehind {
        val bottom = size.height
        if (bottom <= 0f) return@drawBehind
        drawRect(Brush.verticalGradient(0f to p.skyTop, .47f to p.skyMid, .84f to p.skyLow,
            1f to p.skyLow, endY = bottom))
        if (hero && size.width > 0f) drawRect(
            Brush.radialGradient(listOf(p.surface.copy(alpha = .60f), Color.Transparent),
                center = Offset(size.width * .83f, 0f), radius = max(size.width, bottom) * .85f)
        )
    }
}

@Composable
internal fun Modifier.cumulusCard(hero: Boolean = false, sky: Boolean = false): Modifier {
    val p = CumulusPalette
    val shape = if (hero) Wishdrift.Hero else Wishdrift.Card
    val shadow = if (AppColors.isDark) Color.Black else Wishdrift.Shadow.copy(alpha = .54f)
    return shadow(if (hero) 12.dp else 6.dp, shape, ambientColor = shadow, spotColor = shadow)
        .clip(shape)
        .then(if (sky) Modifier.cumulusSky(hero = true) else Modifier.background(p.surface))

}

@Composable
internal fun CumulusIconTile(glyph: WarmGlyph, modifier: Modifier = Modifier) {
    val p = CumulusPalette
    Box(modifier.size(Wishdrift.IconTileSize).background(p.tile, Wishdrift.Tile),
        contentAlignment = Alignment.Center) {
        WarmIcon(glyph, p.link, Modifier.size(19.dp))
    }
}

@Composable
internal fun CumulusDialGauge(fraction: Float, value: String, label: String, modifier: Modifier = Modifier) {
    val p = CumulusPalette
    val d = fraction.coerceIn(0f, 1f)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = min(size.width, size.height) * .38f
            val stroke = min(12.dp.toPx(), r * .20f)
            val top = center - Offset(r, r)
            val arc = Size(r * 2, r * 2)
            drawArc(p.tile, 135f, 270f, false, top, arc, style = Stroke(stroke, cap = StrokeCap.Round))
            if (d > 0) drawArc(Brush.linearGradient(listOf(Wishdrift.RingStart, Wishdrift.Data)),
                135f, d * 270f, false, top, arc, style = Stroke(stroke, cap = StrokeCap.Round))
            for (step in 0..27) {
                val a = Math.toRadians(135.0 + step * 10.0)
                val unit = Offset(cos(a).toFloat(), sin(a).toFloat())
                drawLine(p.tertiary, center + unit * (r - stroke * 1.05f),
                    center + unit * (r - stroke * if (step % 3 == 0) 1.50f else 1.26f), 1.dp.toPx())
            }
            val bead = Math.toRadians(135.0 + d * 270.0)
            val at = center + Offset(cos(bead).toFloat() * r, sin(bead).toFloat() * r)
            drawCircle(p.ink, stroke * .69f, at)
            drawCircle(Color.White, stroke * .42f, at)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = p.ink, style = Wishdrift.Figure, maxLines = 1)
            Text(label, color = AppColors.TextSecondary, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
internal fun CumulusAppearanceControl() {
    val change = LocalSetCumulus.current
    val current = LocalCumulusEnabled.current
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Wishdrift Cobalt", style = MaterialTheme.typography.titleMedium)
            Text(if (current) "钴蓝主题 · 不覆盖已保存的背景设置" else "自定义外观 · 应用已保存的背景和强调色",
                style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
        }
        Switch(checked = current, onCheckedChange = change)
    }
}
