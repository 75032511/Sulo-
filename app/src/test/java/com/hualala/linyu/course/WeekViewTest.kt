package com.hualala.linyu.course

import org.junit.Test
import org.junit.Assert.*
import java.time.*

class WeekViewTest {
    private val mon = LocalDate.of(2026,8,24)
    private val base = Lesson(name="高等数学", weeks=listOf(1,2), day=1, first=1, last=2)
    private val semester = Term(start=mon.toString(), lessons=listOf(base))

    @Test fun upgradeOldMenusWithoutLosingPersonalData() {
        val old = """{"profiles":[{"id":"11111111-2222-3333-4444-555555555555","label":"测试",
            "options":{"daily":true,"weekends":false,"island":true,
            "home":["学习待办","校园卡","下一节","快捷入口","今日课程"],
            "quick":["吹风","学习管理","洗澡"],"hidden":["学习待办","校园卡"],
            "order":["学习管理","吹风","校园卡","校园卡账单","洗澡","洗澡账单","吹风订单","导入课表"]},
            "terms":[{"start":"2026-08-24","lessons":[{"id":"x","name":"数学","weeks":[1]}],
            "tasks":[{"title":"历史记录","due":"2026-09-01T16:00","file":"content://legacy"}],
            "attendance":{"x":"出席"},"remote":"0/21"}]}]}"""
        val migrated=decode(old)
        assertEquals(listOf("吹风","洗澡"),migrated.options.quick)
        assertEquals("校园卡",migrated.options.home.first())
        assertEquals(setOf("校园卡"),migrated.options.hidden)
        assertEquals("吹风",migrated.options.order.first())
        assertTrue(migrated.options.island)
        assertFalse(migrated.options.daily)
        assertEquals("数学",migrated.term.lessons.single().name)
        assertEquals("0/21",migrated.term.remote)
        assertEquals("content://legacy",migrated.term.tasks.single().file)
        assertEquals("出席",migrated.term.attendance["x"])
        assertEquals(migrated,decode(encode(migrated)))
    }

    @Test fun autoColumnsFollowVisibleClassesEachWeek(){
        val sat=base.copy(id=uid(),day=6,weeks=listOf(2))
        val t=semester.copy(lessons=listOf(base,sat))
        assertEquals(5,t.columns(mon,Options()))
        assertEquals(7,t.columns(mon.plusWeeks(1),Options()))
        assertEquals(5,t.copy(lessons=listOf(sat.copy(hidden=true))).columns(mon.plusWeeks(1),Options()))
        assertEquals(7,t.columns(mon,Options(weekMode=1)))
        assertEquals(5,t.columns(mon.plusWeeks(1),Options(weekMode=2)))
        assertEquals(5,t.columns(mon.plusWeeks(1),Options(weekends=false)))
    }

    @Test fun blocksStackOnlyWhenTheyActuallyMeet(){
        val other=base.copy(id=uid(),name="物理",weeks=listOf(1),first=2,last=3)
        val later=base.copy(id=uid(),name="化学",first=4,last=5)
        val t=semester.copy(lessons=listOf(later,other,base))
        assertEquals(2,t.stacks(mon).size)
        assertEquals(listOf(base,other),t.stacks(mon).first().items)
        assertEquals(listOf(base,later),t.stacks(mon.plusWeeks(1)).map{it.primary})
        val pinned=t.prefer(other.id)
        assertEquals(other,pinned.stacks(mon).first().primary)
        val restored=decode(encode(School().update(pinned))).term
        assertEquals(other,restored.stacks(mon).first().primary)
        assertEquals(base,restored.prefer(base.id).stacks(mon).first().primary)
    }

    @Test fun timeMarkerUsesActualPeriodTimes(){
        val t=semester.copy(slots=listOf("08:00-08:45","08:50-09:35","14:00-14:45"))
        assertNull(t.marker(LocalTime.of(7,59)))
        assertEquals(0f,t.marker(LocalTime.of(8,0))!!)
        assertEquals(1f,t.marker(LocalTime.of(8,48))!!)
        assertEquals(2f,t.marker(LocalTime.NOON)!!)
        assertEquals(2.5f,t.marker(LocalTime.of(14,22,30))!!,0.001f)
        assertNull(t.marker(LocalTime.of(14,45)))
    }
    @Test fun pinchStaysInsideBounds(){
        assertEquals(1f,zoomBy(1f,0.5f))
        assertEquals(3f,zoomBy(2f,2f))
        assertEquals(1.5f,zoomBy(1f,1.5f))
        assertEquals(1f,zoomBy(1f,Float.NaN))
    }

    @Test fun chooseCurrentWeekAndClampOnHolidays(){
        assertEquals(mon, semester.currentDay(mon.minusWeeks(2)))
        assertEquals(mon.plusDays(4), semester.currentDay(mon.plusDays(4)))
        assertEquals(mon.plusWeeks(19), semester.currentDay(mon.plusWeeks(30)))
    }

    @Test fun prioritySurvivesTeacherAndRoomUpdates(){
        val a=base.copy(key="A", source="教务")
        val b=base.copy(id=uid(),name="计算机",key="B",source="教务")
        val saved=semester.copy(lessons=listOf(a,b)).prefer(b.id)
        val synced=saved.merge("教务", listOf(a.copy(id=uid()),b.copy(id=uid(),room="B101")))
        assertEquals("B101",synced.stacks(mon).single().primary.room)
        assertEquals(a,synced.copy(lessons=listOf(a)).stacks(mon).single().primary)
        assertEquals(listOf(a,b),saved.lessons)
    }
    @Test fun aHiddenLessonCannotWinOverVisibleOnes(){
        val hidden=base.copy(id=uid(),hidden=true)
        val t=semester.copy(lessons=listOf(base,hidden)).prefer(hidden.id)
        assertEquals(listOf(base),t.stacks(mon).single().items)
    }
    @Test fun unmodifiedCustomHomeOrderAndUserEntriesRemain(){
        val o=Options(order=services.reversed(),quick=listOf("导入课表"),hidden=setOf("校园卡"),weekMode=1)
        val s=School(profiles=listOf(Profile(options=o,terms=listOf(semester))))
        assertEquals(s,decode(encode(s)))
        assertEquals(7,decode(encode(s),true).term.columns(mon,o))
    }
}
