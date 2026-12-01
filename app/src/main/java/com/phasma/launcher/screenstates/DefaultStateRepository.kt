package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.dao.DefaultStateDao
import com.phasma.launcher.core.data.entity.DefaultStateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room persistence of Default States and of which one is active (T-51).
 * Writes are serialised so `orderIndex` and "exactly one active" stay consistent.
 */
@Singleton
class DefaultStateRepository @Inject constructor(
    private val dao: DefaultStateDao,
) {
    private val mutex = Mutex()

    fun observeAll(): Flow<List<DefaultStateEntity>> = dao.getAll()

    fun observeActive(): Flow<DefaultStateEntity?> = dao.getActive()

    suspend fun get(id: String): DefaultStateEntity? = dao.getById(id)

    suspend fun getActive(): DefaultStateEntity? = dao.getActiveOnce()

    /** Returns the active Default State, creating and activating [initialName] if there is none. */
    suspend fun ensureActive(initialName: String = "Default"): DefaultStateEntity = mutex.withLock {
        dao.getActiveOnce()?.let { return@withLock it }
        val id = insertNew(initialName)
        dao.setOnlyActive(id)
        requireNotNull(dao.getById(id))
    }

    suspend fun create(name: String): String = mutex.withLock { insertNew(name) }

    /** Makes [id] the only active one. False (nothing changed) if it does not exist. */
    suspend fun setActive(id: String): Boolean = mutex.withLock {
        if (dao.getById(id) == null) return@withLock false
        dao.setOnlyActive(id)
        true
    }

    /**
     * Deletes [id]. Refused (false) for the only remaining Default State. If it was active, the first
     * remaining one (by `orderIndex`) becomes active.
     */
    suspend fun delete(id: String): Boolean = mutex.withLock {
        val state = dao.getById(id) ?: return@withLock false
        if (dao.count() <= 1) return@withLock false
        dao.delete(state)
        if (state.isActive) dao.getAllOnceOrdered().firstOrNull()?.let { dao.setOnlyActive(it.id) }
        true
    }

    /** Copies [sourceId] under [newName], inactive, at the end. Null if the source does not exist. */
    suspend fun duplicate(sourceId: String, newName: String): String? = mutex.withLock {
        val source = dao.getById(sourceId) ?: return@withLock null
        val id = UUID.randomUUID().toString()
        dao.insert(source.copy(id = id, name = newName, isActive = false, orderIndex = dao.nextOrderIndex()))
        id
    }

    private suspend fun insertNew(name: String): String {
        val id = UUID.randomUUID().toString()
        dao.insert(DefaultStateEntity(id = id, name = name, isActive = false, orderIndex = dao.nextOrderIndex()))
        return id
    }
}
