package com.phasma.launcher.widgets.official

import com.phasma.launcher.core.theme.LocalLauncherTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.custom.F1Widget
import com.phasma.launcher.widgets.official.common.AirWidget
import com.phasma.launcher.widgets.official.common.BreathWidget
import com.phasma.launcher.widgets.official.common.CryptoWidget
import com.phasma.launcher.widgets.official.common.DiceWidget
import com.phasma.launcher.widgets.official.common.LedBoardWidget
import com.phasma.launcher.widgets.official.common.SnakeWidget
import com.phasma.launcher.widgets.official.common.ExchangeWidget
import com.phasma.launcher.widgets.official.common.RssWidget
import com.phasma.launcher.widgets.official.common.WikiWidget
import com.phasma.launcher.widgets.official.common.CompassWidget
import com.phasma.launcher.widgets.official.common.ContactsWidget
import com.phasma.launcher.widgets.official.common.CounterWidget
import com.phasma.launcher.widgets.official.common.DayDialWidget
import com.phasma.launcher.widgets.official.common.DaysSinceWidget
import com.phasma.launcher.widgets.official.common.HabitsWidget
import com.phasma.launcher.widgets.official.common.TodoWidget
import com.phasma.launcher.widgets.official.common.NowPlayingWidget
import com.phasma.launcher.widgets.official.common.PhotoWidget
import com.phasma.launcher.widgets.official.common.SearchWidget
import com.phasma.launcher.widgets.official.common.ConnectionWidget
import com.phasma.launcher.widgets.official.common.DeviceInfoWidget
import com.phasma.launcher.widgets.official.common.QuickSettingsWidget
import com.phasma.launcher.widgets.official.common.DateWidget
import com.phasma.launcher.widgets.official.common.FocusWidget
import com.phasma.launcher.widgets.official.common.MobileDataWidget
import com.phasma.launcher.widgets.official.common.MonthWidget
import com.phasma.launcher.widgets.official.common.ScreenTimeWidget
import com.phasma.launcher.widgets.official.common.TopAppsWidget
import com.phasma.launcher.widgets.official.common.ProgressWidget
import com.phasma.launcher.widgets.official.common.SunWidget
import com.phasma.launcher.widgets.official.common.WordClockWidget
import com.phasma.launcher.widgets.official.dev.ClaudeWidget
import com.phasma.launcher.widgets.official.dev.GitHubInboxWidget
import com.phasma.launcher.widgets.official.dev.GitHubRepoWidget
import com.phasma.launcher.widgets.official.f1live.F1LiveDriverWidget
import com.phasma.launcher.widgets.official.f1live.F1LivePointsWidget
import com.phasma.launcher.widgets.official.f1live.F1LiveTimingWidget
import com.phasma.launcher.widgets.official.f1.F1DriversWidget
import com.phasma.launcher.widgets.official.f1.F1LastRaceWidget
import com.phasma.launcher.widgets.official.f1.F1NextRaceWidget
import com.phasma.launcher.widgets.official.f1.F1TeamsWidget
import com.phasma.launcher.widgets.official.calendar.AgendaWidget
import com.phasma.launcher.widgets.official.calendar.NextEventWidget
import com.phasma.launcher.widgets.official.health.HeartWidget
import com.phasma.launcher.widgets.official.health.SleepWidget
import com.phasma.launcher.widgets.official.health.StepsWeekWidget
import com.phasma.launcher.widgets.official.health.StepsWidget
import com.phasma.launcher.widgets.official.weather.WeatherWeekWidget
import com.phasma.launcher.widgets.official.weather.WeatherWidget

/**
 * Draws the official widget [widgetId] of [kind] (T-74, T-90) with its settings, and its settings
 * dialog when asked. [fast]: an active Screen State shows it (F1: continuous replay).
 */
@Composable
fun OfficialWidgetContent(kind: OfficialWidgetKind, widgetId: String, fast: Boolean, modifier: Modifier = Modifier) {
    if (kind == OfficialWidgetKind.F1_LIVE) {
        F1Widget(fast = fast, modifier = modifier)
        return
    }
    val handle = rememberOfficialSettings(widgetId)
    val settings = handle.values
    var editing by rememberSaveable(widgetId) { mutableStateOf(false) }
    val openSettings = { editing = true }
    if (settings == null) {
        OfficialCard(modifier) { WidgetMessage(kind.label) }
        return
    }
    // T-115 (SW2): a look chosen for this widget alone replaces the home's.
    val theme = LocalLauncherTheme.current
    val look = com.phasma.launcher.widgets.WidgetTune.lookOf(settings)
    CompositionLocalProvider(LocalLauncherTheme provides if (look == null) theme else theme.copy(widgetStyle = look)) {
    when (kind) {
        OfficialWidgetKind.CLOCK -> ClockWidget(settings, openSettings, modifier)
        OfficialWidgetKind.ANALOG_CLOCK -> AnalogClockWidget(settings, openSettings, modifier)
        OfficialWidgetKind.WORLD_CLOCK -> WorldClockWidget(settings, openSettings, modifier)
        OfficialWidgetKind.STOPWATCH -> StopwatchWidget(handle, modifier)
        OfficialWidgetKind.TIMER -> TimerWidget(handle, openSettings, modifier)
        OfficialWidgetKind.COUNTDOWN -> CountdownWidget(settings, openSettings, modifier)
        OfficialWidgetKind.NEXT_ALARM -> NextAlarmWidget(modifier)
        OfficialWidgetKind.BATTERY -> BatteryWidget(modifier)
        OfficialWidgetKind.MOON -> MoonWidget(modifier)
        OfficialWidgetKind.NOTE -> NoteWidget(settings, openSettings, modifier)
        OfficialWidgetKind.WEATHER -> WeatherWidget(settings, openSettings, modifier)
        OfficialWidgetKind.WEATHER_WEEK -> WeatherWeekWidget(settings, openSettings, modifier)
        OfficialWidgetKind.STEPS -> StepsWidget(settings, openSettings, modifier)
        OfficialWidgetKind.STEPS_WEEK -> StepsWeekWidget(settings, openSettings, modifier)
        OfficialWidgetKind.HEART -> HeartWidget(modifier)
        OfficialWidgetKind.SLEEP -> SleepWidget(modifier)
        OfficialWidgetKind.AGENDA -> AgendaWidget(settings, openSettings, modifier)
        OfficialWidgetKind.NEXT_EVENT -> NextEventWidget(modifier)
        OfficialWidgetKind.F1_DRIVERS -> F1DriversWidget(modifier)
        OfficialWidgetKind.F1_TEAMS -> F1TeamsWidget(modifier)
        OfficialWidgetKind.F1_NEXT -> F1NextRaceWidget(modifier)
        OfficialWidgetKind.F1_LAST -> F1LastRaceWidget(modifier)
        OfficialWidgetKind.F1_LIVE_TIMING -> F1LiveTimingWidget(settings, openSettings, modifier)
        OfficialWidgetKind.F1_LIVE_POINTS -> F1LivePointsWidget(settings, openSettings, modifier)
        OfficialWidgetKind.F1_LIVE_DRIVER -> F1LiveDriverWidget(settings, openSettings, modifier)
        OfficialWidgetKind.GITHUB_INBOX -> GitHubInboxWidget(settings, openSettings, modifier)
        OfficialWidgetKind.GITHUB_REPO -> GitHubRepoWidget(settings, openSettings, modifier)
        OfficialWidgetKind.CLAUDE -> ClaudeWidget(settings, openSettings, modifier)
        OfficialWidgetKind.STACK -> StackWidget(widgetId, settings, fast, openSettings, modifier)
        OfficialWidgetKind.DATE -> DateWidget(modifier)
        OfficialWidgetKind.MONTH -> MonthWidget(modifier)
        OfficialWidgetKind.PROGRESS -> ProgressWidget(settings, openSettings, modifier)
        OfficialWidgetKind.WORD_CLOCK -> WordClockWidget(modifier)
        OfficialWidgetKind.SUN -> SunWidget(settings, openSettings, modifier)
        OfficialWidgetKind.FOCUS -> FocusWidget(handle, openSettings, modifier)
        OfficialWidgetKind.BREATH -> BreathWidget(settings, openSettings, modifier)
        OfficialWidgetKind.DEVICE_INFO -> DeviceInfoWidget(modifier)
        OfficialWidgetKind.CONNECTION -> ConnectionWidget(modifier)
        OfficialWidgetKind.QUICK_SETTINGS -> QuickSettingsWidget(modifier)
        OfficialWidgetKind.COMPASS -> CompassWidget(modifier)
        OfficialWidgetKind.SCREEN_TIME -> ScreenTimeWidget(modifier)
        OfficialWidgetKind.MOBILE_DATA -> MobileDataWidget(settings, openSettings, modifier)
        OfficialWidgetKind.TOP_APPS -> TopAppsWidget(modifier)
        OfficialWidgetKind.NOW_PLAYING -> NowPlayingWidget(modifier)
        OfficialWidgetKind.PHOTO -> PhotoWidget(handle, openSettings, modifier)
        OfficialWidgetKind.CONTACTS -> ContactsWidget(settings, openSettings, modifier)
        OfficialWidgetKind.SEARCH -> SearchWidget(settings, openSettings, modifier)
        OfficialWidgetKind.TODO -> TodoWidget(handle, modifier)
        OfficialWidgetKind.HABITS -> HabitsWidget(handle, openSettings, modifier)
        OfficialWidgetKind.COUNTER -> CounterWidget(handle, openSettings, modifier)
        OfficialWidgetKind.DAYS_SINCE -> DaysSinceWidget(handle, openSettings, modifier)
        OfficialWidgetKind.DAY_DIAL -> DayDialWidget(modifier)
        OfficialWidgetKind.AIR -> AirWidget(settings, openSettings, modifier)
        OfficialWidgetKind.EXCHANGE -> ExchangeWidget(settings, openSettings, modifier)
        OfficialWidgetKind.CRYPTO -> CryptoWidget(settings, openSettings, modifier)
        OfficialWidgetKind.RSS -> RssWidget(settings, openSettings, modifier)
        OfficialWidgetKind.WIKI -> WikiWidget(settings, openSettings, modifier)
        OfficialWidgetKind.LED_BOARD -> LedBoardWidget(settings, openSettings, modifier)
        OfficialWidgetKind.DICE -> DiceWidget(handle, openSettings, modifier)
        OfficialWidgetKind.SNAKE -> SnakeWidget(handle, modifier)
        OfficialWidgetKind.F1_LIVE -> Unit // drawn above
    }
    }
    if (editing && kind.configurable) {
        OfficialSettingsDialog(
            kind = kind,
            initial = settings,
            onSave = { saved ->
                // Keys of the dialog's fields that are no longer in `saved` were cleared (place, toggle).
                val cleared = OfficialSettingsSpec.keysOf(kind) - saved.filterValues { it.isNotEmpty() }.keys
                handle.update { old -> old - cleared + saved.filterValues { it.isNotEmpty() } }
                editing = false
            },
            onDismiss = { editing = false },
        )
    }
}
