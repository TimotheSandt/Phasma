package com.phasma.launcher.widgets.favorites

import com.phasma.launcher.core.data.dao.FavoriteDao
import com.phasma.launcher.core.data.entity.FavoriteGroupEntity
import com.phasma.launcher.core.data.entity.FavoriteWidgetEntity
import com.phasma.launcher.widgets.OfficialWidgetKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Group operations (T-73) on an in-memory [FavoriteDao] with Room's ordering. */
class FavoriteGroupsRepositoryTest {

    private class FakeFavoriteDao : FavoriteDao {
        val groups = MutableStateFlow<List<FavoriteGroupEntity>>(emptyList())
        val widgets = MutableStateFlow<List<FavoriteWidgetEntity>>(emptyList())
        private var nextId = 1L

        override fun observeGroups(): Flow<List<FavoriteGroupEntity>> = groups
        override fun observeWidgets(): Flow<List<FavoriteWidgetEntity>> = widgets
        override suspend fun getGroups() = groups.value.sortedWith(compareBy({ it.position }, { it.id }))
        override suspend fun getGroup(id: Long) = groups.value.firstOrNull { it.id == id }
        override suspend fun getWidgets(groupId: Long) =
            widgets.value.filter { it.groupId == groupId }.sortedWith(compareBy({ it.position }, { it.id }))
        override suspend fun getWidget(id: Long) = widgets.value.firstOrNull { it.id == id }
        override suspend fun insertGroup(group: FavoriteGroupEntity): Long {
            val id = nextId++
            groups.value = groups.value + group.copy(id = id)
            return id
        }
        override suspend fun updateGroup(group: FavoriteGroupEntity) {
            groups.value = groups.value.map { if (it.id == group.id) group else it }
        }
        override suspend fun insertWidget(widget: FavoriteWidgetEntity): Long {
            val id = nextId++
            widgets.value = widgets.value + widget.copy(id = id)
            return id
        }
        override suspend fun updateWidgets(widgets: List<FavoriteWidgetEntity>) {
            val byId = widgets.associateBy { it.id }
            this.widgets.value = this.widgets.value.map { byId[it.id] ?: it }
        }
        override suspend fun deleteWidget(id: Long) {
            widgets.value = widgets.value.filter { it.id != id }
        }
        override suspend fun deleteWidgetsOf(groupId: Long) {
            widgets.value = widgets.value.filter { it.groupId != groupId }
        }
        override suspend fun deleteGroupRow(id: Long) {
            groups.value = groups.value.filter { it.id != id }
        }
    }

    private val dao = FakeFavoriteDao()
    private val repository = FavoriteGroupsRepository(dao)
    private val f1 = FavoriteTemplates.official(OfficialWidgetKind.F1_LIVE)
    private val clock = FavoriteTemplates.system("clock/.Clock", "Horloge", "Horloge", 2 to 1)
    private val weather = FavoriteTemplates.json("meteo", "Météo", "{\"id\":\"meteo\"}", 4, 2)

    @Test
    fun `groups are created in order with a default name when blank`() = runBlocking {
        val a = repository.createGroup(null)
        val b = repository.createGroup("  Course  ")
        val c = repository.createGroup("")
        val groups = repository.groups.first()
        assertEquals(listOf(a, b, c), groups.map { it.group.id })
        assertEquals(listOf("Favoris", "Course", "Favoris 2"), groups.map { it.group.name })
        assertEquals(listOf(0, 1, 2), groups.map { it.group.position })
    }

    @Test
    fun `rename refuses a blank name and a group that is gone`() = runBlocking {
        val id = repository.createGroup("Matin")
        assertTrue(repository.rename(id, " Soir "))
        assertEquals("Soir", dao.getGroup(id)!!.name)
        assertFalse(repository.rename(id, "   "))
        assertFalse(repository.rename(99, "X"))
        assertEquals("Soir", dao.getGroup(id)!!.name)
    }

    @Test
    fun `widgets are added at the end, once per group, and not to a group that is gone`() = runBlocking {
        val id = repository.createGroup("Course")
        val other = repository.createGroup("Autre")
        assertEquals(AddFavoriteResult.ADDED, repository.add(id, f1))
        assertEquals(AddFavoriteResult.ADDED, repository.add(id, clock))
        assertEquals(AddFavoriteResult.ALREADY_THERE, repository.add(id, f1))
        assertEquals(AddFavoriteResult.ADDED, repository.add(other, f1))
        assertEquals(AddFavoriteResult.GROUP_GONE, repository.add(99, weather))
        val group = repository.groups.first().first { it.group.id == id }
        assertEquals(listOf("F1 en direct", "Horloge"), group.widgets.map { it.label })
        assertEquals(listOf(0, 1), group.widgets.map { it.position })
    }

    @Test
    fun `widgets are reordered and removed, the rest keeps its order`() = runBlocking {
        val id = repository.createGroup("Course")
        listOf(f1, clock, weather).forEach { repository.add(id, it) }
        val (first, second, third) = repository.widgetsOf(id).map { it.id }

        repository.moveWidget(third, -1)
        assertEquals(listOf(first, third, second), repository.widgetsOf(id).map { it.id })
        repository.moveWidget(first, -1) // already first: nothing changes
        assertEquals(listOf(first, third, second), repository.widgetsOf(id).map { it.id })

        repository.removeWidget(third)
        val rest = repository.widgetsOf(id)
        assertEquals(listOf(first, second), rest.map { it.id })
        assertEquals(listOf(0, 1), rest.map { it.position })
    }

    @Test
    fun `deleting a group deletes its widgets only`() = runBlocking {
        val id = repository.createGroup("Course")
        val other = repository.createGroup("Autre")
        repository.add(id, f1)
        repository.add(other, clock)
        repository.deleteGroup(id)
        assertEquals(listOf(other), repository.groups.first().map { it.group.id })
        assertEquals(listOf(other), dao.widgets.value.map { it.groupId })
    }
}
