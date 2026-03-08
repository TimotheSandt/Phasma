package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.dao.DefaultStateDao
import com.phasma.launcher.core.data.entity.DefaultStateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Singleton managing Default States.
 *
 * A Default State is a complete, independent interface configuration
 * serving as the base when no Screen State is active.
 * Users can switch between Default States manually (long-press page indicator).
 *
 * Active Screen States and the suspended left-page stack are preserved
 * across Default State changes.
 */
@Singleton
class DefaultStateManager @Inject constructor(
    private val defaultStateDao: DefaultStateDao,
) {

    private val _activeDefaultState = MutableStateFlow<DefaultStateEntity?>(null)
    val activeDefaultState: StateFlow<DefaultStateEntity?> = _activeDefaultState.asStateFlow()

    val allDefaultStates: Flow<List<DefaultStateEntity>> = defaultStateDao.getAll()

    /**
     * Initialize: load the active Default State from Room.
     * If none exists, create a default one.
     */
    suspend fun initialize() {
        val active = defaultStateDao.getActive().first()
        if (active != null) {
            _activeDefaultState.value = active
        } else {
            val initial = createDefaultState("Default")
            switchTo(initial)
        }
    }

    /**
     * Switch to a different Default State.
     * Active Screen States and suspended stack are preserved.
     */
    suspend fun switchTo(stateId: String) {
        defaultStateDao.deactivateAll()
        defaultStateDao.activate(stateId)
        _activeDefaultState.value = defaultStateDao.getById(stateId)
        // TODO: Notify NavigationEngine.applyDefaultState(stateId)
        // TODO: Notify GlobalPageRegistry.update(stateId)
    }

    /**
     * Create a new Default State.
     */
    suspend fun createDefaultState(name: String): String {
        val id = UUID.randomUUID().toString()
        val count = defaultStateDao.count()
        defaultStateDao.insert(
            DefaultStateEntity(
                id = id,
                name = name,
                isActive = false,
                orderIndex = count,
            )
        )
        return id
    }

    /**
     * Delete a Default State.
     * Cannot delete if it's the only one remaining.
     */
    suspend fun deleteDefaultState(stateId: String) {
        val count = defaultStateDao.count()
        require(count > 1) { "Cannot delete the only remaining Default State" }
        val state = defaultStateDao.getById(stateId) ?: return
        defaultStateDao.delete(state)
    }

    /**
     * Duplicate a Default State with a new name.
     */
    suspend fun duplicateDefaultState(sourceId: String, newName: String): String {
        val source = defaultStateDao.getById(sourceId) ?: throw IllegalArgumentException("Source not found")
        val newId = UUID.randomUUID().toString()
        val count = defaultStateDao.count()
        defaultStateDao.insert(
            source.copy(
                id = newId,
                name = newName,
                isActive = false,
                orderIndex = count,
            )
        )
        return newId
    }
}
