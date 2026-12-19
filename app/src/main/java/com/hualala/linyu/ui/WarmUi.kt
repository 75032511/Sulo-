package com.hualala.linyu.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hualala.linyu.ui.theme.*

internal enum class WarmGlyph(val outline: String) {
    CARD("M4 5H20Q22 5 22 7V17Q22 19 20 19H4Q2 19 2 17V7Q2 5 4 5Z M2 10H22 M6 15H10"),
    DRYER("M3 8H11C15 8 15 3 12 3Q10 3 10 5 M2 12H18C23 12 23 6 19 6Q17 6 17 8 M5 16H14C18 16 18 21 15 21Q13 21 13 19"),
    PLUS("M4 12H20 M12 4V20"),
    BELL("M3 17H21L19 14V10Q19 4 12 4Q5 4 5 10V14Z M10 20Q12 23 14 20 M12 2V4"),
    MORE("M4 12H4.8 M11.6 12H12.4 M19.2 12H20"),
    PREV("M15 6L9 12L15 18"),
    CHEV("M9 6L15 12L9 18"),
    MOON("M20 15A9 9 0 0 1 9 4A9 9 0 1 0 20 15Z"),
    BOWL("M2 11H22Q21 19 12 19Q3 19 2 11Z M8 21H16 M4 8H20 M11 8L19 3"),
    BAG("M5 8H19L21 21H3Z M9 10V6A3 3 0 1 1 15 6V10"),
    STORE("M3 11L5 4H19L21 11Q18 14 15 11Q12 14 9 11Q6 14 3 11Z M5 13V21H19V13 M10 21V16H14V21"),
    SCHOOL("M2 8L12 3L22 8V9H2Z M5 12V18 M10 12V18 M14 12V18 M19 12V18 M2 21H22"),
    LINK("M10 13Q8 11 11 8L15 4C20 0 25 6 20 11L17 14 M14 11Q16 13 13 16L9 20C4 24 -1 18 4 13L7 10"),
    SHOWER("M3 13H21Q19 8 14 7V5Q14 3 12 3Q10 3 10 5V7Q5 8 3 13Z M5 16V17 M9 16V17 M15 16V17 M19 16V17 M3 20V21 M7 20V21 M12 20V21 M17 20V21 M21 20V21"),
    ADJUST("M3 7H7 M12 7H21 M3 17H13 M18 17H21 M12 7A2.5 2.5 0 1 1 7 7A2.5 2.5 0 1 1 12 7Z M18 17A2.5 2.5 0 1 1 13 17A2.5 2.5 0 1 1 18 17Z"),
    CALENDAR("M5 5H19Q21 5 21 7V19Q21 21 19 21H5Q3 21 3 19V7Q3 5 5 5Z M3 10H21 M8 3V7 M16 3V7 M7 14H9 M11 14H13 M15 14H17 M7 17H9 M11 17H13"),
    GRID("M3 3H10V10H3Z M14 3H21V10H14Z M3 14H10V21H3Z M14 14H21V21H14Z"),
    BILL("M5 3H19V21L15.5 19L12 21L8.5 19L5 21Z M8 8H16 M8 12H16 M8 15H12"),
    WIND("M2 8H15C19 8 19 3 16 3Q14 3 14 5 M2 12H20C23 12 23 7 20 7 M2 16H14Q17 16 17 19Q17 22 14 22Q12 22 12 20"),
    RECEIPT("M6 3H18Q20 3 20 5V19Q20 21 18 21H6Q4 21 4 19V5Q4 3 6 3Z M8 8H16 M8 12H14"),
    HOME("M3 11L12 3L21 11V20Q21 21 20 21H15V15H9V21H4Q3 21 3 20Z"),
    PERSON("M16 7A4 4 0 1 1 8 7A4 4 0 1 1 16 7Z M4 21V19Q4 14 12 14Q20 14 20 19V21Z"),
    SCAN("M3 8V5Q3 3 5 3H8 M16 3H19Q21 3 21 5V8 M21 16V19Q21 21 19 21H16 M8 21H5Q3 21 3 19V16 M3 12H21"),
    DEVICES("M12 2L22 8L12 14L2 8Z M3 12L12 17L21 12 M3 16L12 21L21 16"),
    PIN("M12 22Q3 15 3 10A9 9 0 0 1 21 10Q21 15 12 22Z M15 10A3 3 0 1 1 9 10A3 3 0 1 1 15 10Z"),
    PLAY("M7 4L20 12L7 20Z"),
    WATER("M12 2Q15 7 18 11A7 7 0 1 1 6 11Q9 7 12 2Z M8.5 15Q8.8 17 11 18"),
    WASHER("M5 3H19Q20 3 20 4V20Q20 21 19 21H5Q4 21 4 20V4Q4 3 5 3Z M4 8H20 M16.5 5.5H17.5 M17 14.5A5 5 0 1 1 7 14.5A5 5 0 1 1 17 14.5Z M9.5 14.5Q12 12.5 14.5 14.5");
}

// Icons are immutable outlines. Tab switches reuse parsed paths at the device pixel density.
private val symbolPaths by lazy { WarmGlyph.entries.associateWith { PathParser().parsePathString(it.outline).toPath() } }

@Composable
internal fun WarmIcon(glyph: WarmGlyph, color: Color, modifier: Modifier = Modifier.size(22.dp), fill: Boolean = false) {
    val path = symbolPaths.getValue(glyph)
    androidx.compose.foundation.Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            if (fill) drawPath(path, color)
            else drawPath(path, color, style = Stroke(width = 1.7f,
                cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

internal val WarmOrange = Brush.verticalGradient(listOf(Color(0xFFFFA748), Color(0xFFFF7914), Color(0xFFDE4D00)))
private val WarmButton = Brush.verticalGradient(listOf(Color(0xFFF88B33), Color(0xFFE45D00), Color(0xFFC54400)))
private val WarmStop = Brush.verticalGradient(listOf(Color(0xFFF5802D), Color(0xFFD95516), Color(0xFFB73816)))

@Composable
internal fun Modifier.warmBackdrop(): Modifier {
    if (LocalCumulusEnabled.current) return cumulusSky()
    val dark = AppColors.isDark
    return background(Brush.verticalGradient(if (dark) listOf(Color(0xFF2D1C17), Color(0xFF211611))
        else listOf(Color(0xFFFFEFE0), Color(0xFFFFF5EA), Color(0xFFFFE9D3))))
        .drawBehind {
            val wave = Path().apply {
                moveTo(0f, size.height)
                cubicTo(size.width * .35f, size.height, size.width * .51f, size.height * .94f,
                    size.width * .65f, size.height * .91f)
                cubicTo(size.width * .77f, size.height * .87f, size.width * .88f, size.height * .87f,
                    size.width, size.height * .9f)
                lineTo(size.width, size.height)
                close()
            }
            drawPath(wave, if (dark) Color(0xFF3C2417) else Color(0xFFFFDEBF))
        }
}

/** Keep the decoded hero artwork across service switches and sub-page returns. */
private data class WarmAtlas(val dryer: ImageBitmap, val shower: ImageBitmap)
private var warmAtlasCache: WarmAtlas? = null
private val warmAtlasLock = Any()

private fun loadWarmAtlas(assets: android.content.res.AssetManager): WarmAtlas? {
    warmAtlasCache?.let { return it }
    synchronized(warmAtlasLock) {
        warmAtlasCache?.let { return it }
        val loaded = runCatching {
            val atlas = assets.open("suli-warm-atlas.png").use(BitmapFactory::decodeStream)
                ?: return@runCatching null
            val width = atlas.width / 2
            WarmAtlas(
                Bitmap.createBitmap(atlas, 0, 0, width, atlas.height).asImageBitmap(),
                Bitmap.createBitmap(atlas, width, 0, width, atlas.height).asImageBitmap()
            )
        }.getOrNull()
        warmAtlasCache = loaded
        return loaded
    }
}

private fun DrawScope.drawHeroWaves(dark: Boolean) {
    val width = size.width
    val height = size.height
    val back = Path().apply {
        moveTo(0f, height * .71f)
        cubicTo(width * .24f, height * .44f, width * .42f, height * .88f, width * .64f, height * .42f)
        cubicTo(width * .79f, height * .14f, width * .90f, height * .04f, width, height * .23f)
        lineTo(width, height)
        lineTo(0f, height)
        close()
    }
    val front = Path().apply {
        moveTo(0f, height * .93f)
        cubicTo(width * .21f, height * .52f, width * .46f, height * 1.11f, width * .67f, height * .68f)
        cubicTo(width * .81f, height * .42f, width * .92f, height * .41f, width, height * .51f)
        lineTo(width, height)
        lineTo(0f, height)
        close()
    }
    drawPath(back, if (dark) Color(0xFF6B351D) else Color(0xFFFFD8B2))
    drawPath(front, if (dark) Color(0xFF7B3C1F) else Color(0xFFFFCDA4))
}

@Composable
internal fun WarmHero(
    title: String,
    subtitle: String,
    service: SuliService,
    modifier: Modifier = Modifier,
    height: Int = 188
) {
    if (LocalCumulusEnabled.current || service==SuliService.DRYER) {
        val p = CumulusPalette
        Column(modifier.fillMaxWidth().reportToastPageTitleCenter(),verticalArrangement=Arrangement.spacedBy(12.dp)){
            com.hualala.linyu.course.CampusArt(if(service==SuliService.DRYER)1 else 0,
                Modifier.fillMaxWidth().height(height.dp).clip(Wishdrift.Hero))
            if(service!=SuliService.SHOWER || title!="校园热水") Row(Modifier.fillMaxWidth().padding(horizontal=3.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Text(title,Modifier.weight(1f),style=Wishdrift.Section,color=p.ink)
                if(subtitle.isNotBlank() && "舒适" !in subtitle)
                    Text(subtitle,Modifier.weight(1f),style=Wishdrift.Meta,color=p.secondary,maxLines=2)
            }
        }
        return
    }
    val assets = LocalContext.current.assets
    val atlas = remember(assets) { loadWarmAtlas(assets) }
    val image = if (service == SuliService.DRYER) atlas?.dryer else atlas?.shower
    val dark = AppColors.isDark
    val shape = RoundedCornerShape(27.dp)
    Box(modifier.fillMaxWidth().height(height.dp).clip(shape)
        .background(Brush.linearGradient(if (dark) listOf(Color(0xFF42271A), Color(0xFF8F4A26))
            else listOf(Color(0xFFFFF3E4), Color(0xFFFFDEC0), Color(0xFFFFC398))))
        .drawBehind { drawHeroWaves(dark) }.border(1.dp, AppColors.Border, shape)) {
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 13.dp, y = 12.dp)
                    .fillMaxWidth(.57f).fillMaxHeight(.98f))
        }
        Column(Modifier.fillMaxWidth(.67f).padding(start = 20.dp, end = 6.dp, top = 28.dp)) {
            Text(title, color = if (dark) AppColors.TextPrimary else Color(0xFF60250E),
                fontSize = 29.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.reportToastPageTitleCenter())
            if (subtitle.isNotBlank()) {
                Text(subtitle, modifier = Modifier.padding(top = 6.dp),
                    color = if (dark) AppColors.TextSecondary else Color(0xFF743F29),
                    fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private fun waveShape(continuous: Boolean) = GenericShape { size, _ ->
    val x = size.width
    val y = size.height
    val depth = minOf(x * .11f, y * .34f)
    val corner = minOf(x * .075f, y * .21f)
    moveTo(0f, depth + corner * .26f)
    cubicTo(0f, depth * .57f, x * .024f, depth * .19f, x * .095f, depth * .13f)
    cubicTo(x * .28f, -depth * .12f, x * .38f, depth * .51f, x * .57f, depth * .82f)
    cubicTo(x * .77f, depth * 1.13f, x * .88f, depth * .61f, x * .96f, depth * .92f)
    quadraticTo(x, depth * 1.25f, x, depth + corner * .73f)
    if (continuous) {
        lineTo(x, y)
        lineTo(0f, y)
    } else {
        lineTo(x, y - corner)
        quadraticTo(x, y, x - corner, y)
        lineTo(corner, y)
        quadraticTo(0f, y, 0f, y - corner)
    }
    close()
}
private val WarmWave = waveShape(false)
private val WarmPanelStart = waveShape(true)

@Composable
internal fun WarmWaveCard(continuous: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    if (LocalCumulusEnabled.current) {
        Column(Modifier.fillMaxWidth().cumulusCard(hero = !continuous)
            .padding(horizontal=Wishdrift.CardPadding,vertical=if(continuous)10.dp else Wishdrift.CardPadding), verticalArrangement = Arrangement.spacedBy(Wishdrift.CardGap),
            content = content)
        return
    }
    val shape = if (continuous) WarmPanelStart else WarmWave
    val finish = if (continuous) AppColors.SolidSurface else AppColors.Background
    val shadow = if (continuous) Modifier else Modifier.shadow(8.dp, shape,
        ambientColor = Color(0xFFA24D19), spotColor = Color(0xFFB35F2F))
    Column(Modifier.fillMaxWidth().then(shadow).clip(shape)
        .background(Brush.verticalGradient(listOf(finish, AppColors.SolidSurface)))
        .border(1.dp, AppColors.Border, shape)
        .padding(start = 19.dp, end = 19.dp, top = 39.dp, bottom = if (continuous) 5.dp else 19.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
internal fun WarmPanelItem(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth()) { content() }
}

@Composable
internal fun WarmAction(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(),
    glyph: WarmGlyph? = null, enabled: Boolean = true, stop: Boolean = false, compact: Boolean = false
) {
    if (LocalCumulusEnabled.current) {
        val p = CumulusPalette
        val fill = when {
            !enabled -> p.tile
            stop -> p.alertFill
            compact -> p.tile
            else -> Wishdrift.Action
        }
        val ink = when {
            !enabled -> p.secondary
            stop -> if (AppColors.isDark) p.alert else p.ink
            compact -> p.link
            else -> Wishdrift.OnAction
        }
        Row(modifier.heightIn(min = if (compact) 48.dp else Wishdrift.ActionHeight)
            .shadow(if (enabled && !compact && !stop) 6.dp else 0.dp, Wishdrift.Pill,
                ambientColor = Wishdrift.Action, spotColor = Wishdrift.Action)
            .clip(Wishdrift.Pill).background(fill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center) {
            if (glyph != null) {
                WarmIcon(glyph, ink, Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(label, color = ink, style = if (compact) Wishdrift.RowTitle else Wishdrift.ActionLabel)
        }
        return
    }
    Row(modifier.heightIn(min = if (compact) 44.dp else 54.dp)
        .shadow(if (enabled) 5.dp else 0.dp, CircleShape, ambientColor = Color(0xFFB7540F),
            spotColor = Color(0xFFB7540F))
        .clip(CircleShape)
        .then(if (enabled) Modifier.background(if (stop) WarmStop else WarmButton)
            else Modifier.background(AppColors.TextSecondary.copy(alpha = .4f)))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = if (compact) 12.dp else 17.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (glyph != null) {
            WarmIcon(glyph, Color.White, Modifier.size(19.dp), fill = glyph == WarmGlyph.PLAY)
            Spacer(Modifier.width(8.dp))
        }
        Text(label, color = Color.White, fontSize = if (compact) 14.sp else 17.sp,
            fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun WarmLink(label: String, description: String, glyph: WarmGlyph, onClick: () -> Unit) {
    if (LocalCumulusEnabled.current) {
        val p = CumulusPalette
        Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).cumulusCard()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CumulusIconTile(glyph)
            Column(Modifier.weight(1f)) {
                Text(label, color = p.ink, style = Wishdrift.RowTitle)
                if (description.isNotBlank()) Text(description, color = AppColors.TextSecondary, style = Wishdrift.Body)
            }
            Text("›", color = p.link, fontSize = 23.sp)
        }
        return
    }
    val shape = RoundedCornerShape(22.dp)
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp)
        .shadow(5.dp, shape, ambientColor = Color(0xFFA24D19), spotColor = Color(0xFFB35F2F)).clip(shape)
        .background(Brush.verticalGradient(listOf(AppColors.SolidSurface, AppColors.Background)))
        .border(1.dp, AppColors.Border, shape).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(45.dp).clip(RoundedCornerShape(14.dp))
            .background(AppColors.Accent.copy(alpha = .09f)), contentAlignment = Alignment.Center) {
            WarmIcon(glyph, AppColors.Accent, Modifier.size(27.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(label, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(description, color = AppColors.TextSecondary, fontSize = 13.sp)
        }
        Text("›", color = AppColors.TextSecondary, fontSize = 25.sp)
    }
}

@Composable
internal fun WarmShowerBadge(emoji: String, fallback: Color) {
    val shower = emoji == "🚿"
    if (LocalCumulusEnabled.current) {
        CumulusIconTile(when (emoji) {
            "🚿" -> WarmGlyph.SHOWER
            "🪥", "❄️", "♨️", "🚰" -> WarmGlyph.WATER
            else -> WarmGlyph.DEVICES
        })
        return
    }
    Box(Modifier.size(43.dp).clip(RoundedCornerShape(14.dp))
        .then(if (shower) Modifier.background(WarmOrange) else Modifier.background(fallback)),
        contentAlignment = Alignment.Center) {
        if (shower) WarmIcon(WarmGlyph.SHOWER, Color.White, Modifier.size(24.dp))
        else DeviceGlyph(emoji, emojiSize = 22.sp, iconSize = 25.dp)
    }
}
