package com.phasma.launcher.launcher

import com.phasma.launcher.screenstates.NavigationAxis
import com.phasma.launcher.screenstates.ScrollRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-43: the pager keeps following scroll requests, converted with the right axis. */
class ScrollRequestsTest {

    private val noLeft = NavigationAxis(emptyList(), 3)

    @Test
    fun `a scroll interrupted by a drag does not stop the following requests`() = runBlocking {
        val requests = MutableSharedFlow<ScrollRequest>(extraBufferCapacity = 4)
        val scrolled = mutableListOf<Int>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            collectScrollRequests(requests, MutableStateFlow(noLeft)) { page ->
                // The pager cancels an animated scroll when the user drags.
                if (scrolled.isEmpty()) { scrolled += -1; throw CancellationException("drag") }
                scrolled += page
            }
        }
        requests.emit(ScrollRequest(0, emptyList()))
        yield()
        requests.emit(ScrollRequest(1, emptyList()))
        yield()
        assertEquals(listOf(-1, 1), scrolled)
        assertTrue(job.isActive)
        job.cancel()
    }

    @Test
    fun `cancelling the collector still stops it`() = runBlocking {
        val requests = MutableSharedFlow<ScrollRequest>(extraBufferCapacity = 4)
        val job = launch(start = CoroutineStart.UNDISPATCHED) { collectScrollRequests(requests, MutableStateFlow(noLeft)) { } }
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
    }

    @Test
    fun `home after a reactivation waits for the axis without the reactivated page`() = runBlocking {
        val axes = MutableStateFlow(NavigationAxis(listOf("f1"), 1)) // still the old stack
        val requests = MutableSharedFlow<ScrollRequest>(extraBufferCapacity = 4)
        val scrolled = mutableListOf<Int>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { collectScrollRequests(requests, axes) { scrolled += it } }
        requests.emit(ScrollRequest(NavigationAxis.HOME, emptyList()))
        yield()
        assertEquals(emptyList<Int>(), scrolled) // on the old axis home would be pager 1 ("Toutes les apps" after)
        axes.value = NavigationAxis(emptyList(), 1)
        yield()
        assertEquals(listOf(0), scrolled)
        job.cancel()
    }
}
