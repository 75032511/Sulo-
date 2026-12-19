package com.hualala.linyu.ui

import java.math.BigDecimal
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Amounts are whole fen. An empty list represents a missing bucket, [0] a confirmed zero. */
internal data class MorphBar(val label: String, val detail: String, val amounts: List<Long>) {
    val total: Long? = amounts.takeIf { it.isNotEmpty() }?.sum()
    val fractions: List<Float> = amounts.map { amount ->
        if (total == null || total <= 0L) 0f else (amount.toDouble() / total).toFloat()
    }
}

/** E24 Interactive Mini Bar Chart Morph. Compose springs use damping ratios for a 1 kg mass. */
internal object MorphMotion {
    const val Mass = 1f
    const val UiStiffness = 186.6f
    const val UiDamping = 21.9f
    const val BarStiffness = 117.4f
    const val BarDamping = 13.9f
    val uiRatio = UiDamping / (2f * sqrt(Mass * UiStiffness))
    val barRatio = BarDamping / (2f * sqrt(Mass * BarStiffness))
    const val StaggerMs = 42L
    const val BeatMs = 850L
    const val PauseMs = 3600L
    const val Bubble = 38f
    const val Plot = 134f
    const val Axis = 22f

    fun easeOut(t: Float): Float {
        val x = 1f - t
        return 1f - x * x * x
    }
}

internal fun morphMoney(fen: Long): String = "¥" + BigDecimal.valueOf(fen, 2).toPlainString()

internal fun morphPeak(bars: List<MorphBar>) =
    bars.indices.maxByOrNull { bars[it].total ?: Long.MIN_VALUE } ?: 0

internal fun morphHit(x: Float, width: Int, size: Int): Int {
    if (size < 1 || width <= 0) return -1
    return (x / width * size).toInt().coerceIn(0, size - 1)
}

/** Leave every bucket interactive, even when there is only room for a few date labels. */
internal fun morphTicks(size: Int, available: Int): List<Int> {
    if (size <= 0 || available <= 0) return emptyList()
    val n = minOf(size, available)
    if (n == 1) return listOf(size / 2)
    return List(n) { (it * (size - 1f) / (n - 1)).roundToInt() }
}
