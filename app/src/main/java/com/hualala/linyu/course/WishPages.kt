package com.hualala.linyu.course

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

@Composable
internal fun CampusArt(index: Int, modifier: Modifier) {
    val atlas = com.hualala.linyu.ui.campusAtlas()
    Canvas(modifier) {
        if (size.minDimension <= 0f) return@Canvas
        val halfW = atlas.width / 2
        val halfH = atlas.height / 2
        val ratio = size.width / size.height
        val h = ((halfW - 14) / ratio).roundToInt().coerceIn(1, halfH - 14)
        val w = (h * ratio).roundToInt().coerceIn(1, halfW - 14)
        drawImage(atlas, srcOffset = IntOffset((index % 2) * halfW + (halfW - w) / 2,
            (index / 2) * halfH + (halfH - h) / 2), srcSize = IntSize(w,h),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
    }
}

@Composable
internal fun ExtraCampusArt(index: Int, fallback: Int, modifier: Modifier) {
    val atlas = com.hualala.linyu.ui.extraServiceAtlas()
    if (atlas == null) {
        CampusArt(fallback, modifier)
        return
    }
    Canvas(modifier) {
        if (size.minDimension <= 0f) return@Canvas
        val cellW = atlas.width / 2
        val cellH = atlas.height / 3
        val ratio = size.width / size.height
        val h = ((cellW - 8) / ratio).roundToInt().coerceIn(1, cellH - 8)
        val w = (h * ratio).roundToInt().coerceIn(1, cellW - 8)
        drawImage(
            atlas,
            srcOffset = IntOffset((index % 2) * cellW + (cellW - w) / 2, (index / 2) * cellH + (cellH - h) / 2),
            srcSize = IntSize(w, h),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium
        )
    }
}

@Composable
internal fun ServiceCardArt(label: String, modifier: Modifier) {
    when (label) {
        "洗澡" -> CampusArt(0, modifier)
        "吹风" -> CampusArt(1, modifier)
        "校园卡" -> CampusArt(2, modifier)
        "导入课表" -> CampusArt(3, modifier)
        "洗烘" -> ExtraCampusArt(0, 0, modifier)
        "取件码" -> {
            val art = com.hualala.linyu.ui.expressServiceArt()
            if (art != null) Image(bitmap = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
            else CampusArt(3, modifier)
        }
        "洗澡钱包" -> ExtraCampusArt(1, 0, modifier)
        "校园卡账单" -> ExtraCampusArt(2, 2, modifier)
        "洗澡账单" -> ExtraCampusArt(3, 0, modifier)
        "吹风订单" -> ExtraCampusArt(4, 1, modifier)
        "桌面小组件" -> ExtraCampusArt(5, 3, modifier)
        else -> CampusArt(3, modifier)
    }
}
