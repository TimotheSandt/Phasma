package com.phasma.launcher.launcher

import com.phasma.launcher.screenstates.NavigationAxis
import com.phasma.launcher.screenstates.ScrollRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** How long a request waits for the pager to show the left stack it was made for. */
internal const val AXIS_WAIT_MILLIS = 1_000L

/**
 * Scrolls the pager for each of [requests] (T-43). [axes] is the axis the pager shows: a request is
 * converted with the axis that has its left stack (waited for up to [AXIS_WAIT_MILLIS], then the
 * latest one), so "home" after "Réactiver" is not computed on the old stack. [scroll] animates the
 * pager to a pager index. A drag cancels the animated scroll with a [CancellationException]: the
 * next requests are still followed. The collection itself stops only when its own coroutine is
 * cancelled (screen left).
 */
suspend fun collectScrollRequests(
    requests: Flow<ScrollRequest>,
    axes: Flow<NavigationAxis>,
    scroll: suspend (Int) -> Unit,
) {
    requests.collect { request ->
        val axis = withTimeoutOrNull(AXIS_WAIT_MILLIS) { axes.first { it.suspendedIds == request.suspendedIds } }
            ?: axes.first()
        try {
            scroll(axis.pagerIndexOf(request.axisIndex))
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive() // rethrows if the collector itself is cancelled
        }
    }
}
