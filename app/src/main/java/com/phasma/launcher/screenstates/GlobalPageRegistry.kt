package com.phasma.launcher.screenstates

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Registry of global pages for the active Default State.
 * Global pages (app drawer, contacts, etc.) are accessible
 * from any position via swipe up in the top 80% zone.
 */
@Singleton
class GlobalPageRegistry @Inject constructor() {

    private var currentGlobalPageIds: List<String> = emptyList()

    /**
     * Update global pages when switching Default State.
     */
    fun update(defaultStateId: String) {
        // TODO: Load global page IDs from the Default State configuration
    }

    fun getGlobalPageIds(): List<String> = currentGlobalPageIds
}
