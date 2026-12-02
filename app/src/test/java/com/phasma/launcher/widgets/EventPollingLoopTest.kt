package com.phasma.launcher.widgets

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Partial WakeLocks counted in memory (T-58). */
class CountingWakeLocks : PollingWakeLockFactory {
    inner class Lock(val tag: String) : PollingWakeLock {
        var held = false
        var acquires = 0
        var releases = 0
        var lastTimeout = 0L
        override fun acquire(timeoutMillis: Long) {
            held = true
            acquires++
            lastTimeout = timeoutMillis
        }
        override fun release() {
            held = false
            releases++
        }
    }

    val created = mutableListOf<Lock>()
    val anyHeld: Boolean get() = created.any { it.held }

    override fun create(tag: String): PollingWakeLock = Lock(tag).also { created += it }
}

@OptIn(ExperimentalCoroutinesApi::class)
class EventPollingLoopTest {

    private val wakeLocks = CountingWakeLocks()
    private val refreshed = mutableListOf<Pair<String, Long>>()

    private fun loop(timeSource: () -> Long, failing: Set<String> = emptySet()) =
        EventPollingLoop(wakeLocks) { id ->
            refreshed += id to timeSource()
            if (id in failing) error("boom")
        }.apply {
            warn = { _, _ -> }
            debug = {}
        }

    @Test
    fun `refreshes at once then every interval, and releases the wake lock when cancelled`() = runTest {
        val job = launch { loop({ testScheduler.currentTime }).run(listOf(EventPollingTarget("w", 5))) }
        runCurrent()
        assertEquals(listOf("w" to 0L), refreshed)
        assertTrue(wakeLocks.anyHeld)

        advanceTimeBy(15_001)
        assertEquals(listOf(0L, 5_000L, 10_000L, 15_000L), refreshed.map { it.second })

        job.cancel()
        runCurrent()
        assertFalse(wakeLocks.anyHeld)
        assertEquals(1, wakeLocks.created.single().releases)

        advanceTimeBy(60_000)
        assertEquals(4, refreshed.size)
    }

    @Test
    fun `wake lock is held with a bounded timeout, re-acquired every round`() = runTest {
        val job = launch { loop({ testScheduler.currentTime }).run(listOf(EventPollingTarget("w", 10))) }
        advanceTimeBy(20_001)
        val lock = wakeLocks.created.single()
        assertEquals(3, lock.acquires)
        assertEquals(10_000L + EventPollingLoop.REFRESH_MARGIN_MILLIS, lock.lastTimeout)
        job.cancel()
    }

    @Test
    fun `each widget follows its own interval`() = runTest {
        val job = launch {
            loop({ testScheduler.currentTime }).run(listOf(EventPollingTarget("fast", 1), EventPollingTarget("slow", 60)))
        }
        advanceTimeBy(60_001)
        assertEquals(61, refreshed.count { it.first == "fast" })
        assertEquals(2, refreshed.count { it.first == "slow" })
        assertEquals(2, wakeLocks.created.size)
        job.cancel()
        runCurrent()
        assertFalse(wakeLocks.anyHeld)
    }

    @Test
    fun `a failing refresh does not stop the loop`() = runTest {
        val job = launch { loop({ testScheduler.currentTime }, failing = setOf("w")).run(listOf(EventPollingTarget("w", 5))) }
        advanceTimeBy(10_001)
        assertEquals(3, refreshed.size)
        job.cancel()
        runCurrent()
        assertFalse(wakeLocks.anyHeld)
    }

    @Test
    fun `a wake lock that cannot be created or acquired stops no loop`() = runTest {
        val failing = PollingWakeLockFactory { tag ->
            when {
                tag.endsWith("nocreate") -> error("power service down")
                tag.endsWith("noacquire") -> object : PollingWakeLock {
                    override fun acquire(timeoutMillis: Long) = error("acquire refused")
                    override fun release() = error("release refused")
                }
                else -> wakeLocks.create(tag)
            }
        }
        val warnings = mutableListOf<String>()
        val loop = EventPollingLoop(failing) { id -> refreshed += id to testScheduler.currentTime }.apply {
            warn = { message, _ -> warnings += message }
            debug = {}
        }
        val job = launch {
            loop.run(listOf(EventPollingTarget("ok", 5), EventPollingTarget("nocreate", 5), EventPollingTarget("noacquire", 5)))
        }
        advanceTimeBy(10_001)
        assertTrue(job.isActive)
        assertEquals(3, refreshed.count { it.first == "ok" })
        assertEquals(3, refreshed.count { it.first == "nocreate" })
        assertEquals(3, refreshed.count { it.first == "noacquire" })
        assertTrue(warnings.isNotEmpty())
        job.cancel()
        runCurrent()
        assertFalse(wakeLocks.anyHeld)
    }

    @Test
    fun `no target returns at once without any wake lock`() = runTest {
        loop({ testScheduler.currentTime }).run(emptyList())
        assertTrue(wakeLocks.created.isEmpty())
    }
}
