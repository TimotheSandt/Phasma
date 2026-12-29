package com.phasma.launcher.core.theme

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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

/** Size of the lock screen's clock (T-128). [scale] multiplies the sizes of each layout. */
enum class LockClockSize(val label: String, val scale: Float) {
    SMALL("Petite", 0.75f),
    MEDIUM("Moyenne", 1f),
    LARGE("Grande", 1.25f);

    companion object {
        val DEFAULT = MEDIUM
        fun fromStored(name: String?): LockClockSize = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/**
 * What the lock screen shows besides its layout (T-128, Timothe's test of 2026-12-05: « il faut
 * pouvoir modifier la page de verrouillage aussi »): how dark the veil over the wallpaper is, the
 * clock's size, the date, the info pills and the « swipe to unlock » hint.
 */
data class LockLook(
    val veilPercent: Int = DEFAULT_VEIL,
    val clockSize: LockClockSize = LockClockSize.DEFAULT,
    val showDate: Boolean = true,
    val showPills: Boolean = true,
    val showHint: Boolean = true,
) {
    /** Veil as an alpha, 0 to [MAX_VEIL] %. */
    val veil: Float get() = veilPercent.coerceIn(0, MAX_VEIL) / 100f

    companion object {
        const val DEFAULT_VEIL = 40
        const val MAX_VEIL = 80
        val DEFAULT = LockLook()

        /** Stored veil read back, kept between 0 and [MAX_VEIL]; the default when absent. */
        fun veilOf(stored: Int?): Int = stored?.coerceIn(0, MAX_VEIL) ?: DEFAULT_VEIL
    }
}

/** [LockLayout] and [AodLayout] in DataStore (T-115); setters return false if the write failed. */
@Singleton
class LockLookSettings @Inject constructor(private val dataStore: DataStore<Preferences>) {

    val lockLayout: Flow<LockLayout> = dataStore.data.map { LockLayout.fromStored(it[LOCK_LAYOUT]) }.distinctUntilChanged()

    val aodLayout: Flow<AodLayout> = dataStore.data.map { AodLayout.fromStored(it[AOD_LAYOUT]) }.distinctUntilChanged()

    /** T-128: the rest of the lock screen's look. */
    val lockLook: Flow<LockLook> = dataStore.data.map(::lookOf).distinctUntilChanged()

    private fun lookOf(prefs: Preferences) = LockLook(
        veilPercent = LockLook.veilOf(prefs[LOCK_VEIL]),
        clockSize = LockClockSize.fromStored(prefs[LOCK_CLOCK_SIZE]),
        showDate = prefs[LOCK_SHOW_DATE] ?: true,
        showPills = prefs[LOCK_SHOW_PILLS] ?: true,
        showHint = prefs[LOCK_SHOW_HINT] ?: true,
    )

    suspend fun setLockLayout(layout: LockLayout): Boolean = write { it[LOCK_LAYOUT] = layout.name }

    /**
     * Changes the look from its stored value, read in the same write (review #148): two quick
     * changes of two settings never undo each other.
     */
    suspend fun updateLockLook(change: (LockLook) -> LockLook): Boolean = write {
        val look = change(lookOf(it))
        it[LOCK_VEIL] = look.veilPercent.coerceIn(0, LockLook.MAX_VEIL)
        it[LOCK_CLOCK_SIZE] = look.clockSize.name
        it[LOCK_SHOW_DATE] = look.showDate
        it[LOCK_SHOW_PILLS] = look.showPills
        it[LOCK_SHOW_HINT] = look.showHint
    }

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
        val LOCK_VEIL = intPreferencesKey("lock_veil")
        val LOCK_CLOCK_SIZE = stringPreferencesKey("lock_clock_size")
        val LOCK_SHOW_DATE = booleanPreferencesKey("lock_show_date")
        val LOCK_SHOW_PILLS = booleanPreferencesKey("lock_show_pills")
        val LOCK_SHOW_HINT = booleanPreferencesKey("lock_show_hint")
    }
}
