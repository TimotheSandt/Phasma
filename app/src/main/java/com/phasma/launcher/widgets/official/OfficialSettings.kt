package com.phasma.launcher.widgets.official

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Settings and state of one official widget (T-83): a flat map of strings, stored as JSON. Pure,
 * tested on the JVM. A broken or foreign value reads as empty settings (the widget shows its
 * defaults), never as a crash.
 */
object OfficialSettingsCodec {
    private val gson = Gson()
    private val type = object : TypeToken<Map<String, String?>>() {}.type

    /** Longest stored value: a note or a list of zones, never a file. */
    const val MAX_VALUE_LENGTH = 4_000

    fun encode(values: Map<String, String>): String =
        gson.toJson(values.filterValues { it.isNotEmpty() }.mapValues { it.value.take(MAX_VALUE_LENGTH) }.toSortedMap())

    fun decode(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val raw: Map<String, String?>? = gson.fromJson(json, type)
            raw.orEmpty().mapNotNull { (k, v) -> v?.let { k to it } }.toMap()
        } catch (e: JsonParseException) {
            emptyMap()
        } catch (e: IllegalStateException) {
            emptyMap()
        }
    }

    /** DataStore key of [widgetId]'s settings. */
    fun keyName(widgetId: String): String = "official_settings.$widgetId"
}

/**
 * Settings of the official widgets (T-83), in the app's DataStore (`phasma_prefs`), one key per
 * widget ([OfficialSettingsCodec.keyName]). No Room column or migration: an official widget row
 * only carries its kind in its id (Q-29). Removing the widget leaves its key (a few bytes,
 * docs/GAPS.md).
 */
@Singleton
class OfficialSettingsStore @Inject constructor(private val dataStore: DataStore<Preferences>) {

    fun observe(widgetId: String): Flow<Map<String, String>> {
        val key = stringPreferencesKey(OfficialSettingsCodec.keyName(widgetId))
        return dataStore.data
            .map { OfficialSettingsCodec.decode(it[key]) }
            .catch { emit(emptyMap()) }
            .distinctUntilChanged()
    }

    /** Applies [change] to the current settings of [widgetId] in one transaction. */
    suspend fun update(widgetId: String, change: (Map<String, String>) -> Map<String, String>) {
        val key = stringPreferencesKey(OfficialSettingsCodec.keyName(widgetId))
        dataStore.edit { prefs ->
            val next = change(OfficialSettingsCodec.decode(prefs[key]))
            if (next.isEmpty()) prefs.remove(key) else prefs[key] = OfficialSettingsCodec.encode(next)
        }
    }
}
