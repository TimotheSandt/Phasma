package com.phasma.launcher.launcher.categories

import android.content.Context
import com.phasma.launcher.core.data.dao.AppCategoryDao
import com.phasma.launcher.core.data.entity.AppCategoryEntity
import com.phasma.launcher.core.data.entity.AppCategoryOverrideEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Result of an edit of the category list. */
sealed interface CategoryEdit {
    data object Done : CategoryEdit
    data class Refused(val message: String) : CategoryEdit
}

/**
 * Categories of the app drawer, the user's corrections and the learned model (T-70). Everything
 * stays on the device (Room and one private file). The model is trained on [trainingDispatcher]
 * (never the main thread) and only when its examples changed ([NaiveBayes.keyOf]): after each
 * correction, or when an installed app classified by the rules appears or leaves.
 */
@Singleton
class AppCategoryRepository @Inject constructor(
    private val dao: AppCategoryDao,
    private val store: ClassifierStore,
) {
    internal var trainingDispatcher: CoroutineDispatcher = Dispatchers.Default
    internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    val categories: Flow<List<AppCategory>> = dao.observeCategories().map { rows ->
        AppCategorizer.ordered(rows.map { AppCategory(it.id, it.name, it.position, it.builtInKey) })
    }

    val corrections: Flow<List<CategoryCorrection>> = dao.observeOverrides().map { rows ->
        rows.map { CategoryCorrection(it.packageName, it.categoryId, it.label, it.androidCategory) }
    }

    private val _model = MutableStateFlow<NaiveBayesModel?>(null)

    /** Current model; null until loaded or trained. */
    val model: StateFlow<NaiveBayesModel?> = _model.asStateFlow()

    private val _modelLoaded = MutableStateFlow(false)

    /**
     * True once the saved model was read (or found missing): until then the drawer shows no
     * classification, so that no learned app passes through "Autres" at a cold start (review #70).
     */
    val modelLoaded: StateFlow<Boolean> = _modelLoaded.asStateFlow()

    private val lock = Mutex()

    /** Writes the default categories when there is none (fresh install or update from v7), and makes sure "Autres" exists. */
    suspend fun ensureDefaults() = lock.withLock {
        val rows = dao.getCategories()
        if (rows.isEmpty()) {
            dao.insertCategories(
                BuiltInCategory.entries.mapIndexed { i, c -> AppCategoryEntity(name = c.defaultName, position = i, builtInKey = c.key) },
            )
        } else if (rows.none { it.builtInKey == BuiltInCategory.OTHER.key }) {
            dao.insertCategory(
                AppCategoryEntity(
                    name = BuiltInCategory.OTHER.defaultName,
                    position = rows.maxOf { it.position } + 1,
                    builtInKey = BuiltInCategory.OTHER.key,
                ),
            )
        }
    }

    /**
     * Brings the model up to date with [examples]: loads the saved one the first time, and trains
     * (then saves) a new one only if it was built on other examples.
     */
    suspend fun refreshModel(examples: List<TrainingExample>) = lock.withLock {
        loadLocked()
        val key = withContext(trainingDispatcher) { NaiveBayes.keyOf(examples) }
        if (_model.value?.trainingKey == key) return@withLock
        val trained = withContext(trainingDispatcher) { NaiveBayes.train(examples) }
        _model.value = trained
        withContext(ioDispatcher) {
            try {
                store.save(trained)
            } catch (e: IOException) {
                // Kept in memory; trained again at next start.
            }
        }
    }

    /** Reads the saved model once, on [ioDispatcher]; called as soon as the drawer's ViewModel starts. */
    suspend fun loadModel() = lock.withLock { loadLocked() }

    private suspend fun loadLocked() {
        if (_modelLoaded.value) return
        withContext(ioDispatcher) { store.load() }?.let { _model.value = it }
        _modelLoaded.value = true
    }

    /** "Changer de catégorie": the correction always wins and is learned from (model retrained by the drawer). */
    suspend fun setCorrection(app: CategorizableApp, categoryId: Long) =
        dao.upsertOverride(AppCategoryOverrideEntity(app.packageName, categoryId, app.label, app.androidCategory))

    /** Back to the automatic category. */
    suspend fun clearCorrection(packageName: String) = dao.deleteOverride(packageName)

    suspend fun addCategory(name: String): CategoryEdit = lock.withLock {
        val rows = current()
        when (val result = CategoryNames.validate(name, rows)) {
            is CategoryNames.Result.Valid -> {
                // The name of a deleted default category brings it back, rules included (review #70).
                val folded = AppCategoryRules.fold(result.name)
                val restored = BuiltInCategory.entries.firstOrNull { builtIn ->
                    AppCategoryRules.fold(builtIn.defaultName) == folded && rows.none { it.builtInKey == builtIn.key }
                }
                val position = restored?.ordinal ?: ((rows.maxOfOrNull { it.position } ?: -1) + 1)
                dao.insertCategory(
                    AppCategoryEntity(name = restored?.defaultName ?: result.name, position = position, builtInKey = restored?.key),
                )
                CategoryEdit.Done
            }
            else -> CategoryEdit.Refused(CategoryNames.message(result).orEmpty())
        }
    }

    suspend fun renameCategory(id: Long, name: String): CategoryEdit = lock.withLock {
        when (val result = CategoryNames.validate(name, current(), exceptId = id)) {
            is CategoryNames.Result.Valid -> {
                dao.renameCategory(id, result.name)
                CategoryEdit.Done
            }
            else -> CategoryEdit.Refused(CategoryNames.message(result).orEmpty())
        }
    }

    /** Deletes a category and its corrections; its apps are classified again. "Autres" cannot be deleted. */
    suspend fun deleteCategory(id: Long): CategoryEdit = lock.withLock {
        val category = current().firstOrNull { it.id == id } ?: return@withLock CategoryEdit.Done
        if (category.isOther) return@withLock CategoryEdit.Refused("« ${category.name} » ne peut pas être supprimée")
        dao.deleteCategory(id)
        CategoryEdit.Done
    }

    private suspend fun current(): List<AppCategory> =
        dao.getCategories().map { AppCategory(it.id, it.name, it.position, it.builtInKey) }
}

@Module
@InstallIn(SingletonComponent::class)
object AppCategoriesModule {

    /** The learned model of the drawer, in the app's private files (Q-36). */
    @Provides
    @Singleton
    fun classifierStore(@ApplicationContext context: Context): ClassifierStore =
        ClassifierStore(File(context.filesDir, ClassifierStore.FILE_NAME))
}
