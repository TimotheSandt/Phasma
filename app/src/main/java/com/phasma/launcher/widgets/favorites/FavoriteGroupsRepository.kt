package com.phasma.launcher.widgets.favorites

import com.phasma.launcher.core.data.dao.FavoriteDao
import com.phasma.launcher.core.data.entity.FavoriteGroupEntity
import com.phasma.launcher.core.data.entity.FavoriteWidgetEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** A favorite group with its widgets, in order. */
data class FavoriteGroup(val group: FavoriteGroupEntity, val widgets: List<FavoriteWidgetEntity>)

/** Outcome of [FavoriteGroupsRepository.add]. */
enum class AddFavoriteResult { ADDED, ALREADY_THERE, GROUP_GONE }

/**
 * Favorite widget groups (T-73), stored in Room (`favorite_groups`, `favorite_widgets`, schema v7,
 * Q-34). Writes are serialised (read, compute with [FavoriteGroups], write), so two quick taps
 * cannot give two widgets the same position.
 */
@Singleton
class FavoriteGroupsRepository @Inject constructor(
    private val dao: FavoriteDao,
) {
    private val writes = Mutex()

    /** Every group in order, each with its widgets in order. */
    val groups: Flow<List<FavoriteGroup>> = combine(dao.observeGroups(), dao.observeWidgets()) { groups, widgets ->
        val byGroup = widgets.groupBy { it.groupId }
        groups.map { group -> FavoriteGroup(group, byGroup[group.id].orEmpty().sortedWith(compareBy({ it.position }, { it.id }))) }
    }

    /** New group at the end; a blank [name] gives "Favoris", "Favoris 2"… Returns its id. */
    suspend fun createGroup(name: String?): Long = writes.withLock {
        val groups = dao.getGroups()
        val clean = name?.let(FavoriteGroups::cleanName) ?: FavoriteGroups.defaultName(groups)
        dao.insertGroup(FavoriteGroupEntity(name = clean, position = FavoriteGroups.nextPosition(groups.map { it.position })))
    }

    /** @return false, with nothing written, for a blank name or a group that is gone. */
    suspend fun rename(groupId: Long, name: String): Boolean = writes.withLock {
        val clean = FavoriteGroups.cleanName(name) ?: return@withLock false
        val group = dao.getGroup(groupId) ?: return@withLock false
        if (group.name != clean) dao.updateGroup(group.copy(name = clean))
        true
    }

    /** Removes the group and its widgets (the widgets placed on home pages stay). */
    suspend fun deleteGroup(groupId: Long) = writes.withLock { dao.deleteGroup(groupId) }

    /** Adds [template] at the end of group [groupId], unless the group already holds it. */
    suspend fun add(groupId: Long, template: FavoriteTemplate): AddFavoriteResult = writes.withLock {
        if (dao.getGroup(groupId) == null) return@withLock AddFavoriteResult.GROUP_GONE
        val entries = dao.getWidgets(groupId)
        if (FavoriteGroups.contains(entries, template)) return@withLock AddFavoriteResult.ALREADY_THERE
        dao.insertWidget(FavoriteGroups.newEntry(groupId, entries, template))
        AddFavoriteResult.ADDED
    }

    /** Removes one widget from its group; the others keep their order (renumbered). */
    suspend fun removeWidget(widgetId: Long) = writes.withLock {
        val widget = dao.getWidget(widgetId) ?: return@withLock
        val rest = dao.getWidgets(widget.groupId).filter { it.id != widgetId }
        dao.deleteWidgetAndRenumber(widgetId, FavoriteGroups.changed(rest, FavoriteGroups.renumber(rest)))
    }

    /** Moves widget [widgetId] by [offset] places in its group (-1: up, +1: down). */
    suspend fun moveWidget(widgetId: Long, offset: Int) = writes.withLock {
        val widget = dao.getWidget(widgetId) ?: return@withLock
        val entries = dao.getWidgets(widget.groupId)
        val moved = FavoriteGroups.move(entries, widgetId, offset) ?: return@withLock
        dao.updateWidgets(FavoriteGroups.changed(entries, moved))
    }

    suspend fun widgetsOf(groupId: Long): List<FavoriteWidgetEntity> = dao.getWidgets(groupId)

    suspend fun group(groupId: Long): FavoriteGroupEntity? = dao.getGroup(groupId)
}
