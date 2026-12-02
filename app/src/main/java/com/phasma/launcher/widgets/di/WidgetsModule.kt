package com.phasma.launcher.widgets.di

import android.content.Context
import com.phasma.launcher.core.AppStartupTask
import com.phasma.launcher.widgets.ApiPollingManager
import com.phasma.launcher.widgets.DisplayHomeGridSize
import com.phasma.launcher.widgets.HomeGridSize
import com.phasma.launcher.widgets.FileWidgetConfigReader
import com.phasma.launcher.widgets.WidgetConfigReader
import com.phasma.launcher.widgets.official.OfficialDataRefresher
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object WidgetsModule {

    @Provides
    @Singleton
    fun provideWidgetConfigReader(@ApplicationContext context: Context): WidgetConfigReader =
        FileWidgetConfigReader(context.filesDir)

    /** Grid of the home pages, from the display (Q-10). */
    @Provides
    fun provideHomeGridSize(@ApplicationContext context: Context): HomeGridSize = DisplayHomeGridSize(context)

    /** Standby polling of JSON widgets (T-38). Unique work with UPDATE: re-enqueueing keeps the period. */
    @Provides
    @IntoSet
    fun provideWidgetPollingStartup(manager: ApiPollingManager): AppStartupTask =
        AppStartupTask { manager.startStandbyPolling() }

    /** T-99: fields of the official widgets for the Screen State conditions. */
    @Provides
    @IntoSet
    fun provideOfficialFieldsStartup(refresher: OfficialDataRefresher): AppStartupTask =
        AppStartupTask { refresher.start() }
}
