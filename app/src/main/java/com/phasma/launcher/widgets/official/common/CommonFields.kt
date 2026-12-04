package com.phasma.launcher.widgets.official.common

import com.phasma.launcher.widgets.FieldValueType
import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.OfficialField
import com.phasma.launcher.widgets.official.OfficialFields
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime

/**
 * Fields of the common widgets (T-130 to T-136) for the Screen State conditions, and the values
 * they publish. Same rules as [OfficialFields]: yes / no values are `oui` / `non`, numbers plain.
 * Pure, tested on the JVM.
 */
object CommonFields {
    private fun yn(b: Boolean) = if (b) OfficialFields.YES else OfficialFields.NO
    private val BOOL = FieldValueType.Bool(OfficialFields.YES, OfficialFields.NO)

    fun fieldsFor(kind: OfficialWidgetKind): List<OfficialField> = when (kind) {
        OfficialWidgetKind.DATE -> listOf(
            OfficialField("weekday", "Jour de la semaine", FieldValueType.Choice(DateFacts.WEEKDAYS)),
            OfficialField("weekend", "Week-end", BOOL),
            OfficialField("holiday", "Jour férié", BOOL),
            OfficialField("holiday_name", "Nom du jour férié"),
            OfficialField("day", "Jour du mois", FieldValueType.Number("")),
            OfficialField("month", "Mois", FieldValueType.Choice(DateFacts.MONTHS)),
        )
        OfficialWidgetKind.PROGRESS -> listOf(
            OfficialField("year_percent", "Année écoulée", FieldValueType.Number("%")),
            OfficialField("day_percent", "Journée écoulée", FieldValueType.Number("%")),
            OfficialField("week", "Numéro de semaine", FieldValueType.Number("")),
        )
        OfficialWidgetKind.SUN -> listOf(
            OfficialField("is_day", "Il fait jour", BOOL),
            OfficialField("golden_hour", "Heure dorée", BOOL),
            OfficialField("minutes_to_sunset", "Temps avant le coucher", FieldValueType.Number("min")),
            OfficialField("minutes_to_sunrise", "Temps avant le lever", FieldValueType.Number("min")),
        )
        OfficialWidgetKind.FOCUS -> listOf(
            OfficialField("focus_running", "Focus en cours", BOOL),
            OfficialField("phase", "Phase", FieldValueType.Choice(FocusState.Phase.entries.map { it.label })),
            OfficialField("minutes_left", "Temps restant", FieldValueType.Number("min")),
            OfficialField("sessions_today", "Séances du jour", FieldValueType.Number("")),
        )
        OfficialWidgetKind.DEVICE_INFO -> listOf(
            OfficialField("free_storage_gb", "Stockage libre", FieldValueType.Number("Go")),
            OfficialField("storage_percent", "Stockage utilisé", FieldValueType.Number("%")),
            OfficialField("ram_percent", "Mémoire utilisée", FieldValueType.Number("%")),
            OfficialField("uptime_hours", "Allumé depuis", FieldValueType.Number("h")),
        )
        OfficialWidgetKind.CONNECTION -> listOf(
            OfficialField("connected", "Connecté", BOOL),
            OfficialField("network_type", "Type de réseau", FieldValueType.Choice(ConnectionInfo.NetType.entries.map { it.label })),
            OfficialField("metered", "Réseau limité", BOOL),
            OfficialField("vpn", "VPN actif", BOOL),
            OfficialField("airplane", "Mode avion", BOOL),
        )
        OfficialWidgetKind.QUICK_SETTINGS -> listOf(
            OfficialField("torch_on", "Lampe allumée", BOOL),
            OfficialField("dnd_on", "Ne pas déranger", BOOL),
            OfficialField("ringer", "Sonnerie", FieldValueType.Choice(Ringer.entries.map { it.label })),
            OfficialField("rotation", "Rotation auto", BOOL),
        )
        OfficialWidgetKind.COMPASS -> listOf(
            OfficialField("direction", "Direction", FieldValueType.Choice(Compass.DIRECTIONS)),
            OfficialField("heading", "Cap", FieldValueType.Number("°")),
        )
        OfficialWidgetKind.SCREEN_TIME -> listOf(
            OfficialField("screen_minutes", "Temps d'écran du jour", FieldValueType.Number("min")),
            OfficialField("unlocks", "Déverrouillages du jour", FieldValueType.Number("")),
            OfficialField("longest_break_minutes", "Plus longue pause", FieldValueType.Number("min")),
        )
        OfficialWidgetKind.MOBILE_DATA -> listOf(
            OfficialField("mobile_today_mb", "Données du jour", FieldValueType.Number("Mo")),
            OfficialField("mobile_period_gb", "Données de la période", FieldValueType.Number("Go")),
            OfficialField("limit_percent", "Forfait consommé", FieldValueType.Number("%")),
            OfficialField("over_limit", "Forfait dépassé", BOOL),
        )
        OfficialWidgetKind.TOP_APPS -> listOf(
            OfficialField("top_app", "App la plus utilisée"),
            OfficialField("top_app_minutes", "Temps sur cette app", FieldValueType.Number("min")),
        )
        OfficialWidgetKind.NOW_PLAYING -> listOf(
            OfficialField("media_playing", "Musique en lecture", BOOL),
            OfficialField("media_title", "Titre"),
            OfficialField("media_artist", "Artiste"),
            OfficialField("media_app", "App de lecture"),
        )
        OfficialWidgetKind.TODO -> listOf(
            OfficialField("todo_left", "Tâches à faire", FieldValueType.Number("")),
            OfficialField("todo_done", "Tâches faites", FieldValueType.Number("")),
            OfficialField("todo_all_done", "Tout est fait", BOOL),
        )
        OfficialWidgetKind.HABITS -> listOf(
            OfficialField("habits_done_today", "Habitudes faites aujourd'hui", FieldValueType.Number("")),
            OfficialField("habits_left_today", "Habitudes restantes", FieldValueType.Number("")),
            OfficialField("habits_all_done", "Toutes faites aujourd'hui", BOOL),
        )
        OfficialWidgetKind.COUNTER -> listOf(
            OfficialField("count", "Valeur du compteur", FieldValueType.Number("")),
            OfficialField("goal_reached", "Objectif atteint", BOOL),
        )
        OfficialWidgetKind.DAYS_SINCE -> listOf(
            OfficialField("days_since", "Jours écoulés", FieldValueType.Number("j")),
        )
        OfficialWidgetKind.AIR -> listOf(
            OfficialField("aqi", "Indice de qualité de l'air", FieldValueType.Number("")),
            OfficialField("aqi_level", "Qualité de l'air", FieldValueType.Choice(AirQuality.AQI_LEVELS)),
            OfficialField("uv_index", "Indice UV", FieldValueType.Number("")),
            OfficialField("pollen_level", "Pollen", FieldValueType.Choice(AirQuality.POLLEN_LEVELS)),
        )
        OfficialWidgetKind.EXCHANGE -> listOf(
            OfficialField("rate", "Taux du jour", FieldValueType.Number("")),
            OfficialField("change_30d", "Variation sur 30 jours", FieldValueType.Number("%")),
        )
        OfficialWidgetKind.CRYPTO -> listOf(
            OfficialField("price", "Prix de la première", FieldValueType.Number("")),
            OfficialField("change_24h", "Variation sur 24 h", FieldValueType.Number("%")),
        )
        OfficialWidgetKind.RSS -> listOf(
            OfficialField("latest_title", "Dernier titre"),
        )
        OfficialWidgetKind.LED_BOARD -> listOf(
            OfficialField("led_text", "Texte affiché"),
        )
        OfficialWidgetKind.DICE -> listOf(
            OfficialField("dice_total", "Dernier lancer (total)", FieldValueType.Number("")),
            OfficialField("coin", "Pile ou face", FieldValueType.Choice(listOf("Pile", "Face"))),
        )
        OfficialWidgetKind.SNAKE -> listOf(
            OfficialField("snake_best", "Record au serpent", FieldValueType.Number("")),
        )
        else -> emptyList()
    }

    fun date(date: LocalDate): Map<String, String> {
        val f = DateFacts.of(date)
        return mapOf(
            "weekday" to f.weekday,
            "weekend" to yn(f.weekend),
            "holiday" to yn(f.holiday != null),
            "holiday_name" to f.holiday.orEmpty(),
            "day" to date.dayOfMonth.toString(),
            "month" to f.month,
        )
    }

    fun progress(now: LocalDateTime): Map<String, String> {
        val p = TimeProgress.at(now)
        return mapOf(
            "year_percent" to TimeProgress.percent(p.year).toString(),
            "day_percent" to TimeProgress.percent(p.day).toString(),
            "week" to DateFacts.of(now.toLocalDate()).week.toString(),
        )
    }

    /**
     * Sun fields at [now] from today's and tomorrow's [SunDay] (after sunset, the next rise is
     * tomorrow's). A time the sun does not reach (polar day or night) is left out.
     */
    fun sun(today: SunDay, tomorrow: SunDay, now: ZonedDateTime): Map<String, String> = buildMap {
        put("is_day", yn(today.isDay(now)))
        put("golden_hour", yn(today.golden(now)))
        today.sunset?.takeIf { it.isAfter(now) }?.let { put("minutes_to_sunset", minutes(now, it)) }
        val rise = today.sunrise?.takeIf { it.isAfter(now) } ?: tomorrow.sunrise
        rise?.let { put("minutes_to_sunrise", minutes(now, it)) }
    }

    fun focus(state: FocusState, now: Long, today: LocalDate): Map<String, String> {
        val v = state.at(now, today)
        return mapOf(
            "focus_running" to yn(v.running && v.phase == FocusState.Phase.WORK),
            "phase" to v.phase.label,
            "minutes_left" to ((v.leftMillis + 59_999) / 60_000).toString(),
            "sessions_today" to v.sessionsToday.toString(),
        )
    }

    fun device(s: DeviceStats): Map<String, String> = mapOf(
        "free_storage_gb" to DeviceStats.gbPlain(s.storageFree),
        "storage_percent" to s.storageUsedPercent.toString(),
        "ram_percent" to s.ramUsedPercent.toString(),
        "uptime_hours" to s.uptimeHours.toString(),
    )

    fun connection(c: ConnectionInfo): Map<String, String> = mapOf(
        "connected" to yn(c.connected),
        "network_type" to c.type.label,
        "metered" to yn(c.metered),
        "vpn" to yn(c.vpn),
        "airplane" to yn(c.airplane),
    )

    fun quick(q: QuickState): Map<String, String> = mapOf(
        "torch_on" to yn(q.torch),
        "dnd_on" to yn(q.dnd),
        "ringer" to q.ringer.label,
        "rotation" to yn(q.rotation),
    )

    fun compass(heading: Float): Map<String, String> = mapOf(
        "direction" to Compass.direction(heading),
        "heading" to Compass.normalize(heading).toInt().toString(),
    )

    fun screenTime(day: UsageDay): Map<String, String> = mapOf(
        "screen_minutes" to day.screenMinutes.toString(),
        "unlocks" to day.unlocks.toString(),
        "longest_break_minutes" to (day.longestBreakMillis / 60_000).toString(),
    )

    /** Mobile data fields; the limit ones only with a [limit]. */
    fun mobileData(todayBytes: Long, periodBytes: Long, limit: Long?): Map<String, String> = buildMap {
        put("mobile_today_mb", MobileData.megabytes(todayBytes))
        put("mobile_period_gb", MobileData.gigabytesPlain(periodBytes))
        if (limit != null) {
            put("limit_percent", (periodBytes * 100 / limit).toString())
            put("over_limit", yn(periodBytes >= limit))
        }
    }

    /** Top app fields from its [label] (empty day: none). */
    fun topApp(label: String?, millis: Long): Map<String, String> =
        if (label == null) emptyMap() else mapOf("top_app" to label, "top_app_minutes" to (millis / 60_000).toString())

    /** Media fields; with nothing to show, only « Musique en lecture » (non). */
    fun nowPlaying(now: NowPlaying?, appLabel: String?): Map<String, String> =
        if (now == null) mapOf("media_playing" to yn(false))
        else mapOf("media_playing" to yn(now.playing), "media_title" to now.title, "media_artist" to now.artist, "media_app" to appLabel.orEmpty())

    fun todo(items: List<TodoItem>): Map<String, String> {
        val left = items.count { !it.done }
        return mapOf("todo_left" to left.toString(), "todo_done" to (items.size - left).toString(), "todo_all_done" to yn(items.isNotEmpty() && left == 0))
    }

    fun habits(names: List<String>, log: Map<String, Set<LocalDate>>, today: LocalDate): Map<String, String> {
        val done = names.count { today in log[it].orEmpty() }
        return mapOf(
            "habits_done_today" to done.toString(),
            "habits_left_today" to (names.size - done).toString(),
            "habits_all_done" to yn(names.isNotEmpty() && done == names.size),
        )
    }

    /** Counter fields; « Objectif atteint » only with a [goal]. */
    fun counter(value: Int, goal: Int?): Map<String, String> = buildMap {
        put("count", value.toString())
        if (goal != null) put("goal_reached", yn(value >= goal))
    }

    fun daysSince(days: Long): Map<String, String> = mapOf("days_since" to days.toString())

    fun air(air: AirQuality): Map<String, String> = buildMap {
        air.aqi?.let { put("aqi", it.toString()); put("aqi_level", AirQuality.aqiLevel(it)) }
        air.uv?.let { put("uv_index", "%.1f".format(java.util.Locale.ROOT, it)) }
        put("pollen_level", AirQuality.pollenLevel(air.topPollen?.second))
    }

    /** Rate of the first currency and its change over [history] (left out with too few days). */
    fun exchange(rate: Double?, history: List<Double>): Map<String, String> = buildMap {
        rate?.let { put("rate", "%.4f".format(java.util.Locale.ROOT, it)) }
        Rates.changePercent(history)?.takeIf { history.size > 1 }?.let { put("change_30d", "%.1f".format(java.util.Locale.ROOT, it)) }
    }

    fun crypto(first: CryptoPrices.Coin?): Map<String, String> = buildMap {
        first ?: return@buildMap
        put("price", "%.2f".format(java.util.Locale.ROOT, first.price))
        first.change24h?.let { put("change_24h", "%.1f".format(java.util.Locale.ROOT, it)) }
    }

    fun rss(feed: FeedParser.Feed): Map<String, String> = feed.items.firstOrNull()?.let { mapOf("latest_title" to it.title) }.orEmpty()

    fun led(text: String): Map<String, String> = mapOf("led_text" to text)

    /** The last throw: its total, or « Pile » / « Face » for a coin. */
    fun dice(mode: Dice.Mode, values: List<Int>): Map<String, String> =
        if (mode == Dice.Mode.COIN) mapOf("coin" to Dice.text(mode, values)) else mapOf("dice_total" to values.sum().toString())

    fun snake(best: Int): Map<String, String> = mapOf("snake_best" to best.toString())

    private fun minutes(from: ZonedDateTime, to: ZonedDateTime): String =
        java.time.Duration.between(from, to).toMinutes().coerceAtLeast(0).toString()
}
