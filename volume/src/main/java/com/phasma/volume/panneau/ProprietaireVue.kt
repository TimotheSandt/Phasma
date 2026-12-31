package com.phasma.volume.panneau

import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** Cycle de vie minimal pour afficher du Compose dans une fenêtre posée par un service. */
internal class ProprietaireVue : SavedStateRegistryOwner {
    private val cycle = LifecycleRegistry(this)
    private val sauvegarde = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = cycle
    override val savedStateRegistry: SavedStateRegistry get() = sauvegarde.savedStateRegistry

    fun attacher(vue: View) {
        vue.setViewTreeLifecycleOwner(this)
        vue.setViewTreeSavedStateRegistryOwner(this)
        sauvegarde.performRestore(null)
        cycle.currentState = Lifecycle.State.RESUMED
    }

    fun detruire() {
        cycle.currentState = Lifecycle.State.DESTROYED
    }
}
