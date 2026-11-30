package com.phasma.launcher.widgets

import com.google.gson.GsonBuilder
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken

/** Encodes widget field values (field id → text or null) for `WidgetDataEntity.valuesJson`. */
object WidgetValuesCodec {

    private val gson = GsonBuilder().serializeNulls().create()
    private val type = object : TypeToken<Map<String, String?>>() {}.type

    fun encode(values: Map<String, String?>): String = gson.toJson(values, type)

    /** Corrupt or empty JSON gives an empty map rather than a crash in the UI. */
    fun decode(json: String): Map<String, String?> = try {
        gson.fromJson<Map<String, String?>>(json, type).orEmpty()
    } catch (e: JsonParseException) {
        emptyMap()
    }
}
