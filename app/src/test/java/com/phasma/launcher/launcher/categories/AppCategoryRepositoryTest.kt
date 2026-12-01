package com.phasma.launcher.launcher.categories

import com.phasma.launcher.core.data.dao.AppCategoryDao
import com.phasma.launcher.core.data.entity.AppCategoryEntity
import com.phasma.launcher.core.data.entity.AppCategoryOverrideEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class AppCategoryRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val dao = FakeAppCategoryDao()

    private fun repository(file: File = File(tmp.root, ClassifierStore.FILE_NAME), dispatcher: TestDispatcher) =
        AppCategoryRepository(dao, ClassifierStore(file)).apply {
            trainingDispatcher = dispatcher
            ioDispatcher = dispatcher
        }

    @Test
    fun `defaults are written once, Autres is put back if missing`() = runTest {
        val repo = repository(dispatcher = StandardTestDispatcher(testScheduler))
        repo.ensureDefaults()
        repo.ensureDefaults()
        assertEquals(BuiltInCategory.entries.map { it.defaultName }, repo.categories.first().map { it.name })

        dao.categories.value = dao.categories.value.filter { it.builtInKey != BuiltInCategory.OTHER.key }
        repo.ensureDefaults()
        val after = repo.categories.first()
        assertEquals(13, after.size)
        assertTrue(after.last().isOther)
    }

    @Test
    fun `add and rename check the name, Autres cannot be deleted`() = runTest {
        val repo = repository(dispatcher = StandardTestDispatcher(testScheduler))
        repo.ensureDefaults()
        assertEquals(CategoryEdit.Done, repo.addCategory(" Travail "))
        assertTrue(repo.addCategory("travail") is CategoryEdit.Refused)
        val work = repo.categories.first().first { it.name == "Travail" }
        assertEquals("Autres", repo.categories.first().last().name) // added before "Autres" in display order

        assertEquals(CategoryEdit.Done, repo.renameCategory(work.id, "Boulot"))
        assertTrue(repo.renameCategory(work.id, "Jeux") is CategoryEdit.Refused)
        assertEquals("Boulot", repo.categories.first().first { it.id == work.id }.name)

        val other = repo.categories.first().first { it.isOther }
        assertTrue(repo.deleteCategory(other.id) is CategoryEdit.Refused)
        assertTrue(repo.categories.first().any { it.isOther })
    }

    @Test
    fun `a deleted default category typed again gets its rules back`() = runTest {
        val repo = repository(dispatcher = StandardTestDispatcher(testScheduler))
        repo.ensureDefaults()
        val games = repo.categories.first().first { it.builtInKey == BuiltInCategory.GAMES.key }
        assertEquals(CategoryEdit.Done, repo.deleteCategory(games.id))

        // Same name, other case and accents: it is the default "Jeux" again, with its rules.
        assertEquals(CategoryEdit.Done, repo.addCategory("jeux"))
        val again = repo.categories.first().single { AppCategoryRules.fold(it.name) == "jeux" }
        assertEquals(BuiltInCategory.GAMES.key, again.builtInKey)
        assertEquals("Jeux", again.name)
        val chess = CategorizableApp("com.chess.app", "Chess", 0)
        assertEquals(again.id, AppCategorizer.baseCategoryId(chess, repo.categories.first()))

        // A new name stays a user category.
        repo.addCategory("Travail")
        assertNull(repo.categories.first().single { it.name == "Travail" }.builtInKey)
    }

    @Test
    fun `deleting a category forgets the corrections to it`() = runTest {
        val repo = repository(dispatcher = StandardTestDispatcher(testScheduler))
        repo.ensureDefaults()
        val games = repo.categories.first().first { it.builtInKey == BuiltInCategory.GAMES.key }
        val social = repo.categories.first().first { it.builtInKey == BuiltInCategory.SOCIAL.key }
        repo.setCorrection(CategorizableApp("a", "A"), games.id)
        repo.setCorrection(CategorizableApp("b", "B", 4), social.id)
        repo.setCorrection(CategorizableApp("a", "A"), games.id) // same package: replaced, not doubled

        assertEquals(CategoryEdit.Done, repo.deleteCategory(games.id))
        assertEquals(listOf(CategoryCorrection("b", social.id, "B", 4)), repo.corrections.first())
        assertFalse(repo.categories.first().any { it.id == games.id })

        repo.clearCorrection("b")
        assertTrue(repo.corrections.first().isEmpty())
    }

    @Test
    fun `model is trained only when examples change, saved and reloaded`() = runTest {
        val file = File(tmp.root, ClassifierStore.FILE_NAME)
        val dispatcher = StandardTestDispatcher(testScheduler)
        val examples = listOf(TrainingExample(listOf("w:chess"), "1"), TrainingExample(listOf("w:radio"), "2"))

        val repo = repository(file, dispatcher)
        assertNull(repo.model.value)
        repo.refreshModel(examples) // loads first: nothing saved yet
        assertTrue(repo.modelLoaded.value)
        val first = repo.model.value
        assertNotNull(first)
        assertTrue(file.exists())
        repo.refreshModel(examples.reversed()) // same examples: no new training
        assertSame(first, repo.model.value)

        // A new process reads the saved model before any training (cold start, review #70)…
        val reloaded = repository(file, dispatcher)
        assertFalse(reloaded.modelLoaded.value)
        reloaded.loadModel()
        assertTrue(reloaded.modelLoaded.value)
        assertEquals(first, reloaded.model.value)
        // …and keeps it, as its examples did not change.
        reloaded.refreshModel(examples)
        assertEquals(first, reloaded.model.value)

        // A correction adds an example: trained again and saved.
        val more = examples + TrainingExample(listOf("w:quiz"), "1", AppCategorizer.CORRECTION_WEIGHT)
        reloaded.refreshModel(more)
        assertEquals(NaiveBayes.keyOf(more), reloaded.model.value?.trainingKey)
        assertEquals(NaiveBayes.keyOf(more), ClassifierStore(file).load()?.trainingKey)
    }

    @Test
    fun `missing or corrupt model file is ignored`() {
        val file = File(tmp.root, "model.json")
        assertNull(ClassifierStore(file).load())
        file.writeText("{not json")
        assertNull(ClassifierStore(file).load())
        file.writeText("""{"version": 99}""")
        assertNull(ClassifierStore(file).load())
    }
}

/** In-memory [AppCategoryDao], same ordering and replace rules as the Room queries. */
private class FakeAppCategoryDao : AppCategoryDao {
    val categories = MutableStateFlow<List<AppCategoryEntity>>(emptyList())
    val overrides = MutableStateFlow<List<AppCategoryOverrideEntity>>(emptyList())
    private var nextId = 1L

    private fun sorted(list: List<AppCategoryEntity>) = list.sortedWith(compareBy({ it.position }, { it.id }))

    override fun observeCategories(): Flow<List<AppCategoryEntity>> = categories
    override suspend fun getCategories() = sorted(categories.value)
    override suspend fun insertCategory(category: AppCategoryEntity): Long {
        val id = nextId++
        categories.value = sorted(categories.value + category.copy(id = id))
        return id
    }
    override suspend fun insertCategories(categories: List<AppCategoryEntity>) = categories.forEach { insertCategory(it) }
    override suspend fun renameCategory(id: Long, name: String) {
        categories.value = categories.value.map { if (it.id == id) it.copy(name = name) else it }
    }
    override suspend fun deleteCategoryRow(id: Long) {
        categories.value = categories.value.filter { it.id != id }
    }
    override suspend fun deleteOverridesOf(categoryId: Long) {
        overrides.value = overrides.value.filter { it.categoryId != categoryId }
    }
    override fun observeOverrides(): Flow<List<AppCategoryOverrideEntity>> = overrides
    override suspend fun upsertOverride(override: AppCategoryOverrideEntity) {
        overrides.value = (overrides.value.filter { it.packageName != override.packageName } + override).sortedBy { it.packageName }
    }
    override suspend fun deleteOverride(packageName: String) {
        overrides.value = overrides.value.filter { it.packageName != packageName }
    }
}
