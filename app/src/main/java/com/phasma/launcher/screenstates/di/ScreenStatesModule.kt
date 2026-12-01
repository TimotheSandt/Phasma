package com.phasma.launcher.screenstates.di

import android.os.SystemClock
import com.phasma.launcher.core.AppStartupTask
import com.phasma.launcher.screenstates.NavigationEngine
import com.phasma.launcher.screenstates.ScreenStateTriggerEvaluator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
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
