package com.hualala.linyu.card

import com.google.gson.Gson
import java.time.LocalDate
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay

internal const val PAGE_SIZE = 20
internal data class History(val rows: List<Record> = emptyList(), val endReached: Boolean = false,
                            val updated: Long = 0) {
    fun covers(span: Span): Boolean {
        if (updated <= 0 || span.end > java.time.Instant.ofEpochMilli(updated).atZone(zone).toLocalDate()) return false
        return endReached || (rows.isNotEmpty() && rows.last().date < span.start)
    }
}
internal data class Part(val rows: List<Record>, val total: Int?)
internal fun ownerKey(account: String) = MessageDigest.getInstance("SHA-256").digest(account.toByteArray())
    .joinToString("") { "%02x".format(it.toInt() and 255) }
internal object HistoryCodec {
    private val gson = Gson()
    fun encode(history: History) = gson.toJson(history)
    fun decode(value: String?): History = runCatching {
        val h = gson.fromJson(value ?: return History(),History::class.java)
        require(h.updated > 0 && h.rows.all { it.instant != null && it.cents >= 0 && it.detail.isNotEmpty() })
        h
    }.getOrDefault(History())
}

// Reuse only a matching, unique run at the page boundary. Identical individual purchases
// are valid. Never deduplicate them by amount, merchant or wall-clock second.
internal fun overlap(fresh: List<Record>, cached: List<Record>, total: Int?): Int? {
    if (fresh.size < 4 || cached.size < 4) return null
    val len = minOf(8,fresh.size,cached.size)
    val tail = fresh.takeLast(len)
    var match: Int? = null
    for (i in 0..minOf(cached.size-len,fresh.size-len)) {
        if (cached.subList(i,i+len) != tail) continue
        val shift = fresh.size-len-i
        if (total != null && shift+cached.size > total) continue
        if (fresh.subList(shift,fresh.size) != cached.subList(0,i+len)) continue
        if (match != null) return null
        match = i+len
    }
    return match
}

internal suspend fun syncHistory(
    old: History, target: Span, now: Long, force: Boolean, budget: Int = 16,
    progress: suspend (History) -> Unit = {}, fetch: (Int) -> Part
): History {
    val rows = ArrayList<Record>()
    var page = 1
    var canReuse = !force
    var size: Int? = null
    var partial = History()
    repeat(budget) {
        currentCoroutineContext().ensureActive()
        val part = fetch(page)
        val batch = part.rows
        if (part.total != null) {
            if (size != null && size != part.total) throw CardProblem("账单有更新，请下拉刷新")
            size = part.total
        }
        if (batch.size > PAGE_SIZE || batch.any { it.instant == null || it.cents < 0 } ||
            !batch.zipWithNext().all { (a,b) -> a.time >= b.time } ||
            (rows.isNotEmpty() && batch.isNotEmpty() && rows.last().time < batch.first().time))
            throw CardProblem("账单顺序异常，请下拉刷新")
        if (page > 1 && batch.isNotEmpty() && rows.takeLast(PAGE_SIZE) == batch)
            throw CardProblem("学校返回重复页，暂未合计剩余明细")
        rows.addAll(batch)
        if (size != null && (rows.size > size!! || batch.size < PAGE_SIZE && rows.size < size!!))
            throw CardProblem("学校账单分页不完整，请稍后重试")
        var done = batch.size < PAGE_SIZE || size == rows.size
        if (!done && canReuse) {
            val n = overlap(rows,old.rows,size)
            if (n != null) {
                val cached = old.rows.drop(n)
                rows.addAll(cached)
                done = (old.endReached && (size == null || size == rows.size)) || size == rows.size
                canReuse = false
            }
        }
        partial = History(rows.toList(),done,now)
        if (done || partial.covers(target)) return partial
        if (!force || rows.size >= old.rows.size) progress(partial)
        // Re-fetch the incomplete boundary page after a non-page-sized incremental insert.
        while (rows.size % PAGE_SIZE != 0) rows.removeAt(rows.lastIndex)
        page = rows.size / PAGE_SIZE + 1
        delay(160)
    }
    return partial
}
