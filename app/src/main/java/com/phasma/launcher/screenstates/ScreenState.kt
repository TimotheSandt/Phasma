package com.phasma.launcher.screenstates

import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.phasma.launcher.core.data.entity.DisplayMode
import com.phasma.launcher.core.data.entity.LockScreenSuspendBehavior
import com.phasma.launcher.core.data.entity.ScreenStateEntity
import com.phasma.launcher.core.theme.LauncherStyle

/**
 * A Screen State as the engine sees it (T-51): the Room row with its trigger and widget list read.
 *
 * [pagesJson] holds the state's page and title (T-81), read and written only through [StatePages].
 * [widgetIds] are the `widgets.widgetId` stored in `widgetsJson` (a JSON array of strings; anything else
 * gives an empty list). Since T-82 they are only a fallback: [ScreenStateWidgets.effectiveIds] reads the
 * widgets placed on the state's page first.
 */
data class ScreenState(
    val id: String,
    val name: String,
    val trigger: StateTrigger = StateTrigger.Manual,
    val priority: Int = 0,
    val displayMode: DisplayMode = DisplayMode.FULL_REPLACE,
    val wallpaperId: Int = 0,
    val accentColor: Long = 0xFFBB86FC,
    val lockScreenOnSuspend: LockScreenSuspendBehavior = LockScreenSuspendBehavior.REVERT_TO_DEFAULT,
    val widgetIds: List<String> = emptyList(),
    val pagesJson: String = "[]",
    /** Look of the launcher while the state is shown (T-110); null: the global style of the settings. */
    val launcherStyle: LauncherStyle? = null,
) {
    fun toEntity(): ScreenStateEntity = ScreenStateEntity(
        id = id,
        name = name,
        wallpaperId = wallpaperId,
        lockScreenOnSuspend = lockScreenOnSuspend,
        accentColor = accentColor,
        triggerJson = StateTriggerCodec.encode(trigger),
        pagesJson = pagesJson,
        widgetsJson = JsonArrayOfStrings.encode(widgetIds),
        displayMode = displayMode,
        priority = priority,
        launcherStyle = launcherStyle?.name,
    )

    companion object {
        fun fromEntity(entity: ScreenStateEntity): ScreenState = ScreenState(
            id = entity.id,
            name = entity.name,
            trigger = StateTriggerCodec.decode(entity.triggerJson),
            priority = entity.priority,
            displayMode = entity.displayMode,
            wallpaperId = entity.wallpaperId,
            accentColor = entity.accentColor,
            lockScreenOnSuspend = entity.lockScreenOnSuspend,
            widgetIds = JsonArrayOfStrings.decode(entity.widgetsJson),
            pagesJson = entity.pagesJson,
            // An unknown name (style removed later) falls back to the global style.
            launcherStyle = LauncherStyle.entries.firstOrNull { it.name == entity.launcherStyle },
        )
    }
}

internal object JsonArrayOfStrings {
    fun encode(values: List<String>): String =
        com.google.gson.JsonArray().apply { values.forEach(::add) }.toString()

    fun decode(json: String): List<String> = try {
        val root = JsonParser.parseString(json)
        if (!root.isJsonArray) {
            emptyList()
        } else {
            root.asJsonArray.mapNotNull { e -> e.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString }
        }
    } catch (e: JsonParseException) {
        emptyList()
    }
}
