package com.hualala.linyu.card

import com.hualala.linyu.model.BillDTO
import com.hualala.linyu.model.BillItem
import com.hualala.linyu.ui.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CampusLedgerTest {
    private val now = LocalDate.of(2026,12,14)
    @Test fun ranges() {
        assertEquals(listOf(7L,30L,90L,1L,1L,14L,348L),(0..6).map{ledgerWindow(it,now).range.days})
        for (i in 0..3) {
            val w=ledgerWindow(i,now)
            assertEquals(w,w.move(-1,now).move(1,now))
            assertTrue(w.move(-1,now).range.end < w.range.start)
        }
    }
    @Test fun distinctCategoriesAndUnknownCoverage() {
        val records=listOf("一食堂","一食堂","超市").map{Record("2026-12-14 12:00:00",it,"4",120,true).asEntry()}
        val result=ledgerBuckets(ledgerWindow(0,now).range,records,listOf("餐饮","超市")){it.start>=now.minusDays(1)}
        assertEquals(7,result.size)
        assertNull(result.first().bar.total)
        assertEquals(0L,result[5].bar.total)
        assertEquals(listOf(240L,120L),result.last().bar.amounts)
        assertEquals(360L,result.last().bar.total)
    }
    @Test fun invalidWaterAmountsAreNeverZero() {
        fun entry(amount:String)=waterEntry(BillItem(BillDTO("id","2026-12-14 09:00:00",amount,"饮水机","number")),true,true)!!
        assertEquals(109L,entry("1.09").cents)
        assertEquals("number",entry("1").number)
        assertTrue(entry("1").pending)
        for(amount in listOf("NaN","0.123","-0.02",""))assertNull(entry(amount).cents)
    }
    @Test fun yearlyAndWeeklyBucketsAreContinuous() {
        for(i in listOf(1,2,6)) {
            val r=ledgerWindow(i,now).range
            val buckets=ledgerBuckets(r,emptyList(),emptyList()){true}
            assertEquals(r.days,buckets.sumOf{it.span.days})
            assertTrue(buckets.zipWithNext().all{(a,b)->a.span.end.plusDays(1)==b.span.start})
        }
    }
    @Test fun windDoesNotClaimPartialLastDay() {
        val wind=WindHistory(emptyList(),false,now.minusDays(2))
        assertTrue(wind.covers(Span(now,now)))
        assertFalse(wind.covers(Span(now.minusDays(2),now)))
    }
    @Test fun springResponseAndTiming() {
        val motion=LiquidDockMotion(0)
        motion.begin(2.0)
        assertEquals(420.0,motion.selection.stiffness,0.0)
        motion.setPanel(true)
        assertEquals(14.5,motion.panel.damping,0.0)
        motion.advance(1.0/60)
        assertTrue(motion.panel.x>0)
        motion.setPanel(false)
        assertEquals(19.0,motion.panel.damping,0.0)
        assertEquals(42L,MorphMotion.StaggerMs)
        assertEquals(.875f,MorphMotion.easeOut(.5f),.0001f)
    }
    @Test fun quickRangesMorphInSevenSlotsWithoutDroppingTransactions() {
        for(i in 0..2){
            val r=ledgerWindow(i,now).range
            val rows=(0L until r.days).map { LedgerItem(now.minusDays(it),"","餐厅","餐饮",7L,"已入账") }
            val buckets=ledgerBuckets(r,rows,listOf("餐饮"),true){true}
            assertEquals(7,buckets.size)
            assertEquals(r.start,buckets.first().span.start)
            assertEquals(r.end,buckets.last().span.end)
            assertEquals(r.days*7,buckets.sumOf{it.bar.total!!})
            assertTrue(buckets.zipWithNext().all{(a,b)->a.span.end.plusDays(1)==b.span.start})
        }
    }
}
