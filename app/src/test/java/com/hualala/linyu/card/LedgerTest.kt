package com.hualala.linyu.card

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class LedgerTest {
    private val today = LocalDate.of(2026,12,12)
    private val now = today.atTime(12,0).atZone(zone).toInstant().toEpochMilli()
    private fun row(days:Long, cents:Long=125, type:String="4", detail:String="校园食堂") =
        Record(today.minusDays(days).toString()+" 09:31:11",detail,type,cents,type=="4" || type=="1")
    private val month = period(PeriodTab.MONTH,today,today)
    private fun feed(n: Int) = (0 until n).map { row(it.toLong()) }
    private fun snapshot(n: Int, complete:Boolean=false) = History(feed(n),complete,now)
    @Test fun thisMonthVersusSameDays() {
        assertEquals(12L,month.range.days)
        assertEquals(Span(LocalDate.parse("2026-11-01"),LocalDate.parse("2026-11-12")),month.previous(today))
        assertEquals(31L,month.move(-1,today).previous(today).days)
        assertEquals(month,month.move(-1,today).move(1,today))
    }
    @Test fun leapDay() {
        val leap = LocalDate.of(2024,2,29)
        assertEquals(29L,period(PeriodTab.MONTH,leap,today).range.days)
        assertEquals(366L,period(PeriodTab.YEAR,leap,today).range.days)
        assertEquals(LocalDate.of(2023,2,28),period(PeriodTab.YEAR,leap,leap).previous(leap).end)
    }
    @Test fun mondayAndYearBoundary() {
        val newYear = LocalDate.of(2026,1,1)
        val w=period(PeriodTab.WEEK,newYear,newYear)
        assertEquals("2025-12-29",w.range.start.toString())
        assertEquals(4L,w.previous(newYear).days)
        assertEquals(7L,w.move(-1,newYear).range.days)
    }
    @Test fun customPeriod() {
        val w=Window(PeriodTab.CUSTOM,Span(today.minusDays(2),today))
        assertEquals(Span(today.minusDays(5),today.minusDays(3)),w.previous(today))
        assertEquals(w,w.move(-1,today).move(1,today))
        assertEquals(3,Overview(w,snapshot(10),today).points.size)
    }
    @Test(expected=IllegalArgumentException::class) fun reversedRangeRejected() {
        Span(today,today.minusDays(1))
    }
    @Test fun monetaryUnitsAndCounts() {
        val rows=listOf(row(0),row(0),row(1,80,"1"),row(1,2000,"2"),row(1,500,"2","退款"),row(2,200,"5"))
        val v=Overview(month,History(rows,true,now),today)
        assertEquals(Amounts(330,2000,3),v.sum)
        assertEquals(28L,v.sum.average(12))
        assertEquals(250L,v.points.last().sum!!.spent)
        assertEquals(0L,v.points.first().sum!!.spent)
    }
    @Test fun annualChartReconciles() {
        val v=Overview(period(PeriodTab.YEAR,today,today),snapshot(740),today)
        assertEquals(12,v.points.size)
        assertEquals(v.sum.spent,v.points.sumOf { it.sum!!.spent })
        assertEquals(v.sum.count,v.points.sumOf { it.sum!!.count })
        assertEquals(12,v.points.last().sum!!.count)
    }
    @Test fun unavailableDaysNotZeros() {
        val v = Overview(month,snapshot(3),today)
        assertFalse(v.complete)
        assertNull(v.change)
        assertEquals(2,v.points.count { it.sum!=null })
        assertNull(v.points.first().sum)
        assertFalse(History().covers(month.range))
        assertFalse(snapshot(0,true).covers(Span(today,today.plusDays(1))))
    }
    @Test fun ratios() {
        assertEquals("持平",comparison(0,0))
        assertEquals("上期无消费",comparison(100,0))
        assertEquals("↓ 12.5%",comparison(700,800))
        assertEquals("↑ 50.0%",comparison(1200,800))
    }
    @Test fun threshold() {
        assertEquals(1L,thresholdCents("0.01"))
        assertEquals(1000L,thresholdCents("10"))
        for (s in listOf("-5","","0","0.00","10.009","e10","1000000","NaN"))
            assertNull(thresholdCents(s))
    }
    @Test fun latchAndRecovery() {
        var low=false
        val notices=mutableListOf<Int>()
        listOf(1000L,999L,null,900L,0L,1000L,900L).forEachIndexed { i,v ->
            val s=lowState(true,1000L,low,v)
            low=s.latched
            if(s.notifyOnce) notices.add(i)
        }
        assertEquals(listOf(1,6),notices)
        assertFalse(lowState(true,1000,low,100).notifyOnce)
    }
    @Test fun disabledIsSilent() {
        for (a in listOf(0L,1L,9999L,null)) assertFalse(lowState(false,1000,false,a).notifyOnce)
        assertEquals(LowState(true,false),lowState(false,1000,true,999))
        assertEquals(LowState(false,false),lowState(false,1000,true,1200))
    }
    @Test fun accountPrivacy() {
        assertNotEquals(ownerKey("001"),ownerKey("002"))
        assertEquals(64,ownerKey("001").length)
        assertEquals("林＊＊",hiddenName("林小山"))
        assertEquals("•••• 5678",hiddenNumber("12345678"))
        assertEquals("未提供",hiddenNumber(""))
    }
    @Test fun cacheRoundTrip() {
        val h = snapshot(15,true)
        val json=HistoryCodec.encode(h)
        assertEquals(h,HistoryCodec.decode(json))
        assertEquals(History(),HistoryCodec.decode("not-json"))
        assertFalse(json.contains("account"))
    }
    @Test fun prependAndReuse() = runBlocking {
        val old=snapshot(60,true)
        val calls=mutableListOf<Int>()
        val new=listOf(row(0,2),row(0,2))+old.rows
        val result=syncHistory(old,month.range,now,false,fetch={p->
            calls.add(p)
            Part(new.take(20),62)
        })
        assertEquals(listOf(1),calls)
        assertEquals(new,result.rows)
        assertTrue(result.endReached)
    }
    @Test fun resumeAfterNonAlignedInsert() = runBlocking {
        val old=snapshot(40)
        val rows=listOf(row(0,2),row(0,2))+feed(65)
        val calls=mutableListOf<Int>()
        val result=syncHistory(old,Span(today.minusDays(200),today),now,false,fetch={p->
            calls.add(p)
            Part(rows.drop((p-1)*20).take(20),rows.size)
        })
        assertEquals(listOf(1,3,4),calls)
        assertEquals(rows,result.rows)
        assertTrue(result.endReached)
    }
    @Test fun batchBoundaryAndContinue() = runBlocking {
        val rows=feed(85)
        val target=Span(today.minusDays(200),today)
        val first=syncHistory(History(),target,now,false,2,fetch={p->Part(rows.drop((p-1)*20).take(20),null)})
        assertFalse(first.covers(target))
        assertEquals(40,first.rows.size)
        val second=syncHistory(first,target,now,false,fetch={p->Part(rows.drop((p-1)*20).take(20),null)})
        assertEquals(rows,second.rows)
    }
    @Test fun invalidPartialRejected() {
        for (bad in listOf(Part(listOf(row(0)),55), Part(listOf(row(1),row(0)),2),
            Part(listOf(row(0).copy(time="bad")),null))) {
            assertTrue(runCatching { runBlocking { syncHistory(History(),month.range,now,false,fetch={bad}) } }
                .exceptionOrNull() is CardProblem)
        }
    }
    @Test fun unknownTotalAndNoHistory() = runBlocking {
        val h=syncHistory(History(),month.range,now,false,fetch={Part(emptyList(),null)})
        assertTrue(h.covers(month.range))
    }
    @Test fun repeatedPageRejected() {
        val bad=Part(List(20){row(0)},null)
        assertTrue(runCatching {runBlocking {syncHistory(History(),month.range,now,false,fetch={bad})}}
            .exceptionOrNull() is CardProblem)
    }
}
