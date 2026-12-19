package com.hualala.linyu.ui
import org.junit.Assert.*
import org.junit.Test

class Dock41Test {
    @Test fun hitMatchesRenderedTabWidthAtEachBoundary() {
        for(selected in 0..4) {
            val widths=List(5){if(it==selected)1.82f else 1f}
            var left=0f
            widths.forEachIndexed { i,width ->
                assertEquals(i,dockHit((left+.001f)/widths.sum(),widths))
                left+=width
                assertEquals(i,dockHit((left-.001f)/widths.sum(),widths))
            }
            assertEquals(0,dockHit(-.1f,widths))
            assertEquals(4,dockHit(1.12f,widths))
        }
    }
    @Test fun rapidReversalCancelAndResume() {
        val dock=LiquidDockMotion(0)
        repeat(500){i->
            dock.begin((i%5).toDouble())
            dock.drag(if(i%2==0)4.12 else -.12)
            dock.advance(.008)
            dock.release(i%3!=0)
            dock.select((i+2)%5)
            dock.advance(.012)
        }
        dock.select(2)
        repeat(300){dock.advance(.01)}
        assertTrue(dock.settled)
        assertEquals(2.0,dock.selection.x,.00001)
        assertEquals(0.0,dock.lift.x,.00001)
        assertFalse(dock.dragging)
    }
}
