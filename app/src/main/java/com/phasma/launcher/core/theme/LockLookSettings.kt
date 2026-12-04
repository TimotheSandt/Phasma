package com.phasma.launcher.core.theme

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Layout of PHASMA's lock screen (T-115, choice VE1 of Q-52). */
enum class LockLayout(val label: String, val summary: String) {
    /** The clock in the middle, as before T-115. */
    CENTERED("Horloge au centre", "L'heure et la date au milieu, sur le fond assombri"),

    /** VE1: a big clock high on the screen, behind the subject of the wallpaper; three info pills. */
    BEHIND_SUBJECT("Horloge derrière le sujet", "Le premier plan du fond passe devant l'heure ; batterie, réveil et état en pastilles");

    companion object {
        val DEFAULT = CENTERED
        fun fromStored(name: String?): LockLayout = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** Look of PHASMA's screen saver (AOD) (T-115, choice VE2 of Q-52). */
enum class AodLayout(val label: String, val summary: String) {
    /** The clock and up to two widgets on black (T-60). */
    MINIMAL("Horloge seule", "L'heure, la date et deux widgets sur du noir"),

    /** VE2: on black, only the outlines of the wallpaper's depth layers, in fine lines. */
    CONTOURS("Courbes de niveau", "Les contours des couches du fond en traits fins derrière l'heure");

    companion object {
        val DEFAULT = MINIMAL
        fun fromStored(name: String?): AodLayout = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** [LockLayout] and [AodLayout] in DataStore (T-115); setters return false if the write failed. */
@Singleton
class LockLookSettings @Inject constructor(private val dataStore: DataStore<Preferences>) {

    val lockLayout: Flow<LockLayout> = dataStore.data.map { LockLayout.fromStored(it[LOCK_LAYOUT]) }.distinctUntilChanged()

    val aodLayout: Flow<AodLayout> = dataStore.data.map { AodLayout.fromStored(it[AOD_LAYOUT]) }.distinctUntilChanged()

    suspend fun setLockLayout(layout: LockLayout): Boolean = write { it[LOCK_LAYOUT] = layout.name }

    suspend fun setAodLayout(layout: AodLayout): Boolean = write { it[AOD_LAYOUT] = layout.name }

    private suspend fun write(change: (MutablePreferences) -> Unit): Boolean = try {
        dataStore.edit(change)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private companion object {
        val LOCK_LAYOUT = stringPreferencesKey("lock_layout")
        val AOD_LAYOUT = stringPreferencesKey("aod_layout")
    }
}
