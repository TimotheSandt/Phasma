package com.phasma.launcher.launcher

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.screenstates.DefaultStateManager
import com.phasma.launcher.screenstates.DefaultStateRepository
import com.phasma.launcher.screenstates.FakeDefaultStateDao
import com.phasma.launcher.screenstates.FakeScreenStateDao
import com.phasma.launcher.screenstates.MutableClock
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.ScreenStateRepository
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.HomeGridSize
import com.phasma.launcher.widgets.WidgetPlacementLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant

/** T-42 / T-50: switching Default State changes the home apps, loses none, keeps the Screen States. */
class DefaultStateSwitchTest {

    private val stateDao = com.phasma.launcher.screenstates.FakeScreenStateDao()

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val homeDao = FakeHomeAppDao()
    private val defaultsDao = FakeDefaultStateDao(homeDao).also { d -> homeDao.stateExists = { it in d.rows.value } }
    private val defaults = DefaultStateRepository(defaultsDao)
    private val defaultManager = DefaultStateManager(defaults)
    private val settings by lazy {
        HomePageSettings(PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }, stateDao)
    }
    private val apps by lazy { HomeAppsRepository(homeDao, settings, unusedWidgetDao(), WidgetPlacementLock(), HomeGridSize { GridSize(4, 5) }, defaults) }
    private val screenDao = FakeScreenStateDao()
    private val screenStates = ScreenStateRepository(screenDao)
    private val screenManager = ScreenStateManager(screenStates, MutableClock(Instant.parse("2026-12-01T10:00:00Z")))

    @After
    fun tearDown() = scope.cancel()

    /** Widget DAO with no widget on any page (only `getWidgetsForPage` is used here). */
    private fun unusedWidgetDao(): WidgetDao =
        java.lang.reflect.Proxy.newProxyInstance(WidgetDao::class.java.classLoader, arrayOf(WidgetDao::class.java)) { _, method, _ ->
            require(method.name == "getWidgetsForPage") { "unexpected ${method.name}" }
            flowOf(emptyList<WidgetEntity>())
        } as WidgetDao

    private suspend fun shown() = apps.pinnedApps.first().map { it.packageName to it.page }.toSet()

    @Test
    fun `switching changes the home apps and switching back finds them all`() = runBlocking {
        defaultManager.initialize()
        val principal = defaultManager.activeDefaultState.value!!
        assertEquals("Principal", principal.name)
        apps.add(ComponentKey("maps", "maps.Main"), 0)
        apps.add(ComponentKey("mail", "mail.Main"), 1)

        val weekend = defaultManager.createDefaultState("Week-end")
        assertTrue(defaultManager.switchTo(weekend))
        assertEquals(emptySet<Pair<String, Int>>(), shown())
        apps.add(ComponentKey("game", "game.Main"), 0) // same cell as maps, other Default State

        assertTrue(defaultManager.switchTo(principal.id))
        assertEquals(setOf("maps" to 0, "mail" to 1), shown())
        assertTrue(defaultManager.switchTo(weekend))
        assertEquals(setOf("game" to 0), shown())
        assertEquals(3, homeDao.rows.size)
        assertFalse(defaultManager.switchTo("nope"))
        assertEquals(weekend, defaultManager.activeDefaultState.value?.id)
    }

    @Test
    fun `a new Default State can start with a copy of the current page`() = runBlocking {
        defaultManager.initialize()
        val principal = defaultManager.activeDefaultState.value!!.id
        apps.add(ComponentKey("maps", "maps.Main"), 1)
        apps.add(ComponentKey("mail", "mail.Main"), 0)

        val copy = defaultManager.createDefaultStateCopyingPage("Travail", page = 1)!!
        defaultManager.switchTo(copy)

        assertEquals(setOf("maps" to 1), shown())
        // The copy is independent: removing it there keeps the original.
        apps.remove(apps.pinnedApps.first().single().id)
        defaultManager.switchTo(principal)
        assertEquals(setOf("maps" to 1, "mail" to 0), shown())
    }

    @Test
    fun `switching keeps the active Screen State and the suspended stack`() = runBlocking {
        defaultManager.initialize()
        screenStates.save(ScreenState(id = "f1", name = "F1"))
        screenStates.save(ScreenState(id = "bourse", name = "Bourse"))
        screenManager.activate("f1")
        screenManager.suspendActive()
        screenManager.activate("bourse")
        val before = screenManager.engineState.value

        val other = defaultManager.createDefaultState("Autre")
        defaultManager.switchTo(other)

        assertEquals(before, screenManager.engineState.value)
        assertEquals("bourse", screenManager.activeState.value?.id)
        assertEquals(listOf("f1"), screenStates.loadSuspendedStack().map { it.stateId })
    }

    @Test
    fun `deleting a Default State removes only its apps`() = runBlocking {
        defaultManager.initialize()
        val principal = defaultManager.activeDefaultState.value!!.id
        apps.add(ComponentKey("maps", "maps.Main"), 0)
        val other = defaultManager.createDefaultStateCopyingPage("Autre", 0)!!
        defaultManager.deleteDefaultState(other)
        assertEquals(listOf(principal), homeDao.rows.map { it.defaultStateId })
    }

    @Test
    fun `an app added while its Default State is deleted never stays orphaned`() = runBlocking {
        defaultManager.initialize()
        val principal = defaultManager.activeDefaultState.value!!.id
        val other = defaultManager.createDefaultState("Autre")
        // Principal is deleted between the read of the active id and the insert.
        var once = true
        homeDao.beforeInsert = { if (once) { once = false; defaultManager.deleteDefaultState(principal) } }

        apps.add(ComponentKey("maps", "maps.Main"), 0)

        val states = defaultsDao.rows.value.keys
        assertTrue("orphan app: ${homeDao.rows}", homeDao.rows.all { it.defaultStateId in states })
        assertEquals(listOf(other), homeDao.rows.map { it.defaultStateId })
    }

    @Test
    fun `reducing the page count moves the apps of every Default State`() = runBlocking {
        defaultManager.initialize()
        apps.add(ComponentKey("maps", "maps.Main"), 2)
        val other = defaultManager.createDefaultState("Autre")
        defaultManager.switchTo(other)
        apps.add(ComponentKey("mail", "mail.Main"), 2)

        assertTrue(apps.setPageCount(2) is PageCountPlan.Apply)

        assertEquals(listOf(1, 1), homeDao.rows.map { it.page })
    }
}
