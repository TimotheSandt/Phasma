package com.phasma.launcher.screenstates

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phasma.launcher.core.data.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * Screen States on the real SQLite of a device (T-66): the JVM tests use an in-memory fake DAO
 * (`FakeScreenStateDao`); here the Room queries, the `@Transaction` methods and the column types
 * of `screen_states` / `suspended_states` are the ones the app runs. Any emulator works.
 */
@RunWith(AndroidJUnit4::class)
class ScreenStatesInstrumentedTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: ScreenStateRepository
    private val clock = Clock.fixed(Instant.ofEpochMilli(1_000), ZoneOffset.UTC)

    private val f1 = ScreenState(
        id = "f1",
        name = "F1",
        trigger = StateTrigger.Api(ApiCondition("w", "status", "eq", "on")),
        priority = 2,
        widgetIds = listOf("w"),
    )
    private val bourse = ScreenState("bourse", "Bourse")

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = ScreenStateRepository(database.screenStateDao())
        runBlocking {
            repository.save(f1)
            repository.save(bourse)
        }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun configurationRoundTripsThroughSqlite() = runBlocking {
        assertEquals(f1, repository.get("f1"))
        // Highest priority first.
        assertEquals(listOf("f1", "bourse"), repository.observeAll().first().map { it.id })
    }

    @Test
    fun suspendedStackSurvivesARestart() = runBlocking {
        val manager = ScreenStateManager(repository, clock)
        assertTrue(manager.activate("f1") is TransitionResult.Applied)
        assertTrue(manager.suspendActive() is TransitionResult.Applied)
        assertTrue(manager.activate("bourse") is TransitionResult.Applied)
        assertTrue(manager.suspendActive() is TransitionResult.Applied)

        // "Reboot": a new manager on the same database.
        val restarted = ScreenStateManager(repository, clock)
        restarted.initialize()
        assertEquals(listOf("f1", "bourse"), restarted.engineState.value.suspended.map { it.stateId })
        assertNull(restarted.activeState.value)
    }

    @Test
    fun navigationReactivatesAndDismissesThroughRoom() = runBlocking {
        val manager = ScreenStateManager(repository, clock)
        val engine = NavigationEngine(manager, repository)
        manager.activate("f1")
        engine.suspendActive()
        manager.activate("bourse")

        assertTrue(engine.reactivate("f1") is TransitionResult.Applied)
        assertEquals("f1", manager.activeState.value?.id)
        assertEquals(listOf("bourse"), repository.loadSuspendedStack().map { it.stateId })

        assertTrue(engine.dismiss("bourse") is TransitionResult.Applied)
        assertTrue(repository.loadSuspendedStack().isEmpty())
    }

    @Test
    fun pendingBadgeAndDeletionArePersisted() = runBlocking {
        val manager = ScreenStateManager(repository, clock)
        manager.activate("f1")
        manager.suspendActive()

        repository.setBadgePending("f1", true)
        assertEquals(setOf("f1"), repository.loadPendingBadges())

        // Deleting a state also removes its left page (one transaction).
        repository.delete("f1")
        assertNull(repository.get("f1"))
        assertTrue(repository.loadSuspendedStack().isEmpty())
    }
}
