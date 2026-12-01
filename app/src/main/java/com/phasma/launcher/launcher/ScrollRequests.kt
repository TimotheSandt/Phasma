package com.phasma.launcher.launcher

import kotlinx.coroutines.flow.Flow

/**
 * Scrolls the pager for each axis index of [requests] (T-43): [toPager] converts it with the current
 * axis, [scroll] animates the pager.
 */
suspend fun collectScrollRequests(requests: Flow<Int>, toPager: (Int) -> Int, scroll: suspend (Int) -> Unit) {
    requests.collect { scroll(toPager(it)) }
}
