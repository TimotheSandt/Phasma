package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.dao.HomeAppDao
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.yield

/**
 * In-memory [HomeAppDao] with the table's unique cell index (per Default State, schema v6).
 * Suspends between read and write like Room. Shared with `FakeDefaultStateDao` (copy, delete).
 * [widgetRows] is the `widgets` table that [deletePage] renumbers (R-26), when a test has one.
 */
class FakeHomeAppDao(private val widgetRows: MutableList<WidgetEntity>? = null) : HomeAppDao {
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
        val id = if (app.id != 0L) app.id else nextId++ // Room keeps a given id
        check(rows.none { it.id == id }) { "PRIMARY KEY constraint failed" }
        nextId = maxOf(nextId, id + 1)
        rows += app.copy(id = id)
        publish()
        id
    }
    override suspend fun update(app: HomeAppEntity) = synchronized(rows) {
        check(rows.none { it.id != app.id && sameCell(it, app) }) { "UNIQUE constraint failed" }
        rows.replaceAll { if (it.id == app.id) app else it }
        publish()
    }
    var failWidgetWrites = false
    override suspend fun setWidgetPage(widgetId: String, pageId: String) {
        if (failWidgetWrites) throw IllegalStateException("disk I/O error")
        val widgets = widgetRows ?: return
        synchronized(widgets) { widgets.replaceAll { if (it.widgetId == widgetId) it.copy(pageId = pageId) else it } }
    }

    override suspend fun setWidgetArea(widgetId: String, x: Float, y: Float, width: Int, height: Int) {
        if (failWidgetWrites) throw IllegalStateException("disk I/O error")
        val widgets = widgetRows ?: return
        synchronized(widgets) {
            widgets.replaceAll { if (it.widgetId == widgetId) it.copy(x = x, y = y, width = width, height = height) else it }
        }
    }

    override suspend fun movePage(from: Int, to: Int) = synchronized(rows) {
        val moved = rows.filter { it.page == from }.map { it.copy(page = to) }
        moved.forEach { app -> check(rows.none { it.id != app.id && sameCell(it, app) }) { "UNIQUE constraint failed" } }
        rows.replaceAll { if (it.page == from) it.copy(page = to) else it }
        publish()
    }

    override suspend fun moveWidgetPage(from: String, to: String) {
        if (failWidgetWrites) throw IllegalStateException("disk I/O error")
        val widgets = widgetRows ?: return
        synchronized(widgets) { widgets.replaceAll { if (it.pageId == from) it.copy(pageId = to) else it } }
    }

    /** Like Room's @Transaction: on failure, both tables go back to their state before the call. */
    override suspend fun arrange(rewritten: List<HomeAppEntity>, widgetAreas: Map<String, List<Int>>) {
        val appsBefore = synchronized(rows) { rows.toList() }
        val widgetsBefore = widgetRows?.let { synchronized(it) { it.toList() } }
        try {
            super.arrange(rewritten, widgetAreas)
        } catch (e: Exception) {
            synchronized(rows) { rows.clear(); rows += appsBefore; publish() }
            if (widgetRows != null && widgetsBefore != null) synchronized(widgetRows) { widgetRows.clear(); widgetRows += widgetsBefore }
            throw e
        }
    }

    /** Like Room's @Transaction: on failure, both tables go back to their state before the call. */
    override suspend fun deletePage(removedIds: List<Long>, rewritten: List<HomeAppEntity>, widgetPages: Map<String, String>) {
        val appsBefore = synchronized(rows) { rows.toList() }
        val widgetsBefore = widgetRows?.let { synchronized(it) { it.toList() } }
        try {
            super.deletePage(removedIds, rewritten, widgetPages)
        } catch (e: Exception) {
            synchronized(rows) { rows.clear(); rows += appsBefore; publish() }
            if (widgetRows != null && widgetsBefore != null) synchronized(widgetRows) { widgetRows.clear(); widgetRows += widgetsBefore }
            throw e
        }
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
