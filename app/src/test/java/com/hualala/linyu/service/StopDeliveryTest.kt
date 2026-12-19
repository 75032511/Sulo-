package com.hualala.linyu.service

import org.junit.Assert.assertEquals
import org.junit.Test

class StopDeliveryTest {
    @Test fun refusedStartReportsOnceAndDoesNotSendAgain() {
        var starts = 0
        var reports = 0
        dispatchStopOnce(true, { starts++; throw IllegalStateException("foreground start denied") }) { reports++ }
        assertEquals(1, starts)
        assertEquals(1, reports)
    }

    @Test fun nullServiceAlsoSignalsUndelivered() {
        var reports = 0
        dispatchStopOnce(true, { false }) { reports++ }
        assertEquals(1, reports)
    }

    @Test fun invalidOriginalTargetNeverStartsAService() {
        var starts = 0
        var reports = 0
        dispatchStopOnce(false, { starts++; true }) { reports++ }
        assertEquals(0, starts)
        assertEquals(1, reports)
    }

    @Test fun systemAcceptingTheRequestDoesNotShowAFailureOrReportValveSuccess() {
        var starts = 0
        var reports = 0
        dispatchStopOnce(true, { starts++; true }) { reports++ }
        assertEquals(1, starts)
        assertEquals(0, reports)
    }
}
