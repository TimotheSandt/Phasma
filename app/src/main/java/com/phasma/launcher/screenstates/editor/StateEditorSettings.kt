package com.phasma.launcher.screenstates.editor

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** How the form of a Screen State is laid out (T-114, choices EE1 and EE3 of Q-52). */
enum class StateFormLayout(val label: String) {
    /** EE1: « Quand… » (conditions as cards joined by ET / OU), then « Alors… », and a 30 s trial. */
    RECIPE("Recette"),

    /** EE3: a live preview of the home in the state's look, the settings in tabs below. */
    PREVIEW("Aperçu vivant");

    companion object {
        val DEFAULT = RECIPE
        fun fromStored(name: String?): StateFormLayout = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** How the list of Screen States is shown (T-114, choice EE2 of Q-52). */
enum class StateListView(val label: String) {
    LIST("Liste"),

    /** EE2: the day's timeline of the scheduled states, the live ones over it. */
    DAY("Ma journée");

    companion object {
        val DEFAULT = LIST
        fun fromStored(name: String?): StateListView = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** [StateFormLayout] and [StateListView] in DataStore, kept from one opening of the editor to the next. */
@Singleton
class StateEditorSettings @Inject constructor(private val dataStore: DataStore<Preferences>) {

    val formLayout: Flow<StateFormLayout> = dataStore.data.map { StateFormLayout.fromStored(it[FORM_LAYOUT]) }.distinctUntilChanged()

    val listView: Flow<StateListView> = dataStore.data.map { StateListView.fromStored(it[LIST_VIEW]) }.distinctUntilChanged()

    suspend fun setFormLayout(layout: StateFormLayout) = write(FORM_LAYOUT, layout.name)

    suspend fun setListView(view: StateListView) = write(LIST_VIEW, view.name)

    /** Returns false if the write failed (the choice then lasts until the editor closes). */
    private suspend fun write(key: Preferences.Key<String>, value: String): Boolean = try {
        dataStore.edit { it[key] = value }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private companion object {
        val FORM_LAYOUT = stringPreferencesKey("state_form_layout")
        val LIST_VIEW = stringPreferencesKey("state_list_view")
    }
}
