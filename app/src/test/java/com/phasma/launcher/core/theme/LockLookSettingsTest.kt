package com.phasma.launcher.core.theme

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T-128 (review #148): the lock screen's look saved in DataStore and read back. */
class LockLookSettingsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings by lazy {
        LockLookSettings(PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") })
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `nothing saved reads as the lock screen as it was`() = runBlocking {
        assertEquals(LockLook.DEFAULT, settings.lockLook.first())
    }

    @Test
    fun `a change is saved and read back, veil bounded`() = runBlocking {
        settings.updateLockLook { it.copy(veilPercent = 95, clockSize = LockClockSize.LARGE, showPills = false) }
        assertEquals(
            LockLook(veilPercent = LockLook.MAX_VEIL, clockSize = LockClockSize.LARGE, showPills = false),
            settings.lockLook.first(),
        )
    }

    @Test
    fun `two quick changes of two settings both stay`() = runBlocking {
        listOf(
            async { settings.updateLockLook { it.copy(showDate = false) } },
            async { settings.updateLockLook { it.copy(showHint = false) } },
        ).awaitAll()
        val look = settings.lockLook.first()
        assertEquals(false, look.showDate)
        assertEquals(false, look.showHint)
    }
}
