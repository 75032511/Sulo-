package com.hualala.linyu.utils

import org.junit.Assert.*
import org.junit.Test

class ScanAttemptGateTest {
    @Test fun unavailableThenAvailableWithoutRecreatingScanner() {
        val gate = ScanAttemptGate()
        var available: Any? = null
        var runs = 0
        fun start() = gate.start({ available }) { _, _ -> runs++ }
        assertEquals(ScanStartOutcome.UNAVAILABLE, start())
        available = Any()
        assertEquals(ScanStartOutcome.STARTED, start())
        assertEquals(1, runs)
    }

    @Test fun repeatedTapDoesNotAcquireOrStartAgain() {
        val gate = ScanAttemptGate()
        var acquired = 0
        var started = 0
        fun start() = gate.start({ ++acquired }) { _, _ -> started++ }
        assertEquals(ScanStartOutcome.STARTED, start())
        assertEquals(ScanStartOutcome.ALREADY_RUNNING, start())
        assertEquals(1, acquired)
        assertEquals(1, started)
    }

    @Test fun staleOrRepeatedCallbacksCannotStopAnotherScan() {
        val gate = ScanAttemptGate()
        var old = 0L
        var next = 0L
        gate.start({ Unit }) { _, id -> old = id }
        assertTrue(gate.end(old))
        gate.start({ Unit }) { _, id -> next = id }
        assertFalse(gate.end(old))
        assertTrue(gate.owns(next))
        assertTrue(gate.end(next))
        assertFalse(gate.end(next))
    }

    @Test fun deniedOrUnavailableStartCanBeRetried() {
        val gate = ScanAttemptGate()
        assertEquals(ScanStartOutcome.DENIED, gate.start({ Unit }) { _, _ -> throw SecurityException() })
        assertEquals(ScanStartOutcome.UNAVAILABLE, gate.start({ Unit }) { _, _ -> throw IllegalStateException() })
        assertEquals(ScanStartOutcome.STARTED, gate.start({ Unit }) { _, _ -> })
    }

    @Test fun emptyPartialDeniedOrStalePermissionResultNeverOpensPage() {
        val need = listOf("scan", "connect")
        assertFalse(acceptPermissionResult(emptyMap(), need, true))
        assertFalse(acceptPermissionResult(mapOf("scan" to true), need, true))
        assertFalse(acceptPermissionResult(mapOf("scan" to true, "connect" to false), need, true))
        val ok = need.associateWith { true }
        assertFalse(acceptPermissionResult(ok, need, false))
        assertFalse(acceptPermissionResult(ok, emptyList(), true))
        assertTrue(acceptPermissionResult(ok, need, true))
    }
}
