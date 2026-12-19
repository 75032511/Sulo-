package com.hualala.linyu.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

class BleStopHandoffTest {
    @Test fun noConsumerDoesNotAcceptOrReplay() = runBlocking {
        val handoff = BleStopHandoff<String>(50)
        assertFalse(handoff.submit("old"))
        assertNull(withTimeoutOrNull(35) { handoff.requests.first() })
    }

    @Test fun onlyOneConsumerCanAcceptTheExactRequest() = runBlocking {
        val handoff = BleStopHandoff<String>()
        val one = CompletableDeferred<Pair<String, Boolean>>()
        val two = CompletableDeferred<Pair<String, Boolean>>()
        val a = launch(start = CoroutineStart.UNDISPATCHED) {
            handoff.requests.first().let { one.complete(it.target to it.tryAccept()) }
        }
        val b = launch(start = CoroutineStart.UNDISPATCHED) {
            handoff.requests.first().let { two.complete(it.target to it.tryAccept()) }
        }
        assertTrue(handoff.submit("order-A"))
        val results = listOf(one.await(), two.await())
        assertEquals(listOf("order-A", "order-A"), results.map { it.first })
        assertEquals(1, results.count { it.second })
        a.join()
        b.join()
    }

    @Test fun expiredRequestCannotBeExecutedByLateConsumer() = runBlocking {
        val handoff = BleStopHandoff<String>(50)
        val received = CompletableDeferred<BleStopHandoff.Request<String>>()
        val listener = launch(start = CoroutineStart.UNDISPATCHED) {
            handoff.requests.first().let { received.complete(it) }
        }
        assertFalse(handoff.submit("order-A"))
        assertFalse(received.await().tryAccept())
        listener.join()
    }

    @Test fun cancelledRequestCannotBeExecutedByLateConsumer() = runBlocking {
        val handoff = BleStopHandoff<String>(1_000)
        val received = CompletableDeferred<BleStopHandoff.Request<String>>()
        val listener = launch(start = CoroutineStart.UNDISPATCHED) {
            handoff.requests.first().let { received.complete(it) }
        }
        val sender = launch { handoff.submit("order-A") }
        val request = received.await()
        sender.cancelAndJoin()
        assertFalse(request.tryAccept())
        listener.join()
    }
}
