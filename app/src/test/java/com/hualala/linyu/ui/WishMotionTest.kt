package com.hualala.linyu.ui

import org.junit.Assert.*
import org.junit.Test

class WishMotionTest {
    @Test fun dockSettlesAtCommittedTab() {
        val dock = LiquidDockMotion(0)
        dock.begin(0.0)
        dock.drag(3.6)
        assertEquals(4, dock.release(true))
        repeat(200) { dock.advance(1.0 / 60) }
        assertTrue(dock.settled)
        assertEquals(4.0, dock.selection.x, .001)
    }

    @Test fun cancelledOrReducedMotionDragKeepsCommittedTab() {
        val dock = LiquidDockMotion(2)
        dock.begin(2.0)
        dock.drag(4.0)
        assertEquals(2, dock.release(false))
        dock.finish()
        assertEquals(2.0, dock.selection.x, .001)
        assertEquals(0.0, dock.lift.x, .001)
    }

    @Test fun chartDistinguishesMissingZeroAndRealAmounts() {
        assertNull(MorphBar("1", "", emptyList()).total)
        assertEquals(0L, MorphBar("2", "", listOf(0L)).total)
        assertEquals(125L, MorphBar("3", "", listOf(125L)).total)
        assertEquals("¥1.25", morphMoney(125L))
        assertEquals(0, morphHit(-2f, 100, 7))
        assertEquals(6, morphHit(102f, 100, 7))
        assertEquals(listOf(0, 3, 6), morphTicks(7, 3))
    }
}