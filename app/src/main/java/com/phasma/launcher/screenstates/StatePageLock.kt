package com.phasma.launcher.screenstates

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One lock for every read-then-write of a Screen State row (T-81): the editor's save
 * ([ScreenStateRepository.save]) and the page store ([StatePageStore]) each read the stored
 * layout before writing the whole row, so they must not interleave (a page given in between
 * would be lost, or an edit overwritten by an older copy).
 */
@Singleton
class StatePageLock @Inject constructor() {
    internal val mutex = Mutex()

    suspend fun <T> withLock(block: suspend () -> T): T = mutex.withLock { block() }
}
