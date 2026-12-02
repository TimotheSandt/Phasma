package com.phasma.launcher.aod

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DreamHostOwnerTest {

    private val owner = DreamHostOwner(LifecycleRegistry::createUnsafe)
    private val events = mutableListOf<Lifecycle.Event>()

    init {
        owner.lifecycle.addObserver(LifecycleEventObserver { _, event -> events += event })
    }

    private class Probe : ViewModel() {
        var cleared = false
        override fun onCleared() {
            cleared = true
        }
    }

    @Test
    fun `follows the dream - attached, dreaming, stopped, detached`() {
        owner.create()
        assertEquals(Lifecycle.State.CREATED, owner.lifecycle.currentState)
        owner.start()
        assertEquals(Lifecycle.State.RESUMED, owner.lifecycle.currentState)
        owner.stop()
        assertEquals(Lifecycle.State.CREATED, owner.lifecycle.currentState)
        owner.start()
        owner.destroy()
        assertEquals(Lifecycle.State.DESTROYED, owner.lifecycle.currentState)
        assertEquals(
            listOf(
                Lifecycle.Event.ON_CREATE, Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME,
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP,
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME,
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY,
            ),
            events,
        )
    }

    @Test
    fun `ViewModels live in the owner's store and are cleared when the window is detached`() {
        owner.create()
        owner.start()
        val probe = ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = Probe() as T
        })[Probe::class.java]
        owner.destroy()
        assertTrue(probe.cleared)
    }

    @Test
    fun `calls out of order are ignored`() {
        owner.start()
        owner.stop()
        owner.destroy()
        assertEquals(Lifecycle.State.INITIALIZED, owner.lifecycle.currentState)
        owner.create()
        owner.create()
        owner.stop()
        assertEquals(Lifecycle.State.CREATED, owner.lifecycle.currentState)
        owner.destroy()
        owner.start()
        owner.destroy()
        assertEquals(Lifecycle.State.DESTROYED, owner.lifecycle.currentState)
        assertEquals(listOf(Lifecycle.Event.ON_CREATE, Lifecycle.Event.ON_DESTROY), events)
    }
}
