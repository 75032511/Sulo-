package com.hualala.linyu.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Mechanics port of the supplied liquid-glass-floating-tabbar.tsx.
 * Use the same unit-mass velocity-first integrator, including the fractional final frame.
 * All positions are in tab units (0 through 4) or fractions, independent of density.
 */
internal class LiquidDockMotion(initialTab: Int) {
    internal class Axis(initial: Double, var stiffness: Double, var damping: Double) {
        var x = initial
        var v = 0.0
        var target = initial
        val settled get() = abs(target - x) < .0001 && abs(v) < .001

        fun step(h: Double) {
            v += (-stiffness * (x - target) - damping * v) * h
            x += v * h
        }
        fun finish() {
            v = 0.0
            x = target
        }
    }

    val selection = Axis(initialTab.toDouble(), 230.0, 22.0)
    val lift = Axis(0.0, 340.0, 27.0)
    val panel = Axis(0.0, 150.0, 15.0)
    val plus = Axis(0.0, 520.0, 30.0)
    val title = Axis(1.0, 130.0, 23.0)
    val tiles = List(6) { Axis(0.0, 420.0, 30.0) }
    private val axes = listOf(selection, lift, panel, plus, title) + tiles
    var selected = initialTab
        private set
    val open get() = panel.target == 1.0
    val dragging get() = selection.stiffness == 420.0
    val settled get() = axes.all { it.settled }

    fun begin(position: Double) {
        lift.target = 1.0
        selection.stiffness = 420.0
        selection.damping = 30.0
        selection.target = position.coerceIn(0.0, 4.0)
    }
    fun drag(position: Double) {
        if (dragging) selection.target = position.coerceIn(-.12, 4.12)
    }
    fun select(index: Int) {
        lift.target = 0.0
        selection.stiffness = 230.0
        selection.damping = 22.0
        val target=index.coerceIn(0,4).toDouble()
        if(selection.v*(target-selection.x)<0.0)selection.v=0.0
        selection.v=selection.v.coerceIn(-12.0,12.0)
        selection.target = target
        if (index != selected) {
            selected = index.coerceIn(0,4)
            // The page owns its title transition. The dock only drives the lens.
        }
    }
    fun release(commit: Boolean): Int {
        select(if (commit) selection.target.roundToInt().coerceIn(0, 4) else selected)
        return selected
    }
    fun setPanel(show: Boolean) {
        panel.target = if (show) 1.0 else 0.0
        panel.damping = if (show) 14.5 else 19.0
        plus.target = 0.0
        tiles.forEach { it.target = 0.0 }
    }
    fun finish() = axes.forEach { it.finish() }
    fun advance(seconds: Double) {
        if (seconds <= 0.0) return
        val dt = seconds.coerceAtMost(.1)
        val n = ceil(dt * 240.0).toInt().coerceAtLeast(1)
        val h = dt / n
        // Only integrate the moving axes. A settled axis remains at its target.
        axes.forEach { axis ->
            if (!axis.settled) repeat(n) { axis.step(h) }
        }
        if (settled) finish()
    }
}

internal fun liquidSmooth(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
