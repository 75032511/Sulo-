package com.hualala.linyu.card

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class RechargeTest {
    private val now = LocalDateTime.parse("2026-12-12T10:00:00").atZone(zone).toInstant().toEpochMilli()
    private fun card(cents: Long?, owner: String="sample-account") = CampusCard(owner,cents,"正常","")
    private val first = Record("2026-12-12 09:22:09","校园卡消费","4",350,true)
    private val incoming = Record("2026-12-12 10:00:03","校园卡充值","2",2000,false)
    private val check = Checkpoint.create(card(1000),listOf(first),now)
    private fun found(row: Record=incoming, balance: Long?=3000, at: Long=now+7000) =
        credit(check,card(balance),listOf(row,first),at)
    @Test fun successNeedsBoth() {
        assertEquals(incoming,found())
        assertNull(found(balance=1000))
        assertNull(found(balance=null))
        assertNull(found(balance=3001))
        assertNull(credit(check,card(3000),listOf(first),now+5000))
    }
    @Test fun amountComesFromSchoolOnly() {
        assertNotNull(found(incoming.copy(cents=1000),2000))
    }
    @Test fun noCrossAccount() {
        assertNull(credit(check,card(3000,"other"),listOf(incoming,first),now+5000))
    }
    @Test fun staleAndFuture() {
        assertNull(found(at=now+Checkpoint.WINDOW+1))
        assertNull(found(at=now-1000))
        assertNull(found(at=now+2000))
        assertNull(found(incoming.copy(time="invalid")))
        assertNull(found(incoming.copy(time="2026-12-12 09:59:59")))
    }
    @Test fun refundsAndReversals() {
        listOf("1","3","4","5","unknown","").forEach { assertNull(found(incoming.copy(type=it))) }
        listOf("退款","冲正","待支付","充值失败","充值撤销","退费").forEach { assertNull(found(incoming.copy(detail=it))) }
        assertNull(found(incoming.copy(expense=true)))
        assertNull(found(incoming.copy(cents=0)))
    }
    @Test fun rejectMultipleAndUnknownHead() {
        assertNull(credit(check,card(3000),listOf(incoming),now+5000))
        assertNull(credit(check,card(3000),listOf(incoming,first.copy(cents=50),first),now+5000))
    }
    @Test fun noHistoryBeforeCredit() {
        val snap = Checkpoint.create(card(1000),emptyList(),now)
        assertNotNull(credit(snap,card(3000),listOf(incoming),now+5000))
        assertNull(credit(snap,card(3000),listOf(incoming,first),now+5000))
    }
    @Test fun duplicateIsNotCredit() {
        val snap = Checkpoint.create(card(1000),listOf(incoming),now)
        assertNull(credit(snap,card(3000),listOf(incoming,incoming),now+5000))
    }
    @Test(expected=CardProblem::class) fun missingBalanceCannotStart() {
        Checkpoint.create(card(null),emptyList(),now)
    }
    @Test fun compactCredit() {
        assertEquals("+20",creditChip(2000))
        assertEquals("+0.01",creditChip(1))
        assertEquals("已到账",creditChip(99999999))
    }
}
