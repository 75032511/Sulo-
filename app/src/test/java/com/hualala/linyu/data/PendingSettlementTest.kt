package com.hualala.linyu.data

import com.hualala.linyu.model.BillDTO
import com.hualala.linyu.model.BillItem
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingSettlementTest {
    private val now = epoch("2026-09-22 18:00:00")

    @Test
    fun failedLookupRetainsOriginalOrderButSuccessfulZeroDoesNotQueueIt() {
        val original = pending("device-a", "old-order").copy(authOwner = "owner-a")
        val newer = original.copy(orderNo = "new-order")
        val queue = mutableListOf(newer)
        val failed = settleConfirmedOrDefer<Double>(original, { queue += it }) {
            throw java.io.IOException("offline")
        }
        assertEquals(null, failed)
        assertEquals(listOf(newer, original), queue)
        val zero = settleConfirmedOrDefer(original, { queue += it }) { 0.0 }
        assertEquals(0.0, zero!!, 0.0)
        assertEquals(listOf(newer, original), queue)
    }

    @Test
    fun cancelledLookupPreservesIdentityAndPropagatesCancellation() {
        val original = pending("device-a", "old-order").copy(authOwner = "owner-a")
        val deferred = mutableListOf<PendingSettlement>()
        var cancelled = false
        try {
            settleConfirmedOrDefer<Unit>(original, { deferred += it }) {
                throw java.util.concurrent.CancellationException()
            }
        } catch (_: java.util.concurrent.CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(listOf(original), deferred)
    }

    @Test
    fun sameDeviceOrdersNeverReplaceAnotherOrderOrOwner() {
        val item = pending("device-a", "order-a").copy(authOwner = "owner-a")
        assertTrue(item.identifies("device-a", "order-a", item.startedAt, "owner-a"))
        assertFalse(item.identifies("device-a", "order-b", item.startedAt, "owner-a"))
        assertFalse(item.identifies("device-a", "order-a", item.startedAt, "owner-b"))
        assertFalse(item.identifies("device-b", "order-a", item.startedAt, "owner-a"))
        assertTrue(item.copy(orderNo = "").identifies("device-a", "order-a", item.startedAt, "owner-a"))
        assertFalse(item.copy(orderNo = "", startedAt = 0).identifies("device-a", "", 0, "owner-a"))
    }

    @Test
    fun `background retries only the recent settlement of the current account`() {
        val order = pending("device-a", "order-a", createdAt = now).copy(authOwner = "owner-a")
        assertTrue(order.canRetryInBackground("owner-a", now + 20_000L))
        assertFalse(order.canRetryInBackground("owner-b", now + 20_000L))
        assertFalse(order.canRetryInBackground("owner-a", now + 300_001L))
        assertFalse(order.canRetryInBackground("owner-a", now - 1L))
    }

    @Test
    fun `order number reconciles the correct device amount`() {
        val pending = listOf(
            pending("device-a", "order-a"),
            pending("device-b", "order-b")
        )

        val result = SettlementReconciler.reconcile(
            pending,
            listOf(bill("order-b", "别的设备", "2026-09-22 17:00:00", "0.72")),
            now
        )

        assertEquals(listOf(SettlementUpdate("device-b", 0.72)), result.updates)
        assertEquals(listOf("device-a"), result.remaining.map { it.snCode })
    }

    @Test
    fun `zero placeholder stays pending until the real amount arrives`() {
        val waiting = pending("device-a", "order-a")
        val placeholder = bill("order-a", "测试热水器", "2026-09-22 17:00:00", "0.00")
        val first = SettlementReconciler.reconcile(listOf(waiting), listOf(placeholder), now)
        assertTrue(first.updates.isEmpty())
        assertEquals(listOf(waiting), first.remaining)

        val confirmed = placeholder.copy(consumeBillDTO = placeholder.consumeBillDTO.copy(consumeMoney = "0.41"))
        val second = SettlementReconciler.reconcile(first.remaining, listOf(confirmed), now + 1000)
        assertEquals(listOf(SettlementUpdate("device-a", 0.41)), second.updates)
        assertTrue(second.remaining.isEmpty())
    }

    @Test
    fun `unmatched records remain and expired records are removed`() {
        val fresh = pending("device-a", "missing")
        val expired = pending("device-old", "old", createdAt = now - 8L * 24 * 60 * 60 * 1000)

        val result = SettlementReconciler.reconcile(listOf(fresh, expired), emptyList(), now)

        assertEquals(listOf(fresh), result.remaining)
        assertTrue(result.updates.isEmpty())
    }

    @Test
    fun `legacy record can match device name inside start-time window`() {
        val startedAt = epoch("2026-09-22 17:00:05")
        val legacy = PendingSettlement(
            snCode = "device-a",
            orderNo = "",
            startedAt = startedAt,
            deviceName = "测试热水器",
            createdAt = now
        )

        val result = SettlementReconciler.reconcile(
            listOf(legacy),
            listOf(
                bill("", "其他热水器", "2026-09-22 17:00:03", "9.00"),
                bill("", "测试热水器", "2026-09-22 17:00:03", "0.48")
            ),
            now
        )

        assertEquals(listOf(SettlementUpdate("device-a", 0.48)), result.updates)
        assertTrue(result.remaining.isEmpty())
    }

    @Test
    fun `legacy record stays pending when multiple same-device bills match`() {
        val legacy = pending("device-a", "")
        val bills = listOf(
            bill("order-a", "测试热水器", "2026-09-22 17:00:03", "0.48"),
            bill("order-b", "测试热水器", "2026-09-22 17:01:00", "0.90")
        )

        val result = SettlementReconciler.reconcile(listOf(legacy), bills, now)
        assertTrue(result.updates.isEmpty())
        assertEquals(listOf(legacy), result.remaining)
    }

    @Test fun oneBillWithTwoLegacyCandidatesSettlesNeither() {
        val first = pending("A", "")
        val second = first.copy(startedAt = first.startedAt + 1000)
        val row = bill("server-no", first.deviceName, "2026-09-22 17:00:03", "0.48")
        val r = SettlementReconciler.reconcile(listOf(first, second), listOf(row), now)
        assertTrue(r.confirmed.isEmpty())
        assertEquals(listOf(first, second), r.remaining)
    }

    @Test fun exactOrderOwnsBillAndItsAliasesRemainUnavailableAcrossLaterRuns() {
        val legacy = pending("A", "")
        val exact = legacy.copy(orderNo = "server-no")
        val row = bill("server-no", legacy.deviceName, "2026-09-22 17:00:03", "0.48")
        val first = SettlementReconciler.reconcile(listOf(legacy, exact), listOf(row), now)
        assertEquals(mapOf(exact to 0.48), first.confirmed)
        assertEquals(listOf(legacy), first.remaining)
        val already = first.claims.getValue(exact)
        assertTrue("server-no" in already && "id-server-no" in already)
        val rerun = SettlementReconciler.reconcile(listOf(legacy), listOf(row), now, already)
        assertEquals(listOf(legacy), rerun.remaining)
        assertTrue(rerun.confirmed.isEmpty())
    }

    @Test fun exactLiveBillIncludesAllAliasesAndRejectsConflictingDuplicates() {
        val item = pending("A", "server-no")
        val row = bill("server-no", item.deviceName, "2026-09-22 17:00:03", "0.48")
        val collision = row.copy(consumeBillDTO = row.consumeBillDTO.copy(orderId = "alternate-id", consumeMoney = "0.88"))
        assertEquals(null, matchSettlementBill(listOf(row, collision), "server-no", item.deviceName, 0, now))
        val info = SettlementBillProbe().afterLookup(true, row)
        assertEquals(setOf("server-no", "id-server-no"), info.billKeys)
    }

    @Test fun delayedReceiptSurvivesSerializationAndKeepsCauseAcrossRequeue() {
        val p = pending("heater", "").copy(authOwner = "owner", cause = SettlementCause.AUTO)
        val gson = com.google.gson.Gson()
        val restored = gson.fromJson(gson.toJson(p), PendingSettlement::class.java)
        assertEquals(SettlementCause.AUTO, restored.effectiveCause)
        val later = restored.copy(orderNo = "assigned", cause = null).retainingReceiptFrom(restored)
        assertEquals(restored.receiptKey(), later.receiptKey())
        assertEquals(SettlementCause.AUTO, later.effectiveCause)
        assertEquals(SettlementCause.AUTO, later.copy(cause = SettlementCause.MANUAL).retainingReceiptFrom(later).effectiveCause)
        assertEquals(64, later.receiptKey()?.length)
        assertFalse(later.receiptKey()!!.contains("heater"))
    }

    @Test fun receiptOwnershipAndOrderAreDistinctAndLegacyCauseIsUnknown() {
        val p = pending("heater", "1").copy(authOwner = "A", cause = SettlementCause.MANUAL)
        assertFalse(p.receiptKey() == p.copy(authOwner = "B").receiptKey())
        assertFalse(p.receiptKey() == p.copy(snCode = "other").receiptKey())
        assertFalse(p.receiptKey() == p.copy(orderNo = "2").receiptKey())
        assertEquals(null, p.copy(authOwner = null).receiptKey())
        val legacy = com.google.gson.Gson().fromJson("""{"snCode":"h","orderNo":"old","startedAt":42,"createdAt":44}""", PendingSettlement::class.java)
        assertEquals(SettlementCause.UNKNOWN, legacy.effectiveCause)
        assertEquals(null, legacy.receiptKey())
    }

    @Test fun claimKeysArePartitionedByOriginalBillingAccount() {
        val a = billingClaimPrefix("owner-A", "12", "3")
        assertFalse(a == billingClaimPrefix("owner-A", "1", "23"))
        assertFalse(a == billingClaimPrefix("owner-B", "12", "3"))
    }

    @Test fun anOlderFinishedOrderIsNotNewerWhenItsAmountArrivesLast() {
        val aFinished = now - 100
        val bFinished = now
        assertTrue(ConsumptionCachePolicy.shouldUpdate(0.9, bFinished, aFinished))
        assertFalse(ConsumptionCachePolicy.shouldUpdate(0.5, aFinished, bFinished))
    }

    private fun pending(sn: String, order: String, createdAt: Long = now) = PendingSettlement(
        snCode = sn,
        orderNo = order,
        startedAt = epoch("2026-09-22 17:00:05"),
        deviceName = "测试热水器",
        createdAt = createdAt
    )

    private fun bill(order: String, name: String, date: String, money: String) = BillItem(
        BillDTO(
            orderId = "id-$order",
            consumeDate = date,
            consumeMoney = money,
            description = "设备:$name",
            orderNo = order.ifEmpty { null }
        )
    )

    private fun epoch(value: String): Long = LocalDateTime.parse(
        value,
        java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    ).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
