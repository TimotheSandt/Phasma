package com.phasma.launcher.core.data

import androidx.room.TypeConverter
import com.phasma.launcher.core.data.entity.WidgetType

/**
 * `widgets.type` stored by enum name, the same TEXT as Room's default enum converter (no schema
 * change). Unlike it, a name this version does not know (row written by a newer version) reads as
 * [WidgetType.UNKNOWN]: that widget is skipped instead of failing the whole page (revue #57).
 */
class WidgetTypeConverter {
    @TypeConverter
    fun fromType(type: WidgetType): String = type.name

    @TypeConverter
    fun toType(name: String): WidgetType =
        WidgetType.entries.firstOrNull { it.name == name && it != WidgetType.UNKNOWN } ?: WidgetType.UNKNOWN
}
