package com.hualala.linyu.course

import java.time.LocalDate
import java.time.LocalTime
import java.time.Duration

// Keep the previous explicit "hide weekends" preference during upgrade.
val Options.columnMode: Int get() = if (weekMode == 0 && !weekends) 2 else weekMode
fun Term.columns(day:LocalDate, options:Options):Int = when(options.columnMode) {
    1 -> 7
    2 -> 5
    else -> {
        val current = week(day)
        if (lessons.any { !it.hidden && it.day >= 6 && current in it.weeks }) 7 else 5
    }
}

data class Stack(val items:List<Lesson>) {
    val primary get() = items.first()
    val first = items.minOf { it.first }
    val last = items.maxOf { it.last }
}

// A stable preference per schedule, independent of network row order.
fun Term.prefer(id:String):Term {
    val valid = lessons.mapTo(hashSetOf()) { it.id }
    require(id in valid)
    return copy(priority=listOf(id) + priority.filter { it != id && it in valid })
}

fun Term.stacks(date:LocalDate):List<Stack> {
    val result = mutableListOf<Stack>()
    val order = priority.withIndex().associate { it.value to it.index }
    val group = mutableListOf<Lesson>()
    fun flush() {
        if (group.isNotEmpty()) {
            result += Stack(group.sortedBy { order[it.id] ?: Int.MAX_VALUE })
            group.clear()
        }
    }
    var end = 0
    for (lesson in on(date)) {
        if (lesson.first > end) flush()
        group += lesson
        end = maxOf(end, lesson.last)
    }
    flush()
    return result
}

// A break has zero grid height. Place its marker at the shared row boundary.
fun Term.marker(time:LocalTime):Float? {
    for ((i, slot) in slots.withIndex()) {
        val begin = LocalTime.parse(slot.substringBefore('-'))
        val end = LocalTime.parse(slot.substringAfter('-'))
        if (time < begin) return if (i == 0) null else i.toFloat()
        if (time < end) return i + Duration.between(begin,time).seconds.toFloat() /
            Duration.between(begin,end).seconds
    }
    return null
}

fun zoomBy(old:Float, change:Float) =
    if(change.isFinite() && change > 0f) (old * change).coerceIn(1f,3f) else old

fun Term.currentDay(today:LocalDate):LocalDate = when {
    week(today) < 1 -> LocalDate.parse(start)
    week(today) > count -> date(count,1)
    else -> today
}
