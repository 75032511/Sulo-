package com.hualala.linyu.utils

/** All callers hold this object's monitor through both the decision and the actual publication.
 * The standard drawer has one receipt per order. Only the shared capsule is latest-wins. */
internal class ShowerNoticeLane {
    private var serial = 0L
    private var live: Long? = null
    private var result: String? = null
    private var latestOwner = ""
    private var latestKey = ""
    private var latestEnd = Long.MIN_VALUE
    private val stages = object : LinkedHashMap<String, Boolean>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 256
    }

    fun publishLive(): Long = (++serial).also { live = it; result = null }
    val currentLiveToken: Long? get() = live
    fun ownsLive(token: Long?) = token != null && token == live
    fun ownsResult(token: String?) = token != null && token == result
    fun publishedResult(token: String) { result = token; live = null }
    fun clearLive(token: Long?) { if (ownsLive(token)) live = null }

    /** Disallow a late pending event from downgrading an already confirmed receipt. */
    fun acceptStage(key: String, ready: Boolean): Boolean {
        val previous = stages[key]
        if (previous == true || previous == ready) return false
        stages[key] = ready
        return true
    }

    fun canPromote(owner: String, key: String, end: Long, active: Boolean): Boolean {
        if (active) return false
        if (owner == latestOwner && key != latestKey &&
            (end < latestEnd || end == latestEnd && key < latestKey)) return false
        latestEnd = if (owner == latestOwner && key == latestKey) maxOf(end, latestEnd) else end
        latestOwner = owner
        latestKey = key
        return true
    }
}

internal fun shouldTickShowerChip(enabled: Boolean, timerIsRenderedBySystem: Boolean,
                                 usesStaticChip: Boolean, orders: Int, closingSoleOrder: Boolean): Boolean =
    enabled && !timerIsRenderedBySystem && usesStaticChip && orders == 1 && !closingSoleOrder
