package com.hualala.linyu.course

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class Reminder41Test {
    private val day=LocalDate.of(2026,12,14)
    private val a=Lesson(name="第一节",first=1,last=1)
    private val b=Lesson(name="第二节",first=2,last=2)
    private val t=Term(start=day.toString(),lessons=listOf(a,b))
    private fun school(opt:Options=Options(),term:Term=t)=School(listOf(Profile(terms=listOf(term),options=opt)))
    private val s=school()
    private fun time(h:Int,m:Int)=day.atTime(h,m)
    private fun ms(dt:LocalDateTime)=dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun upgradeAndOptOutPersist() {
        val old=school(Options(island=false)).copy(profiles=listOf(Profile(options=Options(island=false)),Profile(options=Options(island=false))))
        val upgraded=old.withInitialReminders()
        assertTrue(upgraded.profiles.all { it.options.island })
        assertTrue(Options().island)
        val saved=upgraded.replace(upgraded.profile.copy(options=upgraded.options.copy(island=false)))
        assertFalse(decode(encode(saved)).options.island)
    }
    @Test fun coldStartRebuildsNextWakeWithoutRunningUi() {
        assertEquals(time(7,50),decode(encode(s)).nextReminder(time(6,12),false,null))
        assertEquals(time(8,0),s.nextReminder(time(7,51),false,null))
        assertEquals(time(8,40),s.nextReminder(time(8,2),false,null))
        assertEquals(time(8,45),s.nextReminder(time(8,40),false,null))
        assertEquals(time(8,50),s.nextReminder(time(8,45),false,null))
        assertEquals(time(7,50).plusWeeks(1),s.nextReminder(time(10,0),false,null))
    }
    @Test fun dismissalIsScopedToProfileDateAndLesson() {
        val hidden=s.occurrence(day,a)
        listOf(time(7,55),time(8,0),time(8,43)).forEach {
            assertNull(s.currentReminder(it,hidden,ms(it)))
        }
        assertEquals(b,s.currentReminder(time(8,46),hidden,0)?.lesson)
        assertEquals(a,s.currentReminder(time(8,15).plusWeeks(1),hidden,0)?.lesson)
        assertNotEquals(hidden,school().occurrence(day,a))
        assertNotEquals(hidden,s.occurrence(day,a.copy(first=3,last=3)))
        assertEquals(a,s.currentReminder(time(8,15),null,0)?.lesson)
    }
    @Test fun disabledNoAlarmUnlessWidget() {
        val off=school(Options(island=false))
        assertNull(off.nextReminder(time(7,0),false,null))
        assertEquals(time(8,0),off.nextReminder(time(7,0),true,null))
        assertNull(off.currentReminder(time(8,15),null,0))
        assertNull(school(term=t.copy(lessons=emptyList())).nextReminder(time(7,0),false,null))
    }
    @Test fun mutedWeekendAndSilence() {
        val first=time(8,0)
        assertNull(school(term=t.copy(lessons=listOf(a.copy(mute=true)))).nextReminder(first,false,null))
        val weekend=school(Options(schoolDays=true),t.copy(lessons=listOf(a.copy(day=7))))
        assertNull(weekend.nextReminder(first,false,null))
        assertNull(weekend.currentReminder(first.plusDays(6),null,0))
        val until=time(8,20)
        val quiet=school(Options(silentUntil=ms(until)))
        assertNull(quiet.currentReminder(first,null,ms(first)))
        assertEquals(until,quiet.nextReminder(first,false,until))
        assertEquals(a,quiet.currentReminder(until,null,ms(until))?.lesson)
    }
    @Test fun exactAccessOffFallsBack() {
        assertFalse(useExactCourseAlarm(true,false))
        assertFalse(useExactCourseAlarm(false,true))
        assertTrue(useExactCourseAlarm(true,true))
        for(slot in 0 until REMINDER_SLOTS){
            assertTrue(useAlarmClockForCourseSlot(slot,true,true))
            assertFalse(useAlarmClockForCourseSlot(slot,false,true))
            assertFalse(useAlarmClockForCourseSlot(slot,true,false))
        }
        assertFalse(useAlarmClockForCourseSlot(-1,true,true))
        assertFalse(useAlarmClockForCourseSlot(REMINDER_SLOTS,true,true))
    }
    @Test fun widgetMidnightDoesNotStealCourseAlarmSlots() {
        val night=time(22,0)
        val wakes=s.upcomingCourseWakes(night,null)
        assertEquals(REMINDER_SLOTS,wakes.size)
        val midnight=day.plusDays(1).atStartOfDay()
        assertFalse(midnight in wakes)
        assertEquals(midnight,s.nextWidgetWake(night))
    }
    @Test fun earlyWakeGraceAppliesToSilentUntil() {
        val until=time(8,20)
        val quiet=school(Options(silentUntil=ms(until)))
        val early=until.minusSeconds(3)
        val eval=reminderEvaluationTime(early,scheduledWake=true)
        assertEquals(a,quiet.currentReminder(eval,null,ms(eval))?.lesson)
    }
    @Test fun scheduledWakeGraceHandlesEarlyAlarmDelivery() {
        val early=time(7,49).plusSeconds(57)
        val eval=reminderEvaluationTime(early,scheduledWake=true)
        assertEquals(a,s.currentReminder(eval,null,0)?.lesson)
        assertEquals(listOf(time(8,0),time(8,40),time(8,45),time(8,50),time(9,35),time(7,50).plusWeeks(1)),
            s.upcomingWakes(eval,false,null))
        assertEquals(early,reminderEvaluationTime(early,scheduledWake=false))
        assertNull(s.currentReminder(reminderEvaluationTime(early,scheduledWake=false),null,0))
    }
    @Test fun serviceOrderAndVisibilitySurviveRestore() {
        val moved=moveService(shortcutsOrder,0,5)
        assertEquals(shortcutsOrder.first(),moved[5])
        assertEquals(services.toSet(),moved.toSet())
        val options=Options(order=moved,serviceOrderEdited=true,hidden=setOf(serviceHidden("校园卡")))
        val restored=decode(encode(school(options))).options
        assertEquals(moved,restored.serviceOrder())
        assertTrue(serviceHidden("校园卡") in restored.hidden)
        assertFalse("校园卡" in restored.hidden)
        assertEquals(services,restored.copy(order=services).serviceOrder())
    }

    @Test fun independentTriggersSurviveMissingFirstWake(){
        val times=s.upcomingWakes(time(7,30),false,null)
        assertEquals(listOf(time(7,50),time(8,0),time(8,40),time(8,45),time(8,50),time(9,35)),times)
        assertTrue(times.zipWithNext().all{it.first<it.second})
        assertTrue(time(8,50) in decode(encode(s)).upcomingWakes(time(8,2),false,null))
    }
    @Test fun duplicateTimeAndReset(){
        val r=school(Options(advance=0)).upcomingWakes(time(7,0),false,null)
        assertEquals(r.distinct(),r)
        assertEquals(REMINDER_SLOTS,r.size)
        assertEquals(emptyList<LocalDateTime>(),school(Options(island=false)).upcomingWakes(time(7,0),false,null))
        assertEquals(1,school(Options(island=false)).upcomingWakes(time(7,0),true,null).size)
    }
    @Test fun busyRetryDoesNotDisplaceNextBoundary(){
        val times=s.upcomingWakes(time(8,39),true,null,time(8,41))
        assertEquals(listOf(time(8,40),time(8,41),time(8,45)),times.take(3))
        assertTrue(s.upcomingWakes(time(7,0),false,time(7,15)).first()==time(7,15))
    }
    @Test fun endOfTermAndExpiredRetryAreBounded(){
        val lastOnly=school(term=Term(start=day.toString(),count=1,lessons=listOf(a.copy(weeks=listOf(1)))))
        val tail=lastOnly.upcomingWakes(time(7,30),false,null)
        assertEquals(listOf(time(7,50),time(8,0),time(8,45)),tail)
        assertEquals(tail,lastOnly.upcomingWakes(time(7,30),false,null,time(7,20)))
        val withWidget=lastOnly.upcomingWakes(time(9,0),true,null)
        assertEquals(listOf(day.plusDays(1).atStartOfDay()),withWidget)
    }
    @Test fun widgetDayModelShowsAllDailyLessonsAndLegacyServiceMigration(){
        val c1=a.copy(name="高等数学(上)",room="公教201",teacher="张老师")
        val c2=b.copy(name="大学物理",room="信自105",teacher="李老师")
        val c3=Lesson(name="线性代数",day=2,first=1,last=2,room="公教302",teacher="王老师")
        val term=Term(start=day.toString(),lessons=listOf(c1,c2,c3))

        val midDay=widgetDayModel(term,time(8,55))
        assertEquals("12.14",midDay.dateText)
        assertEquals("周一",midDay.dowText)
        assertFalse(midDay.isTomorrow)
        assertEquals(2,midDay.items.size) // Both ended and active/upcoming lessons of the day shown
        assertTrue(midDay.items[0].ended)
        assertTrue(midDay.items[1].active)
        assertEquals(1,midDay.remainingCount)
        assertEquals("今日还有1门课 >",midDay.footerText)

        val finished=widgetDayModel(term,time(21,30))
        assertEquals(2,finished.items.size)
        assertEquals(0,finished.remainingCount)
        assertEquals("今日2门课已结束 >",finished.footerText)

        val noToday=widgetDayModel(Term(start=day.toString(),lessons=listOf(c3)),time(10,0))
        assertTrue(noToday.isTomorrow)
        assertEquals("12.15",noToday.dateText)
        assertEquals("周二",noToday.dowText)
        assertEquals(1,noToday.items.size)
        assertEquals("明日共有1门课 >",noToday.footerText)

        val empty=widgetDayModel(Term(start=day.toString(),lessons=emptyList()),time(10,0))
        assertTrue(empty.items.isEmpty())
        assertEquals("今日无课 · 查看课表 >",empty.footerText)

        // Verify legacy 7-item service order migrates cleanly to include 洗澡钱包 & 桌面小组件
        val legacyJson=encode(school(Options(order=listOf("校园卡","校园卡账单","洗澡","吹风","洗澡账单","吹风订单","导入课表"))))
        val migrated=decode(legacyJson).options.order
        assertEquals(services.toSet(),migrated.toSet())
        assertTrue("洗澡钱包" in migrated && "桌面小组件" in migrated)
    }
}
