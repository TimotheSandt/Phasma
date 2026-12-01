package com.phasma.launcher.core.data

import androidx.room.TypeConverter
import com.phasma.launcher.core.data.entity.WidgetType

/** `widgets.type` stored by enum name (same TEXT column as Room's default converter). */
class WidgetTypeConverter {
    @TypeConverter
    fun fromType(type: WidgetType): String = type.name

    @TypeConverter
    fun toType(name: String): WidgetType = WidgetType.valueOf(name)
}
