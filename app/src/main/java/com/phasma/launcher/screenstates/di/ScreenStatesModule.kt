package com.phasma.launcher.screenstates.di

import android.os.SystemClock
import android.util.Log
import com.phasma.launcher.aod.AodWidgetSource
import com.phasma.launcher.core.AppStartupTask
import com.phasma.launcher.screenstates.DefaultStateManager
import com.phasma.launcher.screenstates.EventPollingManager
import com.phasma.launcher.screenstates.NavigationEngine
import com.phasma.launcher.screenstates.ScreenStateAodWidgetSource
import com.phasma.launcher.screenstates.ScreenStateTriggerEvaluator
import com.phasma.launcher.screenstates.StateTransitionEngine
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Qualifier

/** Clock of the Screen State engine (system clock, device time zone); replaced by a fixed clock in tests. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ScreenStatesClock

/**
 * Monotonic time in millis (`SystemClock.elapsedRealtime`, counts deep sleep, ignores clock changes):
 * used to measure the debounce and grace delays. Replaced by a settable source in tests.
 */
fun interface ElapsedRealtime {
    fun millis(): Long
}

@Module
@InstallIn(SingletonComponent::class)
object ScreenStatesModule {

    @Provides
    @ScreenStatesClock
    fun provideClock(): Clock = SystemZoneClock

    @Provides
    fun provideElapsedRealtime(): ElapsedRealtime = ElapsedRealtime { SystemClock.elapsedRealtime() }

    /** Starts the trigger evaluator (T-45) with the app; it returns at once and runs off the main thread. */
    @Provides
    @IntoSet
    fun provideEvaluatorStartup(evaluator: ScreenStateTriggerEvaluator): AppStartupTask =
        AppStartupTask { evaluator.start() }

    /** Surfaces (home, lock screen, AOD) follow the engine from the app start (T-46). */
    @Provides
    @IntoSet
    fun provideTransitionStartup(engine: StateTransitionEngine): AppStartupTask =
        AppStartupTask { engine.start() }

    /** Makes sure one Default State exists and is active (« Principal » on a new install, T-50). */
    @Provides
    @IntoSet
    fun provideDefaultStatesStartup(manager: DefaultStateManager): AppStartupTask = AppStartupTask {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                manager.initialize()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ScreenStates", "Default State not initialised", e)
            }
        }
    }
    /** Event polling of the active Screen State's widgets (T-53) from app start; returns at once. */
    @Provides
    @IntoSet
    fun provideEventPollingStartup(eventPolling: EventPollingManager): AppStartupTask =
        AppStartupTask { eventPolling.start() }

    /** Follows the left stack for the badges (T-48) from app start; returns at once. */
    @Provides
    @IntoSet
    fun provideNavigationStartup(navigationEngine: NavigationEngine): AppStartupTask =
        AppStartupTask { navigationEngine.start() }
}

/** System clock that follows time zone changes (schedules use local time). */
internal object SystemZoneClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()
    override fun withZone(zone: ZoneId): Clock = system(zone)
    override fun instant(): Instant = Instant.now()
    override fun millis(): Long = System.currentTimeMillis()
}

/** Interfaces declared by upper layers and implemented here (Layering rule, docs/ARCHITECTURE.md). */
@Module
@InstallIn(SingletonComponent::class)
abstract class ScreenStatesBindings {

    /** Widgets of the AOD (T-60). */
    @Binds
    abstract fun bindAodWidgetSource(source: ScreenStateAodWidgetSource): AodWidgetSource
}
