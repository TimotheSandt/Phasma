package com.phasma.launcher.launcher

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow

/**
 * Scrolls the pager for each axis index of [requests] (T-43): [toPager] converts it with the current
 * axis, [scroll] animates the pager. A drag cancels the animated scroll with a
 * [CancellationException]: the next requests are still followed. The collection itself stops only
 * when its own coroutine is cancelled (screen left).
 */
suspend fun collectScrollRequests(requests: Flow<Int>, toPager: (Int) -> Int, scroll: suspend (Int) -> Unit) {
    requests.collect { target ->
        try {
            scroll(toPager(target))
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive() // rethrows if the collector itself is cancelled
        }
    }
}
