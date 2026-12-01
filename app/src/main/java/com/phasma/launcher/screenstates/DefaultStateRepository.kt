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
    suspend fun ensureActive(initialName: String = PRINCIPAL_NAME): DefaultStateEntity = mutex.withLock {
        dao.getActiveOnce()?.let { return@withLock it }
        val state = newState(initialName)
        dao.insertAsOnlyActive(state)
        state.copy(isActive = true)
    }

    suspend fun create(name: String): String = mutex.withLock { insertNew(name) }

    /**
     * Creates [name] (inactive, at the end) and, in the same transaction, copies the apps pinned on
     * page [page] of Default State [sourceId] to the same cells of its page [page] (T-50).
     * Null (nothing created) if [sourceId] does not exist.
     */
    suspend fun createWithAppsOfPage(name: String, sourceId: String, page: Int): String? = mutex.withLock {
        if (dao.getById(sourceId) == null) return@withLock null
        val state = newState(name)
        dao.insertWithApps(state, sourceId to page)
        state.id
    }

    /** Makes [id] the only active one. False (nothing changed) if it does not exist. */
    suspend fun setActive(id: String): Boolean = mutex.withLock {
        if (dao.getById(id) == null) return@withLock false
        dao.setOnlyActive(id)
        true
    }

    /**
     * Deletes [id] and its pinned apps. Refused (false) for the only remaining Default State. If it was active, the first
     * remaining one (by `orderIndex`) becomes active.
     */
    suspend fun delete(id: String): Boolean = mutex.withLock {
        val state = dao.getById(id) ?: return@withLock false
        if (dao.count() <= 1) return@withLock false
        dao.deleteAndKeepOneActive(state)
        true
    }

    /** Copies [sourceId] under [newName], inactive, at the end. Null if the source does not exist. */
    suspend fun duplicate(sourceId: String, newName: String): String? = mutex.withLock {
        val source = dao.getById(sourceId) ?: return@withLock null
        val id = UUID.randomUUID().toString()
        dao.insert(source.copy(id = id, name = newName, isActive = false, orderIndex = dao.nextOrderIndex()))
        id
    }

    private suspend fun insertNew(name: String): String = newState(name).also { dao.insert(it) }.id

    private suspend fun newState(name: String) =
        DefaultStateEntity(id = UUID.randomUUID().toString(), name = name, isActive = false, orderIndex = dao.nextOrderIndex())

    companion object {
        /** Name of the first Default State, which also receives the apps pinned before schema v5 (Q-20). */
        const val PRINCIPAL_NAME = "Principal"
    }
}
