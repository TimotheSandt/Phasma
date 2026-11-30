package com.phasma.launcher.core.di

import android.content.Context
import com.phasma.launcher.widgets.FileWidgetConfigReader
import com.phasma.launcher.widgets.WidgetConfigReader
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object WidgetsModule {

    @Provides
    @Singleton
    fun provideWidgetConfigReader(@ApplicationContext context: Context): WidgetConfigReader =
        FileWidgetConfigReader(context.filesDir)
}
