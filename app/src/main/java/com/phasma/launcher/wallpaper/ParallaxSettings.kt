package com.phasma.launcher.wallpaper

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Parallax of the depth wallpaper (spec 02 §4.2, settings T-64): on or off, and the largest shift
 * of the front layer ([amplitudeDp], ±dp, within [MIN_AMPLITUDE_DP]..[MAX_AMPLITUDE_DP]).
 */
data class ParallaxPreferences(
    val enabled: Boolean = true,
    val amplitudeDp: Int = DEFAULT_AMPLITUDE_DP,
    /** The layers glide when the pages scroll ([PageParallax], T-117); only with [enabled]. */
    val pageGlide: Boolean = true,
) {
    companion object {
        const val MIN_AMPLITUDE_DP = 5

        /**
         * Spec 02 §4.2: ±20 dp per layer. Not more: the layers are drawn with a margin of
         * [ParallaxController.MAX_OFFSET_DP] (`overscanMarginPx`), a larger shift would show their edges.
         */
        const val MAX_AMPLITUDE_DP = 20
        const val DEFAULT_AMPLITUDE_DP = MAX_AMPLITUDE_DP

        fun clampAmplitude(dp: Int): Int = dp.coerceIn(MIN_AMPLITUDE_DP, MAX_AMPLITUDE_DP)
    }
}

/** [ParallaxPreferences] in DataStore; setters return false if the write failed (never throw). */
@Singleton
class ParallaxSettings @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<ParallaxPreferences> = dataStore.data
        .map {
            ParallaxPreferences(
                enabled = it[ENABLED] ?: true,
                amplitudeDp = ParallaxPreferences.clampAmplitude(it[AMPLITUDE] ?: ParallaxPreferences.DEFAULT_AMPLITUDE_DP),
                pageGlide = it[PAGE_GLIDE] ?: true,
            )
        }
        .distinctUntilChanged()

    suspend fun setEnabled(enabled: Boolean): Boolean = write { it[ENABLED] = enabled }

    suspend fun setPageGlide(enabled: Boolean): Boolean = write { it[PAGE_GLIDE] = enabled }

    suspend fun setAmplitude(dp: Int): Boolean = write { it[AMPLITUDE] = ParallaxPreferences.clampAmplitude(dp) }

    private suspend fun write(change: (MutablePreferences) -> Unit): Boolean = try {
        dataStore.edit(change)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("parallax_enabled")
        val AMPLITUDE = intPreferencesKey("parallax_amplitude_dp")
        val PAGE_GLIDE = booleanPreferencesKey("parallax_page_glide")
    }
}
