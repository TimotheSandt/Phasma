package com.phasma.launcher.launcher.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.launcher.AppInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Categories of the app drawer (T-70): the chips, the category of each app, the corrections and
 * the edits of the list. The drawer gives it the installed apps ([setApps]); classification and
 * training run off the main thread.
 */
@HiltViewModel
class AppCategoriesViewModel @Inject constructor(
    private val repository: AppCategoryRepository,
) : ViewModel() {

    /** Installed apps, null until the drawer gives them (no training on an empty list). */
    private val apps = MutableStateFlow<List<CategorizableApp>?>(null)

    val categories: StateFlow<List<AppCategory>> = repository.categories
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val corrections: StateFlow<List<CategoryCorrection>> = repository.corrections
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Packages the user corrected: "Changer de catégorie" then offers "Automatique". */
    val correctedPackages: StateFlow<Set<String>> = corrections
        .map { list -> list.mapTo(HashSet()) { it.packageName } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Category of each installed app, by package name. */
    val assignment: StateFlow<Map<String, CategoryAssignment>> =
        // Room flows, not the StateFlows above: their empty initial values would flash wrong categories.
        // Nothing until the saved model is read: a learned app never flashes through "Autres".
        combine(
            apps.filterNotNull(), repository.categories, repository.corrections, repository.model, repository.modelLoaded,
        ) { apps, categories, corrections, model, loaded ->
            if (loaded) AppCategorizer.assign(apps, categories, corrections, model) else null
        }
            .filterNotNull()
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Refused edits ("Autres" cannot be deleted, duplicate name…), shown as a Toast. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch { repository.ensureDefaults() }
        viewModelScope.launch { repository.loadModel() }
        viewModelScope.launch {
            // Room flows: no training on the empty initial values (it would replace the saved model for nothing).
            combine(apps.filterNotNull(), repository.categories, repository.corrections) { apps, categories, corrections ->
                if (categories.isEmpty()) null else AppCategorizer.trainingExamples(apps, categories, corrections)
            }
                .filterNotNull()
                .flowOn(Dispatchers.Default)
                .distinctUntilChanged()
                // After each correction (and when apps come or go): trained again off the main thread.
                .collectLatest { repository.refreshModel(it) }
        }
    }

    fun setApps(installed: List<AppInfo>) {
        apps.value = installed.map(::categorizable)
    }

    /** "Changer de catégorie": [categoryId] null puts the app back to its automatic category. */
    fun setCategory(app: AppInfo, categoryId: Long?) {
        viewModelScope.launch {
            if (categoryId == null) repository.clearCorrection(app.packageName)
            else repository.setCorrection(categorizable(app), categoryId)
        }
    }

    fun addCategory(name: String) = edit { repository.addCategory(name) }

    fun renameCategory(id: Long, name: String) = edit { repository.renameCategory(id, name) }

    fun deleteCategory(id: Long) = edit { repository.deleteCategory(id) }

    private fun edit(block: suspend () -> CategoryEdit) {
        viewModelScope.launch {
            val result = block()
            if (result is CategoryEdit.Refused) _messages.tryEmit(result.message)
        }
    }

    private fun categorizable(app: AppInfo) = CategorizableApp(app.packageName, app.label, app.androidCategory)
}
