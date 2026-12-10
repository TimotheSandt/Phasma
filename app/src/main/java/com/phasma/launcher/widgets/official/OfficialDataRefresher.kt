package com.phasma.launcher.widgets.official

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log
import com.phasma.launcher.core.calendar.CalendarRepository
import com.phasma.launcher.core.data.dao.ScreenStateDao
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.dao.WidgetDataDao
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.OfficialWidgets
import com.phasma.launcher.widgets.WidgetValuesCodec
import com.phasma.launcher.widgets.official.common.CommonFields
import com.phasma.launcher.widgets.official.common.CryptoPrices
import com.phasma.launcher.widgets.official.common.Dice
import com.phasma.launcher.widgets.official.common.LedText
import com.phasma.launcher.widgets.official.common.SnakeGame
import com.phasma.launcher.widgets.official.common.OnlineClient
import com.phasma.launcher.widgets.official.common.Rates
import com.phasma.launcher.widgets.official.common.CounterState
import com.phasma.launcher.widgets.official.common.DaysSince
import com.phasma.launcher.widgets.official.common.HabitLog
import com.phasma.launcher.widgets.official.common.TodoList
import com.phasma.launcher.widgets.official.common.DeviceReader
import com.phasma.launcher.widgets.official.common.MediaReader
import com.phasma.launcher.widgets.official.common.MobileData
import com.phasma.launcher.widgets.official.common.UsageReader
import com.phasma.launcher.widgets.official.common.mobileUsage
import com.phasma.launcher.widgets.official.common.FocusState
import com.phasma.launcher.widgets.official.common.SunDay
import com.phasma.launcher.widgets.official.dev.GitHubClient
import com.phasma.launcher.widgets.official.dev.GitHubParser
import com.phasma.launcher.widgets.official.f1.JolpicaClient
import com.phasma.launcher.widgets.official.health.HealthFormat
import com.phasma.launcher.widgets.official.health.HealthRepository
import com.phasma.launcher.widgets.official.weather.DeviceLocation
import com.phasma.launcher.widgets.official.weather.OpenMeteoClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** How often each official widget's fields are refreshed (T-99). Pure. */
object OfficialRefreshCadence {
    fun minutes(kind: OfficialWidgetKind): Long = when (kind) {
        OfficialWidgetKind.BATTERY, OfficialWidgetKind.AGENDA, OfficialWidgetKind.NEXT_EVENT,
        OfficialWidgetKind.F1_LIVE, OfficialWidgetKind.F1_NEXT, OfficialWidgetKind.F1_LIVE_TIMING,
        OfficialWidgetKind.F1_LIVE_POINTS, OfficialWidgetKind.F1_LIVE_DRIVER, OfficialWidgetKind.COUNTDOWN -> 1
        OfficialWidgetKind.STEPS, OfficialWidgetKind.STEPS_WEEK, OfficialWidgetKind.DATE, OfficialWidgetKind.PROGRESS -> 5
        OfficialWidgetKind.SUN, OfficialWidgetKind.FOCUS, OfficialWidgetKind.CONNECTION,
        OfficialWidgetKind.QUICK_SETTINGS, OfficialWidgetKind.COMPASS, OfficialWidgetKind.NOW_PLAYING,
        OfficialWidgetKind.TODO, OfficialWidgetKind.HABITS, OfficialWidgetKind.COUNTER,
        OfficialWidgetKind.LED_BOARD, OfficialWidgetKind.DICE, OfficialWidgetKind.SNAKE -> 1
        OfficialWidgetKind.DAYS_SINCE, OfficialWidgetKind.CRYPTO -> 5
        OfficialWidgetKind.AIR, OfficialWidgetKind.RSS -> 15
        OfficialWidgetKind.EXCHANGE -> 60
        OfficialWidgetKind.DEVICE_INFO, OfficialWidgetKind.SCREEN_TIME, OfficialWidgetKind.MOBILE_DATA, OfficialWidgetKind.TOP_APPS -> 5
        OfficialWidgetKind.HEART, OfficialWidgetKind.GITHUB_INBOX, OfficialWidgetKind.GITHUB_REPO -> 10
        else -> 30 // weather, sleep, standings: cached by their clients anyway
    }

    /**
     * True when fields read at [fetchedAt] are too old to drive a condition at [now] (six refresh
     * periods, at least 10 min): after failed reads they are cleared, so a missing value makes the
     * condition false (Q-16) instead of keeping an old « oui » (revue #97).
     */
    fun expired(kind: OfficialWidgetKind, fetchedAt: Long?, now: Long): Boolean =
        fetchedAt == null || now - fetchedAt >= maxOf(10L, 6 * minutes(kind)) * 60_000

    /** True when [kind]'s fields are due at [now] after a refresh at [last] (null: never). */
    fun due(kind: OfficialWidgetKind, last: Long?, now: Long): Boolean = last == null || now - last >= minutes(kind) * 60_000
}

/**
 * Publishes the fields of the official widgets in `widget_data` (T-99), for the Screen State
 * conditions (the evaluator reads that table, as for JSON widgets). Runs in the app process, one
 * round a minute; each widget at its own cadence ([OfficialRefreshCadence]); local reads (battery,
 * calendar, schedule) are cheap, network reads reuse the widgets' clients and their caches. Rows
 * of official widgets that no longer exist are removed. The sources placed on no page
 * ([OfficialSources], T-124) are read only while a state's condition uses them.
 */
@Singleton
class OfficialDataRefresher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val widgetDao: WidgetDao,
    private val widgetDataDao: WidgetDataDao,
    private val screenStateDao: ScreenStateDao,
    private val settings: OfficialSettingsStore,
    private val weather: OpenMeteoClient,
    private val location: DeviceLocation,
    private val health: HealthRepository,
    private val calendar: CalendarRepository,
    private val f1: JolpicaClient,
    private val github: GitHubClient,
    private val device: DeviceReader,
    private val usage: UsageReader,
    private val media: MediaReader,
    private val online: OnlineClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val lastRun = HashMap<String, Long>()

    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (true) {
                try {
                    round()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Official widget fields round failed", e)
                }
                delay(60_000)
            }
        }
    }

    private suspend fun round() {
        // Placed widgets, then the sources without a widget that a condition uses (T-124).
        val placed = widgetDao.getOfficialWidgets().mapNotNull { w -> OfficialWidgets.kindOf(w)?.let { w.widgetId to it } }
        val widgets = OfficialSources.toRead(placed, screenStateDao.getAllScreenStates().first().map { it.triggerJson })
        val ids = widgets.mapTo(HashSet()) { it.first }
        // Rows of removed official widgets, or of sources no longer used.
        OfficialSources.staleRows(widgetDataDao.observeAll().first().map { it.widgetId }, widgets).forEach { widgetDataDao.delete(it) }
        lastRun.keys.retainAll(ids)
        val now = System.currentTimeMillis()
        for ((widgetId, kind) in widgets) {
            if (OfficialFields.fieldsFor(kind).isEmpty() || !OfficialRefreshCadence.due(kind, lastRun[widgetId], now)) continue
            lastRun[widgetId] = now
            val previous = widgetDataDao.get(widgetId) ?: WidgetDataEntity(widgetId)
            // On a failed or empty read the last values stay while they are recent, then are cleared.
            val stale = OfficialRefreshCadence.expired(kind, previous.fetchedAt, now)
            val failedValues = if (stale) EMPTY else previous.valuesJson
            val next = try {
                val own = if (OfficialSources.isSource(widgetId)) OfficialSources.settingsFor(kind) else settings.observe(widgetId).first()
                val values = values(kind, own)
                if (values == null) previous.copy(valuesJson = failedValues, lastAttemptAt = now)
                else previous.copy(valuesJson = WidgetValuesCodec.encode(values), fetchedAt = now, lastAttemptAt = now, lastError = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Network, permission or Health Connect refusal.
                previous.copy(valuesJson = failedValues, lastAttemptAt = now, lastError = e.message ?: e.javaClass.simpleName)
            }
            if (next != previous) widgetDataDao.upsert(next)
        }
    }

    /** Fields of one widget, or null when there is nothing to read yet (no place, no token…). */
    private suspend fun values(kind: OfficialWidgetKind, s: Map<String, String>): Map<String, String>? {
        val zone = ZoneId.systemDefault()
        return when (kind) {
            OfficialWidgetKind.WEATHER, OfficialWidgetKind.WEATHER_WEEK -> {
                val place = when (val c = WeatherPlaceSetting.read(s)) {
                    null -> return null
                    WeatherPlaceSetting.Choice.Here -> location.current() ?: return null
                    is WeatherPlaceSetting.Choice.Fixed -> c.place
                }
                OfficialFields.weather(weather.forecast(place), LocalDateTime.now())
            }
            OfficialWidgetKind.STEPS, OfficialWidgetKind.STEPS_WEEK -> {
                val goal = HealthFormat.goal(s[OfficialSettingsSpec.GOAL])
                val activity = (if (s[OfficialSettingsSpec.SOURCE] == "sensor") null else health.activityToday())
                    ?: health.sensorStepsNow()
                    ?: return null
                OfficialFields.steps(activity, goal)
            }
            OfficialWidgetKind.HEART -> health.heart()?.let(OfficialFields::heart)
            OfficialWidgetKind.SLEEP -> if (health.sleepPermissions.first() in health.granted()) OfficialFields.sleep(health.lastNight()) else null
            OfficialWidgetKind.BATTERY -> {
                val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
                val info = BatteryInfo.from(
                    intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
                    intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1), intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0), 0,
                ) ?: return null
                OfficialFields.battery(info.percent, info.charging)
            }
            OfficialWidgetKind.AGENDA, OfficialWidgetKind.NEXT_EVENT -> {
                if (!calendar.permitted()) return null
                val now = System.currentTimeMillis()
                val until = LocalDate.now().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
                OfficialFields.agenda(calendar.events(now - 60_000, until), now)
            }
            OfficialWidgetKind.F1_LIVE, OfficialWidgetKind.F1_NEXT, OfficialWidgetKind.F1_LIVE_TIMING,
            OfficialWidgetKind.F1_LIVE_POINTS, OfficialWidgetKind.F1_LIVE_DRIVER -> OfficialFields.f1(f1.next(), Instant.now())
            OfficialWidgetKind.F1_DRIVERS -> OfficialFields.drivers(f1.drivers())
            OfficialWidgetKind.F1_TEAMS -> OfficialFields.teams(f1.teams())
            OfficialWidgetKind.GITHUB_INBOX -> OfficialFields.inbox(github.inbox(issues = s[OfficialSettingsSpec.COLUMN] == "issues"))
            OfficialWidgetKind.GITHUB_REPO -> OfficialFields.repo(github.repo(GitHubParser.repo(s[OfficialSettingsSpec.REPO]) ?: return null))
            OfficialWidgetKind.COUNTDOWN -> OfficialFields.countdown(s, Instant.now(), zone)
            OfficialWidgetKind.DATE -> CommonFields.date(LocalDate.now(zone))
            OfficialWidgetKind.PROGRESS -> CommonFields.progress(LocalDateTime.now(zone))
            OfficialWidgetKind.SUN -> {
                val place = when (val c = WeatherPlaceSetting.read(s)) {
                    null -> return null
                    WeatherPlaceSetting.Choice.Here -> location.current() ?: return null
                    is WeatherPlaceSetting.Choice.Fixed -> c.place
                }
                val today = LocalDate.now(zone)
                CommonFields.sun(
                    SunDay.of(today, place.latitude, place.longitude, zone),
                    SunDay.of(today.plusDays(1), place.latitude, place.longitude, zone),
                    java.time.ZonedDateTime.now(zone),
                )
            }
            OfficialWidgetKind.FOCUS -> CommonFields.focus(FocusState.fromSettings(s), System.currentTimeMillis(), LocalDate.now(zone))
            OfficialWidgetKind.DEVICE_INFO -> CommonFields.device(device.stats())
            OfficialWidgetKind.CONNECTION -> CommonFields.connection(device.connection())
            OfficialWidgetKind.QUICK_SETTINGS -> CommonFields.quick(device.quick())
            OfficialWidgetKind.COMPASS -> CommonFields.compass(device.headingOnce() ?: return null)
            OfficialWidgetKind.SCREEN_TIME -> CommonFields.screenTime(usage.today(zone) ?: return null)
            OfficialWidgetKind.MOBILE_DATA -> {
                val (today, period) = mobileUsage(usage, com.phasma.launcher.widgets.official.common.MobileData.cycleDay(s[OfficialSettingsSpec.DATA_DAY]), zone) ?: return null
                CommonFields.mobileData(today, period, MobileData.limitBytes(s[OfficialSettingsSpec.DATA_LIMIT]))
            }
            OfficialWidgetKind.TOP_APPS -> {
                val top = usage.today(zone)?.apps?.firstOrNull { (pkg, _) -> usage.launchIntent(pkg) != null } ?: return null
                CommonFields.topApp(usage.label(top.first), top.second)
            }
            OfficialWidgetKind.NOW_PLAYING -> {
                if (!media.hasAccess()) return null
                val now = media.current()
                CommonFields.nowPlaying(now, now?.let { media.appLabel(it.packageName) })
            }
            OfficialWidgetKind.TODO -> CommonFields.todo(TodoList.parse(s[OfficialSettingsSpec.TODO_ITEMS]))
            OfficialWidgetKind.HABITS -> CommonFields.habits(
                HabitLog.names(s[OfficialSettingsSpec.HABITS]), HabitLog.parse(s[OfficialSettingsSpec.HABITS_LOG]), LocalDate.now(zone),
            )
            OfficialWidgetKind.COUNTER -> CommonFields.counter(
                CounterState.fromSettings(s).at(LocalDate.now(zone), s[OfficialSettingsSpec.COUNTER_DAILY] != "false"),
                CounterState.number(s[OfficialSettingsSpec.COUNTER_GOAL], null),
            )
            OfficialWidgetKind.DAYS_SINCE -> {
                val from = Countdown.parse(s[OfficialSettingsSpec.TARGET], zone)?.at?.toLocalDate() ?: return null
                CommonFields.daysSince(DaysSince.days(from, LocalDate.now(zone)))
            }
            OfficialWidgetKind.AIR -> {
                val place = when (val c = WeatherPlaceSetting.read(s)) {
                    null -> return null
                    WeatherPlaceSetting.Choice.Here -> location.current() ?: return null
                    is WeatherPlaceSetting.Choice.Fixed -> c.place
                }
                CommonFields.air(online.air(place))
            }
            OfficialWidgetKind.EXCHANGE -> {
                val base = Rates.codes(s[OfficialSettingsSpec.FX_FROM]).firstOrNull() ?: "EUR"
                val first = Rates.codes(s[OfficialSettingsSpec.FX_TO]).firstOrNull { it != base } ?: if (base == "USD") "EUR" else "USD"
                val history = try {
                    online.history(base, first, LocalDate.now(zone))
                } catch (e: com.phasma.launcher.widgets.official.common.OnlineException) {
                    emptyList() // the rate alone still drives the conditions
                }
                CommonFields.exchange(online.rates(base, listOf(first)).rates[first], history.map { it.second })
            }
            OfficialWidgetKind.CRYPTO -> {
                val ids = CryptoPrices.ids(s[OfficialSettingsSpec.CRYPTO_COINS]).ifEmpty { listOf("bitcoin", "ethereum") }
                CommonFields.crypto(online.crypto(ids, if (s[OfficialSettingsSpec.CRYPTO_CURRENCY] == "usd") "usd" else "eur").firstOrNull())
            }
            OfficialWidgetKind.RSS -> CommonFields.rss(online.feed(s[OfficialSettingsSpec.RSS_URL] ?: return null))
            OfficialWidgetKind.LED_BOARD -> CommonFields.led(LedText.render(s[OfficialSettingsSpec.LED_TEXT], java.time.LocalDateTime.now(zone)))
            OfficialWidgetKind.DICE -> {
                val mode = Dice.modeOf(s[OfficialSettingsSpec.DICE_MODE])
                CommonFields.dice(mode, Dice.last(s, mode) ?: return null)
            }
            OfficialWidgetKind.SNAKE -> CommonFields.snake(SnakeGame.best(s))
            else -> null
        }
    }

    private companion object {
        const val TAG = "OfficialFields"
        const val EMPTY = "{}"
    }
}
