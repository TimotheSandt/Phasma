package com.phasma.launcher.widgets.official

import com.phasma.launcher.widgets.OfficialWidgetKind
import java.time.ZoneId

/** One field of an official widget's settings dialog (T-90). */
sealed interface SettingField {
    val key: String
    val label: String

    /** Free text; [hint] under the field; [multiline] for a note. */
    data class Text(
        override val key: String,
        override val label: String,
        val hint: String = "",
        val multiline: Boolean = false,
        val secret: Boolean = false,
    ) : SettingField

    /** On / off switch; stored as `true` or absent. */
    data class Toggle(override val key: String, override val label: String) : SettingField

    /** One of [options] (value to label); the first one by default. */
    data class Choice(override val key: String, override val label: String, val options: List<Pair<String, String>>) : SettingField

    /** Time zones picked from the list (comma-separated ids). */
    data class Zones(override val key: String, override val label: String) : SettingField
}

/**
 * Settings of each official widget kind and their validation (T-90). Pure, tested on the JVM: the
 * dialog only draws [fieldsFor] and shows the message of [validate].
 */
object OfficialSettingsSpec {

    const val TITLE = "title"
    const val SECONDS = "seconds"
    const val DATE_LINE = "dateLine"
    const val ZONE = "zone"
    const val ZONES = "zones"
    const val PRESETS = "presets"
    const val TARGET = "target"
    const val TEXT = "text"

    fun fieldsFor(kind: OfficialWidgetKind): List<SettingField> = when (kind) {
        OfficialWidgetKind.CLOCK -> listOf(
            SettingField.Toggle(SECONDS, "Afficher les secondes"),
            SettingField.Choice(DATE_LINE, "Date", listOf("long" to "Jeudi 3 décembre", "short" to "jeu. 3 déc.", "none" to "Pas de date")),
            SettingField.Text(ZONE, "Fuseau horaire (vide : celui du téléphone)", hint = "Ex. Europe/Paris"),
        )
        OfficialWidgetKind.ANALOG_CLOCK -> listOf(
            SettingField.Toggle(SECONDS, "Trotteuse (aiguille des secondes)"),
            SettingField.Text(ZONE, "Fuseau horaire (vide : celui du téléphone)", hint = "Ex. Asia/Tokyo"),
        )
        OfficialWidgetKind.WORLD_CLOCK -> listOf(SettingField.Zones(ZONES, "Villes (${WorldClocks.MAX_ZONES} au plus)"))
        OfficialWidgetKind.TIMER -> listOf(
            SettingField.Text(PRESETS, "Durées proposées, en minutes", hint = "Ex. 1, 3, 5, 10, 25 (0.5 = 30 s)"),
        )
        OfficialWidgetKind.COUNTDOWN -> listOf(
            SettingField.Text(TITLE, "Nom", hint = "Ex. Vacances"),
            SettingField.Text(TARGET, "Date", hint = "AAAA-MM-JJ ou JJ/MM/AAAA, heure facultative : 2027-07-14 18:30"),
        )
        OfficialWidgetKind.NOTE -> listOf(SettingField.Text(TEXT, "Note", multiline = true))
        else -> emptyList()
    }

    /** Every settings key the dialog of [kind] writes. */
    fun keysOf(kind: OfficialWidgetKind): Set<String> = fieldsFor(kind).mapTo(HashSet()) { it.key }

    /** Message of the first invalid value of [values] for [kind], or null when they can be saved. */
    fun validate(kind: OfficialWidgetKind, values: Map<String, String>): String? {
        values[ZONE]?.takeIf { it.isNotBlank() }?.let { zone ->
            if (runCatching { ZoneId.of(zone.trim()) }.isFailure) return "Fuseau inconnu : « ${zone.trim()} » (ex. Europe/Paris)"
        }
        if (kind == OfficialWidgetKind.COUNTDOWN) {
            val target = values[TARGET].orEmpty()
            if (target.isBlank()) return "Indiquez une date"
            if (Countdown.parse(target, ZoneId.of("UTC")) == null) return "Date illisible : écrivez 2027-07-14 ou 14/07/2027, puis l'heure (18:30) si besoin"
        }
        if (kind == OfficialWidgetKind.TIMER) {
            val text = values[PRESETS].orEmpty()
            if (text.isNotBlank() && TimerState.parsePresets(text) == TimerState.DEFAULT_PRESETS &&
                text.split(',', ';', ' ').none { it.trim().replace(',', '.').toDoubleOrNull() != null }
            ) return "Écrivez des minutes séparées par des virgules (ex. 1, 5, 10)"
        }
        return null
    }

    /** Settings a new widget of [kind] needs before showing anything useful (opened at once). */
    fun needsSetupFirst(kind: OfficialWidgetKind, values: Map<String, String>): Boolean = when (kind) {
        OfficialWidgetKind.COUNTDOWN -> values[TARGET].isNullOrBlank()
        else -> false
    }

    /** Zone of a clock: the setting when valid, else [default]. */
    fun zoneOf(values: Map<String, String>, default: ZoneId): ZoneId =
        values[ZONE]?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: default
}
