package com.hualala.linyu.utils

internal fun acceptPermissionResult(result: Map<String, Boolean>, required: List<String>, grantedNow: Boolean): Boolean =
    grantedNow && required.isNotEmpty() && required.all { result[it] == true }

internal enum class ScanStartOutcome { STARTED, ALREADY_RUNNING, UNAVAILABLE, DENIED }

/** Used on the main thread. A completion belonging to an earlier scan cannot end a new scan. */
internal class ScanAttemptGate {
    private var sequence = 0L
    private var active: Long? = null

    fun <T : Any> start(acquire: () -> T?, begin: (T, Long) -> Unit): ScanStartOutcome {
        if (active != null) return ScanStartOutcome.ALREADY_RUNNING
        val id = ++sequence
        return try {
            val handle = acquire() ?: return ScanStartOutcome.UNAVAILABLE
            active = id
            begin(handle, id)
            ScanStartOutcome.STARTED
        } catch (_: SecurityException) {
            end(id)
            ScanStartOutcome.DENIED
        } catch (_: IllegalStateException) {
            end(id)
            ScanStartOutcome.UNAVAILABLE
        }
    }

    fun owns(id: Long): Boolean = active == id
    fun end(id: Long): Boolean {
        if (active != id) return false
        active = null
        return true
    }
}
