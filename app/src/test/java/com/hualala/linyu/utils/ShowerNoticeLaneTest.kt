package com.hualala.linyu.utils

import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test

class ShowerNoticeLaneTest {
    @Test fun lateSettlementOfAAndItsDismissCannotReplaceLiveB() {
        val lane = ShowerNoticeLane()
        assertTrue(lane.canPromote("owner", "A", 10, false))
        lane.publishedResult("old-result")
        val b = lane.publishLive()
        assertTrue(lane.acceptStage("A", true)) // drawer still receives its amount
        assertFalse(lane.canPromote("owner", "A", 10, true))
        assertFalse(lane.ownsResult("old-result"))
        assertTrue(lane.ownsLive(b))
    }

    @Test fun teardownOfOldLiveCannotClearReplacementOrNewReceipt() {
        val lane = ShowerNoticeLane()
        val stale = lane.publishLive()
        val current = lane.publishLive()
        lane.clearLive(stale)
        assertTrue(lane.ownsLive(current))
        lane.publishedResult("retry")
        lane.clearLive(current)
        assertTrue(lane.ownsResult("retry"))
        assertFalse(lane.ownsLive(current))
    }

    @Test fun independentDrawerReceiptsOnlyAdvance() {
        val lane = ShowerNoticeLane()
        assertTrue(lane.acceptStage("A", false))
        assertTrue(lane.acceptStage("B", false))
        assertTrue(lane.acceptStage("A", true))
        assertFalse(lane.acceptStage("A", false))
        assertFalse(lane.acceptStage("A", true))
        assertTrue(lane.acceptStage("B", true))
    }

    @Test fun concurrentFinishesAlwaysPublishLatestAndKeepBothReceipts() {
        repeat(30) {
            val lane = ShowerNoticeLane()
            val ready = CountDownLatch(2)
            val go = CountDownLatch(1)
            val drawer = mutableSetOf<String>()
            val threads = listOf("A" to 20L, "B" to 30L).map { (key, end) ->
                thread {
                    ready.countDown(); go.await()
                    synchronized(lane) {
                        if (lane.acceptStage(key, true)) drawer.add(key)
                        if (lane.canPromote("owner", key, end, false)) lane.publishedResult(key)
                    }
                }
            }
            ready.await(); go.countDown(); threads.forEach { it.join() }
            assertEquals(setOf("A", "B"), drawer)
            assertTrue(lane.ownsResult("B"))
        }
    }

    @Test fun stableTieBreakAndFreshOwnerDoNotShareWatermark() {
        val lane = ShowerNoticeLane()
        assertTrue(lane.canPromote("X", "B", 42, false))
        assertFalse(lane.canPromote("X", "A", 42, false))
        assertTrue(lane.canPromote("Y", "A", 10, false))
    }

    @Test fun onlyOneVisibleStaticLiveClockNeedsSoftwareTicks() {
        assertTrue(shouldTickShowerChip(true, false, true, 1, false))
        assertFalse(shouldTickShowerChip(false, false, true, 1, false))
        assertFalse(shouldTickShowerChip(true, true, true, 1, false))
        assertFalse(shouldTickShowerChip(true, false, false, 1, false))
        assertFalse(shouldTickShowerChip(true, false, true, 2, false))
        assertFalse(shouldTickShowerChip(true, false, true, 0, false))
        assertFalse(shouldTickShowerChip(true, false, true, 1, true))
    }
}
