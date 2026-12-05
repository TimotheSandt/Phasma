package com.phasma.launcher.widgets.official

import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.health.HealthFormat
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

    /**
     * On / off switch; stored as `true` or absent. With [default] true (a switch on until turned
     * off, T-113), absent reads as on and only `false` is stored.
     */
    data class Toggle(override val key: String, override val label: String, val default: Boolean = false) : SettingField {
        fun isOn(values: Map<String, String>): Boolean = values[key]?.let { it == "true" } ?: default

        /** [values] with the switch set to [on]: the default value is not stored. */
        fun set(values: Map<String, String>, on: Boolean): Map<String, String> =
            if (on == default) values - key else values + (key to on.toString())
    }

    /** One of [options] (value to label); the first one by default. */
    data class Choice(override val key: String, override val label: String, val options: List<Pair<String, String>>) : SettingField

    /** Time zones picked from the list (comma-separated ids). */
    data class Zones(override val key: String, override val label: String) : SettingField

    /** One time zone picked from the list; absent or empty: the phone's (T-125). */
    data class Zone(override val key: String, override val label: String) : SettingField

    /** Timer durations picked as chips (T-125), stored in minutes as [TimerState.parsePresets] reads them. */
    data class Durations(override val key: String, override val label: String) : SettingField

    /** A date and an optional time picked in calendars (T-125), stored as [Countdown.parse] reads them. */
    data class DateTime(override val key: String, override val label: String) : SettingField

    /** A whole number picked with − / + and a slider (T-125), from [min] to [max] by [step]; [default] when absent. */
    data class Number(
        override val key: String,
        override val label: String,
        val min: Long,
        val max: Long,
        val step: Long,
        val default: Long,
        val unit: String,
    ) : SettingField

    /** A place found by name (Open-Meteo geocoding) or « Ma position » (T-91); keys of [WeatherPlaceSetting]. */
    data class Place(override val label: String) : SettingField {
        override val key: String get() = WeatherPlaceSetting.NAME
    }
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
    const val GOAL = "goal"
    const val SOURCE = "source"
    const val DAYS = "days"
    const val COLUMN = "column"
    const val DRIVER = "driver"
    const val REPO = "repo"
    const val PROMPTS = "prompts"
    const val ROTATE = "rotate"

    fun fieldsFor(kind: OfficialWidgetKind): List<SettingField> = when (kind) {
        OfficialWidgetKind.CLOCK -> listOf(
            SettingField.Toggle(SECONDS, "Afficher les secondes"),
            SettingField.Choice(DATE_LINE, "Date", listOf("long" to "Jeudi 3 décembre", "short" to "jeu. 3 déc.", "none" to "Pas de date")),
            SettingField.Zone(ZONE, "Fuseau horaire"),
        )
        OfficialWidgetKind.ANALOG_CLOCK -> listOf(
            SettingField.Toggle(SECONDS, "Trotteuse (aiguille des secondes)"),
            SettingField.Zone(ZONE, "Fuseau horaire"),
        )
        OfficialWidgetKind.WORLD_CLOCK -> listOf(SettingField.Zones(ZONES, "Villes (${WorldClocks.MAX_ZONES} au plus)"))
        OfficialWidgetKind.TIMER -> listOf(
            SettingField.Durations(PRESETS, "Durées proposées (${SettingPickers.MAX_PRESETS} au plus)"),
        )
        OfficialWidgetKind.COUNTDOWN -> listOf(
            SettingField.Text(TITLE, "Nom", hint = "Ex. Vacances"),
            SettingField.DateTime(TARGET, "Date"),
        )
        OfficialWidgetKind.NOTE -> listOf(SettingField.Text(TEXT, "Note", multiline = true))
        OfficialWidgetKind.WEATHER, OfficialWidgetKind.WEATHER_WEEK -> listOf(SettingField.Place("Lieu"))
        OfficialWidgetKind.STEPS -> listOf(
            SettingField.Number(GOAL, "Objectif de pas par jour", 1_000, 100_000, 500, HealthFormat.DEFAULT_GOAL, "pas"),
            SettingField.Choice(SOURCE, "Source", listOf("auto" to "Health Connect", "sensor" to "Podomètre du téléphone")),
        )
        OfficialWidgetKind.F1_LIVE_TIMING -> listOf(
            SettingField.Choice(COLUMN, "Colonne", listOf("interval" to "Écart au précédent", "leader" to "Écart au leader", "best" to "Meilleur tour")),
        )
        OfficialWidgetKind.F1_LIVE_POINTS -> listOf(SettingField.Choice(COLUMN, "Championnat", listOf("drivers" to "Pilotes", "teams" to "Constructeurs")))
        OfficialWidgetKind.F1_LIVE_DRIVER -> listOf(SettingField.Text(DRIVER, "Pilote (code ou numéro)", hint = "Ex. LEC, VER ou 16 ; vide : le premier"))
        OfficialWidgetKind.GITHUB_INBOX -> listOf(SettingField.Choice(COLUMN, "Afficher", listOf("pulls" to "Pull requests", "issues" to "Issues assignées")))
        OfficialWidgetKind.GITHUB_REPO -> listOf(SettingField.Text(REPO, "Dépôt", hint = "propriétaire/nom, ex. TimotheSandt/Phasma"))
        OfficialWidgetKind.CLAUDE -> listOf(SettingField.Text(PROMPTS, "Questions enregistrées (une par ligne, 4 au plus)", multiline = true))
        OfficialWidgetKind.AGENDA -> listOf(SettingField.Choice(DAYS, "Période", listOf("7" to "7 jours", "1" to "Aujourd'hui", "3" to "3 jours", "14" to "14 jours")))
        OfficialWidgetKind.STACK -> WidgetStack.CANDIDATES.map { (kind, on) ->
            SettingField.Toggle(WidgetStack.keyOf(kind), kind.label, default = on)
        } + SettingField.Choice(ROTATE, "Défilement", listOf("8" to "Toutes les 8 s", "15" to "Toutes les 15 s", "0" to "Au doigt seulement"))
        OfficialWidgetKind.STEPS_WEEK -> listOf(SettingField.Number(GOAL, "Objectif de pas par jour", 1_000, 100_000, 500, HealthFormat.DEFAULT_GOAL, "pas"))
        else -> emptyList()
    }

    /** Every settings key the dialog of [kind] writes (a place writes several). */
    fun keysOf(kind: OfficialWidgetKind): Set<String> = fieldsFor(kind).flatMapTo(HashSet()) { field ->
        if (field is SettingField.Place) WeatherPlaceSetting.KEYS else setOf(field.key)
    }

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
        values[GOAL]?.takeIf { it.isNotBlank() }?.let { goal ->
            if (goal.trim().replace(" ", "").toLongOrNull()?.takeIf { it in 1_000..100_000 } == null) return "Objectif : un nombre de pas entre 1 000 et 100 000"
        }
        if (kind == OfficialWidgetKind.GITHUB_REPO && com.phasma.launcher.widgets.official.dev.GitHubParser.repo(values[REPO]) == null) {
            return "Dépôt : écrivez propriétaire/nom (ex. TimotheSandt/Phasma)"
        }
        if (kind == OfficialWidgetKind.WEATHER || kind == OfficialWidgetKind.WEATHER_WEEK) {
            if (WeatherPlaceSetting.read(values) == null) return "Choisissez une ville ou « Ma position »"
        }
        if (kind == OfficialWidgetKind.STACK && WidgetStack.children(values).isEmpty()) return "Gardez au moins un widget dans la pile"
        return null
    }

    /** Settings a new widget of [kind] needs before showing anything useful (opened at once). */
    fun needsSetupFirst(kind: OfficialWidgetKind, values: Map<String, String>): Boolean = when (kind) {
        OfficialWidgetKind.COUNTDOWN -> values[TARGET].isNullOrBlank()
        OfficialWidgetKind.WEATHER, OfficialWidgetKind.WEATHER_WEEK -> WeatherPlaceSetting.read(values) == null
        else -> false
    }

    /** Zone of a clock: the setting when valid, else [default]. */
    fun zoneOf(values: Map<String, String>, default: ZoneId): ZoneId =
        values[ZONE]?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: default
}

/** Place of a weather widget in its settings (T-91). Pure. */
object WeatherPlaceSetting {
    const val NAME = "place.name"
    const val LAT = "place.lat"
    const val LON = "place.lon"
    const val HERE = "place.here"
    val KEYS = setOf(NAME, LAT, LON, HERE)

    sealed interface Choice {
        data object Here : Choice
        data class Fixed(val place: com.phasma.launcher.widgets.official.weather.GeoPlace) : Choice
    }

    /** The stored choice, or null when none (or broken coordinates). */
    fun read(values: Map<String, String>): Choice? {
        if (values[HERE] == "true") return Choice.Here
        val name = values[NAME]?.takeIf { it.isNotBlank() } ?: return null
        val lat = values[LAT]?.toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return null
        val lon = values[LON]?.toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return null
        return Choice.Fixed(com.phasma.launcher.widgets.official.weather.GeoPlace(name, lat, lon))
    }

    fun write(choice: Choice): Map<String, String> = when (choice) {
        Choice.Here -> mapOf(HERE to "true")
        is Choice.Fixed -> mapOf(NAME to choice.place.name, LAT to choice.place.latitude.toString(), LON to choice.place.longitude.toString())
    }
}
