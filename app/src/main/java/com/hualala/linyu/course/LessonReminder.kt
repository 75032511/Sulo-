package com.hualala.linyu.course

import java.time.LocalDate
import java.time.LocalDateTime

/** An occurrence is specific to a profile, term, day, lesson and time slot. */
internal fun School.occurrence(day:LocalDate, lesson:Lesson)=
    listOf(profile.id,term.id,day,lesson.id,lesson.first,lesson.last).joinToString("/")

internal fun School.withInitialReminders()=copy(profiles=profiles.map {
    it.copy(options=it.options.copy(island=true))
})

internal fun School.currentReminder(now:LocalDateTime, muted:String?, epoch:Long):Phase? {
    val opt=options
    if(!opt.island || opt.silentUntil>epoch || (opt.schoolDays && now.dayOfWeek.value>5))return null
    return term.phase(now,opt.advance)?.takeUnless{occurrence(now.toLocalDate(),it.lesson)==muted}
}

internal fun School.nextReminder(now:LocalDateTime,widgets:Boolean,silentEnd:LocalDateTime?):LocalDateTime? {
    val opt=options
    val today=now.toLocalDate()
    var next:LocalDateTime?=if(widgets)today.plusDays(1).atStartOfDay() else null
    fun consider(dt:LocalDateTime){
        if(dt>now && (next==null || dt<next))next=dt
    }
    if(opt.island && silentEnd!=null)consider(silentEnd)
    val currentWeek=term.week(today)
    term.lessons.asSequence().filterNot{it.hidden}.forEach{l->
        val active=opt.island && !l.mute && (!opt.schoolDays || l.day<=5)
        if(!widgets && !active)return@forEach
        val week=l.weeks.filter{it>=currentWeek}.sorted()
        for(index in week){
            val day=term.date(index,l.day)
            val end=day.atTime(term.end(l))
            if(end<=now)continue
            val start=day.atTime(term.begin(l))
            if(active)consider(start.minusMinutes(opt.advance.toLong()))
            consider(start)
            consider(end)
            break
        }
    }
    return next
}

internal fun useExactCourseAlarm(enabled:Boolean,allowed:Boolean)=enabled && allowed

internal fun useAlarmClockForCourseSlot(slot:Int,islandEnabled:Boolean,exactAllowed:Boolean)=
    slot in 0 until REMINDER_SLOTS && islandEnabled && exactAllowed

internal const val ALARM_BOUNDARY_GRACE_SECONDS=5L
internal fun reminderEvaluationTime(now:LocalDateTime,scheduledWake:Boolean):LocalDateTime=
    if(scheduledWake) now.plusSeconds(ALARM_BOUNDARY_GRACE_SECONDS) else now

// Register distinct boundaries before exiting the app. Never rely on the previous wake-up
// to be delivered in order for the next class to have a pending alarm.
internal const val REMINDER_SLOTS=6
internal fun School.upcomingWakes(now:LocalDateTime,widgets:Boolean,silentEnd:LocalDateTime?,
    retryAt:LocalDateTime?=null):List<LocalDateTime> {
    val events=sortedSetOf<LocalDateTime>()
    if(widgets)nextReminder(now,true,silentEnd)?.let(events::add)
    if(options.island) {
        if(retryAt!=null && retryAt>now)events.add(retryAt)
        var after=now
        repeat(REMINDER_SLOTS){
            val next=nextReminder(after,false,silentEnd) ?: return events.take(REMINDER_SLOTS)
            events.add(next)
            after=next
        }
    }
    return events.take(REMINDER_SLOTS)
}

internal fun School.upcomingCourseWakes(now:LocalDateTime,silentEnd:LocalDateTime?,
    retryAt:LocalDateTime?=null):List<LocalDateTime> =
    upcomingWakes(now,widgets=false,silentEnd=silentEnd,retryAt=retryAt)

internal fun School.nextWidgetWake(now:LocalDateTime):LocalDateTime? =
    nextReminder(now,widgets=true,silentEnd=null)
