package com.phasma.launcher.core.di

import android.content.Context
import androidx.room.Room
import com.phasma.launcher.core.data.AppDatabase
import com.phasma.launcher.core.data.Migrations
import com.phasma.launcher.core.data.dao.AppCategoryDao
import com.phasma.launcher.core.data.dao.DefaultStateDao
import com.phasma.launcher.core.data.dao.FavoriteDao
import com.phasma.launcher.core.data.dao.HomeAppDao
import com.phasma.launcher.core.data.dao.ScreenStateDao
import com.phasma.launcher.core.data.dao.WallpaperDao
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.dao.WidgetDataDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context
    ): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "phasma_database"
        )
            .addMigrations(*Migrations.ALL)
            .build()
    }

    @Provides
    fun provideDefaultStateDao(db: AppDatabase): DefaultStateDao = db.defaultStateDao()

    @Provides
    fun provideScreenStateDao(db: AppDatabase): ScreenStateDao = db.screenStateDao()

    @Provides
    fun provideWallpaperDao(db: AppDatabase): WallpaperDao = db.wallpaperDao()

    @Provides
    fun provideWidgetDao(db: AppDatabase): WidgetDao = db.widgetDao()

    @Provides
    fun provideWidgetDataDao(db: AppDatabase): WidgetDataDao = db.widgetDataDao()

    @Provides
    fun provideHomeAppDao(db: AppDatabase): HomeAppDao = db.homeAppDao()

    @Provides
    fun provideFavoriteDao(db: AppDatabase): FavoriteDao = db.favoriteDao()

    @Provides
    fun provideAppCategoryDao(db: AppDatabase): AppCategoryDao = db.appCategoryDao()
}
