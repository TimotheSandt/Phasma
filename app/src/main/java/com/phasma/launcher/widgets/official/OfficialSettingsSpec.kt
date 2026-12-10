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

    /**
     * A date and an optional time picked in calendars (T-125), stored as [Countdown.parse] reads
     * them; a date alone without [withTime] (T-126).
     */
    data class DateTime(override val key: String, override val label: String, val withTime: Boolean = true) : SettingField

    /**
     * A whole number picked with − / + and a slider (T-125), from [min] to [max] by [step]; [default]
     * when absent. With [none], absent means no value (« Sans limite »), offered as a chip (T-126).
     */
    data class Number(
        override val key: String,
        override val label: String,
        val min: Long,
        val max: Long,
        val step: Long,
        val default: Long,
        val unit: String,
        val none: String? = null,
    ) : SettingField

    /**
     * Some of [options] (value to label) picked as chips (T-126), stored comma-separated in the
     * order picked, as [SettingPickers.picks] reads them; [max] at most, and with one, a touch
     * replaces the pick.
     */
    data class Picks(override val key: String, override val label: String, val options: List<Pair<String, String>>, val max: Int) : SettingField

    /** Short names typed one per line (T-126), [max] at most, stored comma-separated ([SettingPickers.writeNames]). */
    data class Names(override val key: String, override val label: String, val max: Int, val placeholder: String) : SettingField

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
    const val SHOW_YEAR = "show.year"
    const val SHOW_MONTH = "show.month"
    const val SHOW_WEEK = "show.week"
    const val SHOW_DAY = "show.day"
    const val FOCUS_WORK = "focus.work"
    const val FOCUS_BREAK = "focus.break"
    const val PATTERN = "pattern"
    const val DATA_LIMIT = "data.limit"
    const val DATA_DAY = "data.day"
    const val PHOTO_URIS = "photo.uris"
    const val PHOTO_PERIOD = "photo.period"
    const val CONTACT_ACTION = "contact.action"
    const val SEARCH_ENGINE = "search.engine"
    const val TODO_ITEMS = "todo.items"
    const val HABITS = "habits.names"
    const val HABITS_LOG = "habits.log"
    const val COUNTER_STEP = "counter.step"
    const val COUNTER_GOAL = "counter.goal"
    const val COUNTER_DAILY = "counter.daily"
    const val FX_FROM = "fx.from"
    const val FX_TO = "fx.to"
    const val CRYPTO_COINS = "crypto.coins"
    const val CRYPTO_CURRENCY = "crypto.currency"
    const val RSS_URL = "rss.url"
    const val WIKI_MODE = "wiki.mode"
    const val LED_TEXT = "led.text"
    const val LED_SPEED = "led.speed"
    const val DICE_MODE = "dice.mode"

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
        // T-130.
        OfficialWidgetKind.SUN, OfficialWidgetKind.AIR -> listOf(SettingField.Place("Lieu"))
        OfficialWidgetKind.PROGRESS -> listOf(
            SettingField.Toggle(SHOW_YEAR, "Année", default = true),
            SettingField.Toggle(SHOW_MONTH, "Mois", default = true),
            SettingField.Toggle(SHOW_WEEK, "Semaine", default = true),
            SettingField.Toggle(SHOW_DAY, "Jour", default = true),
        )
        OfficialWidgetKind.FOCUS -> listOf(
            SettingField.Number(FOCUS_WORK, "Travail", 1, 180, 1, com.phasma.launcher.widgets.official.common.FocusState.DEFAULT_WORK.toLong(), "min"),
            SettingField.Number(FOCUS_BREAK, "Pause", 1, 180, 1, com.phasma.launcher.widgets.official.common.FocusState.DEFAULT_BREAK.toLong(), "min"),
        )
        OfficialWidgetKind.BREATH -> listOf(
            SettingField.Choice(PATTERN, "Respiration", com.phasma.launcher.widgets.official.common.BreathPattern.entries.map { it.name to it.label }),
        )
        OfficialWidgetKind.MOBILE_DATA -> listOf(
            SettingField.Number(DATA_LIMIT, "Forfait", 1, 500, 1, 20, "Go", none = "Sans limite"),
            SettingField.Number(DATA_DAY, "Jour de renouvellement", 1, 28, 1, 1, "du mois"),
        )
        OfficialWidgetKind.PHOTO -> listOf(
            SettingField.Choice(PHOTO_PERIOD, "Changer de photo", com.phasma.launcher.widgets.official.common.PhotoRotation.Period.entries.map { it.name to it.label }),
        )
        OfficialWidgetKind.CONTACTS -> listOf(
            SettingField.Choice(CONTACT_ACTION, "Au toucher", com.phasma.launcher.widgets.official.common.ContactFace.Action.entries.map { it.name to it.label }),
        )
        OfficialWidgetKind.SEARCH -> listOf(
            SettingField.Choice(SEARCH_ENGINE, "Moteur de recherche", com.phasma.launcher.widgets.official.common.SearchEngine.entries.map { it.name to it.label }),
        )
        OfficialWidgetKind.HABITS -> listOf(
            SettingField.Names(HABITS, "Habitudes", com.phasma.launcher.widgets.official.common.HabitLog.MAX_HABITS, "Ex. Sport"),
        )
        OfficialWidgetKind.COUNTER -> listOf(
            SettingField.Text(TITLE, "Nom", hint = "Ex. Verres d'eau"),
            SettingField.Number(COUNTER_GOAL, "Objectif", 1, 1_000, 1, 8, "", none = "Sans objectif"),
            SettingField.Number(COUNTER_STEP, "Pas", 1, 100, 1, 1, ""),
            SettingField.Toggle(COUNTER_DAILY, "Remettre à zéro chaque jour", default = true),
        )
        OfficialWidgetKind.DAYS_SINCE -> listOf(
            SettingField.Text(TITLE, "Depuis quoi", hint = "Ex. Sans cigarette"),
            SettingField.DateTime(TARGET, "Date de départ", withTime = false),
        )
        OfficialWidgetKind.EXCHANGE -> listOf(
            SettingField.Picks(FX_FROM, "Monnaie de départ", com.phasma.launcher.widgets.official.common.Rates.CURRENCIES, max = 1),
            SettingField.Picks(FX_TO, "Monnaies à afficher (quatre au plus)", com.phasma.launcher.widgets.official.common.Rates.CURRENCIES, max = 4),
        )
        OfficialWidgetKind.CRYPTO -> listOf(
            SettingField.Picks(CRYPTO_COINS, "Cryptomonnaies (cinq au plus)", com.phasma.launcher.widgets.official.common.CryptoPrices.COINS, max = 5),
            SettingField.Choice(CRYPTO_CURRENCY, "Prix en", listOf("eur" to "Euros", "usd" to "Dollars")),
        )
        OfficialWidgetKind.RSS -> listOf(
            SettingField.Text(RSS_URL, "Adresse du fil", hint = "https://… (RSS ou Atom)"),
        )
        OfficialWidgetKind.WIKI -> listOf(
            SettingField.Choice(WIKI_MODE, "Afficher", com.phasma.launcher.widgets.official.common.Wiki.Mode.entries.map { it.name to it.label }),
        )
        // T-136.
        OfficialWidgetKind.LED_BOARD -> listOf(
            SettingField.Text(LED_TEXT, "Texte", hint = "Vide : l'heure. {heure}, {date} et {jour} restent à jour"),
            SettingField.Choice(LED_SPEED, "Défilement", com.phasma.launcher.widgets.official.common.LedText.Speed.entries.map { it.name to it.label }),
        )
        OfficialWidgetKind.DICE -> listOf(
            SettingField.Choice(DICE_MODE, "Lancer", com.phasma.launcher.widgets.official.common.Dice.Mode.entries.map { it.name to it.label }),
        )
        else -> emptyList()
    }

    /** Every settings key the dialog of [kind] writes (a place writes several). */
    fun keysOf(kind: OfficialWidgetKind): Set<String> = fieldsFor(kind).flatMapTo(HashSet()) { field ->
        if (field is SettingField.Place) WeatherPlaceSetting.KEYS else setOf(field.key)
    }

    /** Message of the first invalid value of [values] for [kind], or null when they can be saved. */
    fun validate(kind: OfficialWidgetKind, values: Map<String, String>): String? {
        values[ZONE]?.takeIf { it.isNotBlank() }?.let { zone ->
            if (runCatching { ZoneId.of(zone.trim()) }.isFailure) return "Fuseau inconnu : « ${zone.trim()} », choisissez une ville"
        }
        if (kind == OfficialWidgetKind.COUNTDOWN) {
            val target = values[TARGET].orEmpty()
            if (target.isBlank()) return "Choisissez une date"
            if (Countdown.parse(target, ZoneId.of("UTC")) == null) return "Date illisible : choisissez-la à nouveau"
        }
        if (kind == OfficialWidgetKind.TIMER) {
            val text = values[PRESETS].orEmpty()
            if (text.isNotBlank() && TimerState.parsePresets(text) == TimerState.DEFAULT_PRESETS &&
                text.split(',', ';', ' ').none { it.trim().replace(',', '.').toDoubleOrNull() != null }
            ) return "Durées illisibles : cochez-les à nouveau"
        }
        values[GOAL]?.takeIf { it.isNotBlank() }?.let { goal ->
            if (goal.trim().replace(" ", "").toLongOrNull()?.takeIf { it in 1_000..100_000 } == null) return "Objectif : entre 1 000 et 100 000 pas, réglez-le à nouveau"
        }
        if (kind == OfficialWidgetKind.GITHUB_REPO && com.phasma.launcher.widgets.official.dev.GitHubParser.repo(values[REPO]) == null) {
            return "Dépôt : écrivez propriétaire/nom (ex. TimotheSandt/Phasma)"
        }
        if (kind == OfficialWidgetKind.FOCUS) {
            for (key in listOf(FOCUS_WORK, FOCUS_BREAK)) {
                val text = values[key]?.trim().orEmpty()
                if (text.isNotEmpty() && text.toIntOrNull()?.takeIf { it in 1..180 } == null) return "Durées : entre 1 et 180 minutes, réglez-les à nouveau"
            }
        }
        if (kind == OfficialWidgetKind.MOBILE_DATA) {
            val limit = values[DATA_LIMIT]?.trim().orEmpty()
            if (limit.isNotEmpty() && com.phasma.launcher.widgets.official.common.MobileData.limitBytes(limit) == null) return "Forfait illisible : réglez-le à nouveau"
            val day = values[DATA_DAY]?.trim().orEmpty()
            if (day.isNotEmpty() && day.toIntOrNull()?.takeIf { it in 1..28 } == null) return "Renouvellement : un jour entre 1 et 28, réglez-le à nouveau"
        }
        if (kind == OfficialWidgetKind.HABITS && com.phasma.launcher.widgets.official.common.HabitLog.names(values[HABITS]).isEmpty()) {
            return "Nommez au moins une habitude"
        }
        if (kind == OfficialWidgetKind.COUNTER) {
            for (key in listOf(COUNTER_GOAL, COUNTER_STEP)) {
                val text = values[key]?.trim().orEmpty()
                if (text.isNotEmpty() && com.phasma.launcher.widgets.official.common.CounterState.number(text, null) == null) return "Objectif et pas illisibles : réglez-les à nouveau"
            }
        }
        if (kind == OfficialWidgetKind.DAYS_SINCE) {
            val target = values[TARGET].orEmpty()
            if (target.isBlank()) return "Choisissez une date"
            val date = Countdown.parse(target, ZoneId.of("UTC"))?.at?.toLocalDate() ?: return "Date illisible : choisissez-la à nouveau"
            if (date.isAfter(java.time.LocalDate.now().plusDays(1))) return "La date de départ est dans le futur : choisissez-en une autre"
        }
        if (kind == OfficialWidgetKind.EXCHANGE) {
            for (key in listOf(FX_FROM, FX_TO)) {
                val text = values[key]?.trim().orEmpty()
                if (text.isNotEmpty() && com.phasma.launcher.widgets.official.common.Rates.codes(text).isEmpty()) return "Monnaies illisibles : choisissez-les à nouveau"
            }
        }
        if (kind == OfficialWidgetKind.CRYPTO) {
            val text = values[CRYPTO_COINS]?.trim().orEmpty()
            if (text.isNotEmpty() && com.phasma.launcher.widgets.official.common.CryptoPrices.ids(text).isEmpty()) return "Cryptomonnaies illisibles : choisissez-les à nouveau"
        }
        if (kind == OfficialWidgetKind.LED_BOARD && values[LED_TEXT].orEmpty().trim().length > com.phasma.launcher.widgets.official.common.LedText.MAX_LENGTH) {
            return "Texte : ${com.phasma.launcher.widgets.official.common.LedText.MAX_LENGTH} caractères au plus"
        }
        if (kind == OfficialWidgetKind.RSS && !com.phasma.launcher.widgets.official.common.FeedParser.validUrl(values[RSS_URL])) {
            return "Adresse : un lien https:// vers le fil"
        }
        if (kind == OfficialWidgetKind.PROGRESS && listOf(SHOW_YEAR, SHOW_MONTH, SHOW_WEEK, SHOW_DAY).all { values[it] == "false" }) {
            return "Gardez au moins une ligne"
        }
        if (kind == OfficialWidgetKind.WEATHER || kind == OfficialWidgetKind.WEATHER_WEEK || kind == OfficialWidgetKind.SUN || kind == OfficialWidgetKind.AIR) {
            if (WeatherPlaceSetting.read(values) == null) return "Choisissez une ville ou « Ma position »"
        }
        if (kind == OfficialWidgetKind.STACK && WidgetStack.children(values).isEmpty()) return "Gardez au moins un widget dans la pile"
        return null
    }

    /** Settings a new widget of [kind] needs before showing anything useful (opened at once). */
    fun needsSetupFirst(kind: OfficialWidgetKind, values: Map<String, String>): Boolean = when (kind) {
        OfficialWidgetKind.COUNTDOWN, OfficialWidgetKind.DAYS_SINCE -> values[TARGET].isNullOrBlank()
        OfficialWidgetKind.HABITS -> values[HABITS].isNullOrBlank()
        OfficialWidgetKind.WEATHER, OfficialWidgetKind.WEATHER_WEEK, OfficialWidgetKind.SUN, OfficialWidgetKind.AIR -> WeatherPlaceSetting.read(values) == null
        OfficialWidgetKind.RSS -> values[RSS_URL].isNullOrBlank()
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
