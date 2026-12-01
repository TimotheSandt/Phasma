package com.phasma.launcher.aod

import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Lifecycle, ViewModel store and saved state of a ComposeView hosted by a DreamService (T-59): a
 * DreamService is not a ComponentActivity and provides none of them.
 *
 * [create] when the window is attached (CREATED), [start] when dreaming starts (RESUMED), [stop] when
 * it stops (CREATED: flows collected with `collectAsStateWithLifecycle` pause), [destroy] when the
 * window is detached (DESTROYED, ViewModels cleared). Calls out of order are ignored, never thrown.
 */
class DreamHostOwner internal constructor(
    registryFactory: (LifecycleOwner) -> LifecycleRegistry,
) : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    constructor() : this(::LifecycleRegistry)

    private val registry = registryFactory(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private var created = false

    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun create() {
        if (created) return
        created = true
        savedStateController.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    /** Owners of the view tree, read by Compose (`LocalLifecycleOwner`, `viewModel()`, `rememberSaveable`). */
    fun attachTo(view: View) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
    }

    fun start() {
        if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        if (registry.currentState.isAtLeast(Lifecycle.State.STARTED)) registry.currentState = Lifecycle.State.CREATED
    }

    fun destroy() {
        if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
