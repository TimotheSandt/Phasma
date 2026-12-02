package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.dao.DefaultStateDao
import com.phasma.launcher.core.data.dao.ScreenStateDao
import com.phasma.launcher.core.data.dao.WidgetDataDao
import com.phasma.launcher.core.data.entity.DefaultStateEntity
import com.phasma.launcher.core.data.entity.ScreenStateEntity
import com.phasma.launcher.core.data.entity.SuspendedStateEntity
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.launcher.FakeHomeAppDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** In-memory [ScreenStateDao] with the same ordering as the Room queries. Survives "reboots" if reused. */
class FakeScreenStateDao : ScreenStateDao {
    val states = MutableStateFlow<Map<String, ScreenStateEntity>>(emptyMap())
    val suspended = MutableStateFlow<Map<String, SuspendedStateEntity>>(emptyMap())
    var replaceCalls = 0
    var failWrites = false

    /** When set, the Nth next call to [getScreenStateById] (1 = the next one) throws. */
    var failReadNumber: Int? = null
    private var reads = 0

    private fun sortedSuspended() = suspended.value.values
        .sortedWith(compareBy<SuspendedStateEntity>({ it.position }, { it.suspendedAt }, { it.screenStateId }))

    override fun getAllScreenStates(): Flow<List<ScreenStateEntity>> =
        states.map { m -> m.values.sortedWith(compareByDescending<ScreenStateEntity> { it.priority }.thenBy { it.id }) }

    override suspend fun getScreenStateById(id: String): ScreenStateEntity? {
        failReadNumber?.let { n ->
            if (++reads == n) {
                failReadNumber = null
                reads = 0
                throw IllegalStateException("read failed")
            }
        }
        return states.value[id]
    }
    override suspend fun insertScreenState(state: ScreenStateEntity) = states.update { it + (state.id to state) }
    override suspend fun updateScreenState(state: ScreenStateEntity) = insertScreenState(state)
    override suspend fun deleteScreenState(state: ScreenStateEntity) = deleteScreenStateById(state.id)
    override suspend fun deleteScreenStateById(id: String) = states.update { it - id }
    override fun getAllSuspended(): Flow<List<SuspendedStateEntity>> = suspended.map { sortedSuspended() }
    override suspend fun getAllSuspendedOnce() = sortedSuspended()
    override suspend fun insertSuspended(suspended: SuspendedStateEntity) {
        if (failWrites) throw IllegalStateException("disk full")
        this.suspended.update { it + (suspended.screenStateId to suspended) }
    }
    override suspend fun removeSuspended(stateId: String) = suspended.update { it - stateId }
    override suspend fun clearAllSuspended() = suspended.update { emptyMap() }
    override suspend fun setBadgePending(stateId: String, pending: Boolean) = suspended.update { m ->
        m[stateId]?.let { m + (stateId to it.copy(badgePending = pending)) } ?: m
    }
    override suspend fun replaceSuspended(stack: List<SuspendedStateEntity>) {
        if (failWrites) throw IllegalStateException("disk full")
        replaceCalls++
        super.replaceSuspended(stack)
    }
}

class FakeWidgetDataDao : WidgetDataDao {
    val rows = MutableStateFlow<Map<String, WidgetDataEntity>>(emptyMap())
    override fun observe(widgetId: String) = rows.map { it[widgetId] }
    override fun observeAll() = rows.map { it.values.toList() }
    override suspend fun get(widgetId: String) = rows.value[widgetId]
    override suspend fun upsert(data: WidgetDataEntity) = rows.update { it + (data.widgetId to data) }
    override suspend fun delete(widgetId: String) = rows.update { it - widgetId }
}

/** In-memory [DefaultStateDao]; [homeApps], if given, receives the copies and deletions of `home_apps`. */
class FakeDefaultStateDao(private val homeApps: FakeHomeAppDao? = null) : DefaultStateDao {
    val rows = MutableStateFlow<Map<String, DefaultStateEntity>>(emptyMap())

    /** Called at the start of each [getById]: lets a test pause one call. */
    var beforeGetById: suspend (String) -> Unit = {}
    private fun ordered() = rows.value.values.sortedBy { it.orderIndex }
    override fun getAll() = rows.map { ordered() }
    override fun getActive() = rows.map { m -> m.values.firstOrNull { it.isActive } }
    override suspend fun getById(id: String): DefaultStateEntity? {
        beforeGetById(id)
        return rows.value[id]
    }
    override suspend fun insert(state: DefaultStateEntity) = rows.update { it + (state.id to state) }
    override suspend fun update(state: DefaultStateEntity) = insert(state)
    override suspend fun delete(state: DefaultStateEntity) = rows.update { it - state.id }
    override suspend fun deactivateAll() = rows.update { m -> m.mapValues { it.value.copy(isActive = false) } }
    override suspend fun activate(id: String) = rows.update { m -> m.mapValues { if (it.key == id) it.value.copy(isActive = true) else it.value } }
    override suspend fun getAllOnceOrdered() = ordered()
    override suspend fun getActiveOnce() = ordered().firstOrNull { it.isActive }
    override suspend fun setOnlyActive(id: String) = rows.update { m -> m.mapValues { it.value.copy(isActive = it.key == id) } }
    override suspend fun nextOrderIndex() = (rows.value.values.maxOfOrNull { it.orderIndex } ?: -1) + 1
    override suspend fun count() = rows.value.size
    override suspend fun deleteHomeAppsOf(id: String) { homeApps?.deleteOf(id) }
    override suspend fun copyHomeAppsOfPage(sourceId: String, page: Int, targetId: String) {
        homeApps?.copyPage(sourceId, page, targetId)
    }
}

/** Settable clock, UTC. */
class MutableClock(var now: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
    override fun instant(): Instant = now
    fun advance(millis: Long) {
        now = now.plusMillis(millis)
    }
}
