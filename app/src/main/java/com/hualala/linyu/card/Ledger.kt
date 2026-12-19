package com.hualala.linyu.card

import java.time.*
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.math.BigDecimal
import java.math.RoundingMode

internal enum class PeriodTab(val title: String) { WEEK("周"), MONTH("月"), YEAR("年"), CUSTOM("自定义") }
internal data class Span(val start: LocalDate, val end: LocalDate) {
    init { require(!start.isAfter(end)) }
    val days get() = ChronoUnit.DAYS.between(start,end)+1
    operator fun contains(d: LocalDate) = d >= start && d <= end
    fun caption() = if (start == end) "$start" else "$start 至 $end"
}
internal data class Window(val kind: PeriodTab, val range: Span) {
    fun move(n: Long, today: LocalDate): Window {
        val d = range.start
        return when (kind) {
            PeriodTab.CUSTOM -> {
                val start = minOf(today.minusDays(range.days-1),d.plusDays(n*range.days))
                Window(kind,Span(start,start.plusDays(range.days-1)))
            }
            else -> period(kind,when(kind) {
                PeriodTab.WEEK -> d.plusWeeks(n)
                PeriodTab.MONTH -> d.plusMonths(n)
                else -> d.plusYears(n)
            },today)
        }
    }
    fun previous(today: LocalDate): Span {
        val prev = move(-1,today).range
        val partial = when (kind) {
            PeriodTab.WEEK -> range.end.dayOfWeek != DayOfWeek.SUNDAY
            PeriodTab.MONTH -> range.end.dayOfMonth != range.end.lengthOfMonth()
            PeriodTab.YEAR -> range.end.dayOfYear != range.end.lengthOfYear()
            else -> false
        }
        if (!partial) return prev
        return Span(prev.start,minOf(prev.end,if (kind == PeriodTab.YEAR) range.end.minusYears(1)
            else prev.start.plusDays(range.days-1)))
    }
    fun label() = when(kind) {
        PeriodTab.MONTH -> "${range.start.year} 年 ${range.start.monthValue} 月"
        PeriodTab.YEAR -> "${range.start.year} 年"
        else -> range.caption()
    }
}
internal fun period(kind: PeriodTab, anchor: LocalDate, today: LocalDate): Window {
    val d = minOf(anchor,today)
    val start = when(kind) {
        PeriodTab.WEEK -> d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        PeriodTab.MONTH -> d.withDayOfMonth(1)
        PeriodTab.YEAR -> d.withDayOfYear(1)
        PeriodTab.CUSTOM -> d
    }
    val next = when(kind) {
        PeriodTab.WEEK -> start.plusWeeks(1)
        PeriodTab.MONTH -> start.plusMonths(1)
        PeriodTab.YEAR -> start.plusYears(1)
        PeriodTab.CUSTOM -> start.plusDays(1)
    }
    return Window(kind,Span(start,minOf(today,next.minusDays(1))))
}

internal val Record.date get() = LocalDate.parse(time.take(10))
internal val Record.recharge get() = type=="2" && !expense && !detail.contains(Regex("冲正|撤销|退费|退款|失败|待支付"))
internal data class Amounts(val spent: Long, val added: Long, val count: Int) {
    fun average(days: Long) = BigDecimal.valueOf(spent).divide(BigDecimal.valueOf(days),0,RoundingMode.HALF_UP).longValueExact()
}
internal fun amounts(rows: List<Record>) = Amounts(rows.sumOf { if (it.expense) it.cents else 0L },
    rows.sumOf { if (it.recharge) it.cents else 0L }, rows.count { it.expense })
internal fun comparison(current: Long, prior: Long): String {
    if (prior == 0L) return if (current == 0L) "持平" else "上期无消费"
    val delta = BigDecimal.valueOf(current-prior).movePointRight(2)
        .divide(BigDecimal.valueOf(prior),1,RoundingMode.HALF_UP)
    return when(delta.signum()) { 1 -> "↑ $delta%"; -1 -> "↓ ${delta.abs()}%"; else -> "持平" }
}
internal data class Bucket(val span: Span, val label: String, val sum: Amounts?)
internal class Overview(val window: Window, history: History, today: LocalDate) {
    val range = window.range
    val previous = window.previous(today)
    val rows = history.rows.filter { it.date in range }
    val sum = amounts(rows)
    val complete = history.covers(range)
    val change = if (complete && history.covers(previous))
        comparison(sum.spent, amounts(history.rows.filter { it.date in previous }).spent) else null
    val monthly = window.kind == PeriodTab.YEAR || range.days > 45
    val yearly = range.days > 1100
    val points = buildList {
        val days = rows.groupBy { it.date }
        var start = range.start
        while (start <= range.end) {
            val end = minOf(range.end, when {
                yearly -> start.withDayOfYear(start.lengthOfYear())
                monthly -> start.withDayOfMonth(start.lengthOfMonth())
                else -> start
            })
            val span = Span(start,end)
            val label = when {
                yearly -> start.year.toString()
                monthly -> if(range.start.year==range.end.year) "${start.monthValue}月" else "${start.year%100}/${start.monthValue}"
                window.kind==PeriodTab.WEEK -> "周"+ "一二三四五六日"[start.dayOfWeek.value-1]
                range.start.month != range.end.month -> "${start.monthValue}/${start.dayOfMonth}"
                else -> "${start.dayOfMonth}日"
            }
            val items = if (monthly) rows.filter { it.date in span } else days[start].orEmpty()
            add(Bucket(span,label,if (history.covers(span)) amounts(items) else null))
            start = end.plusDays(1)
        }
    }
}

internal fun thresholdCents(input: String): Long? {
    if (!Regex("[0-9]{1,6}([.][0-9]{1,2})?").matches(input)) return null
    return input.toBigDecimal().movePointRight(2).longValueExact().takeIf { it > 0 }
}
internal data class LowState(val latched: Boolean, val notifyOnce: Boolean)
internal fun lowState(enabled: Boolean, threshold: Long, wasLow: Boolean, balance: Long?): LowState {
    if (balance == null) return LowState(wasLow,false)
    if (balance >= threshold) return LowState(false,false)
    return LowState(wasLow || enabled, enabled && !wasLow)
}
internal fun hiddenName(value: String) = if (value.length < 2) "未提供" else value.take(1)+"＊".repeat(minOf(3,value.length-1))
internal fun hiddenNumber(value: String) = if (value.length < 5) "未提供" else "•••• "+value.takeLast(4)
