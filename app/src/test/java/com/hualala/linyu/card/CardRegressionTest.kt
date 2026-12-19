package com.hualala.linyu.card

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class CardRegressionTest {
    private val shown = LocalDateTime.parse("2026-12-12T10:00:05").atZone(zone).toInstant().toEpochMilli() + 750L
    private val old = Record("2026-12-12 09:30:00", "早餐", "4", 800, true)

    @Test fun sameSecondTruncationStillConfirms() {
        val payment = Record("2026-12-12 10:00:05", "食堂扫码", "4", 1200, true)
        assertEquals(payment, confirmed(listOf(old), listOf(payment, old), shown, shown + 3000))
    }

    @Test fun minorPosClockSkewStillConfirms() {
        val slowPos = Record("2026-12-12 10:00:02", "食堂扫码", "4", 1200, true)
        assertEquals(slowPos, confirmed(listOf(old), listOf(slowPos, old), shown, shown + 3000))
        val fastPos = Record("2026-12-12 10:00:12", "食堂扫码", "4", 1200, true)
        assertEquals(fastPos, confirmed(listOf(old), listOf(fastPos, old), shown, shown + 3000))
    }

    @Test fun type1ExpenseStillConfirms() {
        val type1 = Record("2026-12-12 10:00:07", "食堂消费", "1", 1500, true)
        assertEquals(type1, confirmed(listOf(old), listOf(type1, old), shown, shown + 4000))
    }

    @Test fun firstEverTransactionAndBurstStillConfirm() {
        val pay = Record("2026-12-12 10:00:07", "食堂消费", "4", 1500, true)
        assertEquals(pay, confirmed(emptyList(), listOf(pay), shown, shown + 4000))
        val earlier = Record("2026-12-12 10:00:06", "豆浆", "4", 200, true)
        assertEquals(pay, confirmed(listOf(old), listOf(pay, earlier, old), shown, shown + 4000))
    }

    @Test fun balanceDropTriggersImmediateDebitFallbackAndFastPolling() {
        val pay = Record("2026-12-12 10:00:07", "食堂消费", "4", 1500, true)
        assertEquals(1500L, detectDebitCents(pay, 5000L, 3500L))
        assertEquals(1200L, detectDebitCents(null, 5000L, 3800L))
        assertNull(detectDebitCents(null, 5000L, 5000L))
        assertNull(detectDebitCents(null, 5000L, 6000L))
        assertEquals(800L, pollIntervalMs(0L, true))
        assertEquals(1000L, pollIntervalMs(5000L, false))
        assertEquals(2000L, pollIntervalMs(25_000L, true))
        assertEquals(2500L, pollIntervalMs(30_000L, false))
    }

    @Test fun laggedServerBalanceImmediatelyDeductsAndPreventsStaleOverwrite() {
        val pay = Record("2026-12-12 10:00:07", "食堂扫码", "4", 600, true)
        // Server card endpoint still returns stale 840 cents while turnover already confirms 600 cents debit
        assertEquals(240L, effectivePostDebitBalance(840L, 840L, 600L, pay))
        // When server already reflects deduction, trust server directly
        assertEquals(240L, effectivePostDebitBalance(840L, 240L, 600L, pay))

        RecentDebitGuard.clear()
        RecentDebitGuard.record("acc1", staleBaseline = 840L, expectedBalance = 240L, nowElapsedMs = 10_000L)
        // Stale server response within 60s must not regress UI back to 840
        assertEquals(240L, RecentDebitGuard.reconcile("acc1", 840L, 15_000L))
        // Once server catches up with a fresh value, accept it and clear guard
        assertEquals(240L, RecentDebitGuard.reconcile("acc1", 240L, 20_000L))
        assertEquals(1000L, RecentDebitGuard.reconcile("acc1", 1000L, 21_000L))
    }
}
