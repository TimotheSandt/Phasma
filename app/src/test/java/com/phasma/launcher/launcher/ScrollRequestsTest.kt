package com.phasma.launcher.launcher

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-43: the pager keeps following scroll requests. */
class ScrollRequestsTest {

    @Test
    fun `a scroll interrupted by a drag does not stop the following requests`() = runBlocking {
        val requests = MutableSharedFlow<Int>(extraBufferCapacity = 4)
        val scrolled = mutableListOf<Int>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            collectScrollRequests(requests, { it + 10 }) { page ->
                // The pager cancels an animated scroll when the user drags.
                if (scrolled.isEmpty() && page == 10) { scrolled += -1; throw CancellationException("drag") }
                scrolled += page
            }
        }
        requests.emit(0)
        yield()
        requests.emit(1)
        yield()
        assertEquals(listOf(-1, 11), scrolled)
        assertTrue(job.isActive)
        job.cancel()
    }

    @Test
    fun `cancelling the collector still stops it`() = runBlocking {
        val requests = MutableSharedFlow<Int>(extraBufferCapacity = 4)
        val job = launch(start = CoroutineStart.UNDISPATCHED) { collectScrollRequests(requests, { it }) { } }
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
    }
}
