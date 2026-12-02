package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.entity.DefaultStateEntity
import com.phasma.launcher.widgets.WidgetPlacementLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Singleton managing Default States, on top of [DefaultStateRepository].
 *
 * A Default State is a complete, independent interface configuration
 * serving as the base when no Screen State is active.
 * Users can switch between Default States manually (long-press page indicator).
 *
 * Active Screen States and the suspended left-page stack are preserved
 * across Default State changes: this class never touches [ScreenStateManager].
 */
@Singleton
class DefaultStateManager @Inject constructor(
    private val repository: DefaultStateRepository,
    /** Held by `HomeAppsRepository` while it lays out pages (count, deletion): a page copy waits for it. */
    private val placementLock: WidgetPlacementLock = WidgetPlacementLock(),
) {

    /** Each operation (write, read, publication) runs whole: the published state matches the database. */
    private val mutex = Mutex()

    private val _activeDefaultState = MutableStateFlow<DefaultStateEntity?>(null)
    val activeDefaultState: StateFlow<DefaultStateEntity?> = _activeDefaultState.asStateFlow()

    val allDefaultStates: Flow<List<DefaultStateEntity>> = repository.observeAll()

    /**
     * Initialize: load the active Default State from Room.
     * If none exists, create a default one.
     */
    suspend fun initialize() = mutex.withLock {
        _activeDefaultState.value = repository.ensureActive(DefaultStateRepository.PRINCIPAL_NAME)
    }

    /**
     * Switch to a different Default State. Unknown id: nothing changes (false).
     * The right pages change with it: the home apps are read for the active Default State
     * (`HomeAppsRepository.pinnedApps`, schema v5). Active Screen States and the suspended stack
     * are preserved: this class never touches [ScreenStateManager].
     */
    suspend fun switchTo(stateId: String): Boolean = mutex.withLock {
        val switched = repository.setActive(stateId)
        if (switched) _activeDefaultState.value = repository.get(stateId)
        // Navigation lot: NavigationEngine.applyDefaultState(stateId) and GlobalPageRegistry.update(stateId) (docs/GAPS.md).
        switched
    }

    /**
     * Create a new Default State.
     */
    suspend fun createDefaultState(name: String): String = repository.create(name)

    /**
     * Create a new Default State whose page [page] starts with a copy of the apps of page [page]
     * of the active Default State (T-50). Null if there is no active Default State.
     *
     * Under [WidgetPlacementLock] (taken before the repository's lock, the order `HomeAppsRepository`
     * uses): a page count reduction that read the apps before the copy cannot leave it on a removed page.
     */
    suspend fun createDefaultStateCopyingPage(name: String, page: Int): String? = mutex.withLock {
        placementLock.withLock {
            val active = repository.getActive() ?: return@withLock null
            repository.createWithAppsOfPage(name, active.id, page)
        }
    }

    /**
     * Delete a Default State. Unknown id: nothing happens.
     * Cannot delete if it's the only one remaining. If it was active, the first remaining one becomes active.
     */
    suspend fun deleteDefaultState(stateId: String) = mutex.withLock {
        if (repository.get(stateId) == null) return@withLock
        require(repository.delete(stateId)) { "Cannot delete the only remaining Default State" }
        _activeDefaultState.value = repository.getActive()
    }

    /**
     * Duplicate a Default State with a new name.
     */
    suspend fun duplicateDefaultState(sourceId: String, newName: String): String =
        repository.duplicate(sourceId, newName) ?: throw IllegalArgumentException("Source not found")
}
