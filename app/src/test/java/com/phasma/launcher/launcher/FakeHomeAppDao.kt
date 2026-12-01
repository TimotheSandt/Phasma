package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.dao.HomeAppDao
import com.phasma.launcher.core.data.entity.HomeAppEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.yield

/**
 * In-memory [HomeAppDao] with the table's unique cell index (per Default State, schema v5).
 * Suspends between read and write like Room. Shared with `FakeDefaultStateDao` (copy, delete).
 */
class FakeHomeAppDao : HomeAppDao {
    val rows = mutableListOf<HomeAppEntity>()
    private val flow = MutableStateFlow<List<HomeAppEntity>>(emptyList())
    private var nextId = 1L

    /** Runs at the start of each insert: lets a test change the database just before it. */
    var beforeInsert: suspend () -> Unit = {}

    private fun sameCell(a: HomeAppEntity, b: HomeAppEntity) =
        a.defaultStateId == b.defaultStateId && a.page == b.page && a.cellX == b.cellX && a.cellY == b.cellY

    override fun observeFor(defaultStateId: String): Flow<List<HomeAppEntity>> =
        flow.map { all -> all.filter { it.defaultStateId == defaultStateId } }
    override suspend fun getFor(defaultStateId: String): List<HomeAppEntity> =
        synchronized(rows) { rows.filter { it.defaultStateId == defaultStateId } }.also { yield() }
    override suspend fun getAll(): List<HomeAppEntity> = synchronized(rows) { rows.toList() }.also { yield() }
    override suspend fun insert(app: HomeAppEntity): Long {
        beforeInsert()
        return insertNow(app)
    }

    /** Whether a Default State exists (set by tests that also use a `FakeDefaultStateDao`). */
    var stateExists: (String) -> Boolean = { true }

    override suspend fun countDefaultState(defaultStateId: String): Int = if (stateExists(defaultStateId)) 1 else 0

    /** One transaction in Room: here the hook runs first, then check and insert together. */
    override suspend fun insertIfDefaultStateExists(app: HomeAppEntity): Long? {
        beforeInsert()
        return synchronized(rows) { if (stateExists(app.defaultStateId)) insertNow(app) else null }
    }

    private fun insertNow(app: HomeAppEntity): Long = synchronized(rows) {
        check(rows.none { sameCell(it, app) }) { "UNIQUE constraint failed" }
        val id = nextId++
        rows += app.copy(id = id)
        publish()
        id
    }
    override suspend fun update(app: HomeAppEntity) = synchronized(rows) {
        check(rows.none { it.id != app.id && sameCell(it, app) }) { "UNIQUE constraint failed" }
        rows.replaceAll { if (it.id == app.id) app else it }
        publish()
    }
    override suspend fun deleteById(id: Long) = synchronized(rows) { rows.removeAll { it.id == id }; publish() }
    override suspend fun deleteByIds(ids: List<Long>) = synchronized(rows) { rows.removeAll { it.id in ids }; publish() }

    /** `DefaultStateDao.copyHomeAppsOfPage`. */
    fun copyPage(sourceId: String, page: Int, targetId: String) = synchronized(rows) {
        rows.filter { it.defaultStateId == sourceId && it.page == page }.toList().forEach { app ->
            rows += app.copy(id = nextId++, defaultStateId = targetId)
        }
        publish()
    }

    /** `DefaultStateDao.deleteHomeAppsOf`. */
    fun deleteOf(defaultStateId: String) = synchronized(rows) { rows.removeAll { it.defaultStateId == defaultStateId }; publish() }

    private fun publish() { flow.value = rows.toList() }
}
