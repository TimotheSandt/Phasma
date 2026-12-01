package com.phasma.launcher.widgets

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exclusion shared by every path that reads a page's free areas and then writes a widget there
 * (system add, JSON import, move / resize): without it two of them could check the same free
 * area before either writes, and the widgets would overlap (T-33). One process, one Room
 * database: an in-process mutex is enough.
 */
@Singleton
class WidgetPlacementLock @Inject constructor() {
    private val mutex = Mutex()

    suspend fun <T> withLock(block: suspend () -> T): T = mutex.withLock { block() }
}
