package com.phasma.launcher.widgets.sdk

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class SdkAllowlistWatchTest {

    private val keyA = "A".repeat(64)
    private val keyB = "B".repeat(64)

    @Test
    fun `every change is a signal, repeated values are not`() = runBlocking {
        val signals = flow { emit(setOf(keyA)); emit(setOf(keyA)); emit(setOf(keyB)) }
            .recheckSignals().toList()
        assertEquals(2, signals.size)
    }

    @Test
    fun `a read error is a signal and the watch goes on`() = runBlocking {
        var subscriptions = 0
        val errors = mutableListOf<Throwable>()
        val source = flow {
            subscriptions++
            if (subscriptions == 1) {
                emit(setOf(keyA))
                throw IOException("disk")
            }
            emit(emptySet<String>()) // revocation after the error
        }
        // Signals: first value, the error (fail closed: re-check), the revocation.
        val signals = withTimeout(5_000) {
            source.recheckSignals(retryDelayMs = 1, onError = { errors += it }).take(3).toList()
        }
        assertEquals(3, signals.size)
        assertEquals(1, errors.size)
        assertEquals(2, subscriptions)
    }
}
