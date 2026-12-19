package com.hualala.linyu.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withTimeoutOrNull

/** In-process, one-shot transfer. No replay: never execute an expired control request. */
internal class BleStopHandoff<T>(private val acknowledgementMs: Long = 1_200L) {
    private val pending = MutableSharedFlow<Request<T>>(extraBufferCapacity = 4)
    val requests = pending.asSharedFlow()

    internal class Request<T>(val target: T) {
        private val accepted = CompletableDeferred<Unit>()
        fun tryAccept(): Boolean = accepted.complete(Unit)
        suspend fun awaitAcceptance() = accepted.await()
        fun expire() = accepted.cancel()
        val wasAccepted: Boolean get() = accepted.isCompleted && !accepted.isCancelled
    }

    suspend fun submit(target: T): Boolean {
        if (pending.subscriptionCount.value == 0) return false
        val request = Request(target)
        try {
            if (!pending.tryEmit(request)) return false
            withTimeoutOrNull(acknowledgementMs) { request.awaitAcceptance() }
        } finally {
            request.expire()
        }
        return request.wasAccepted
    }
}
