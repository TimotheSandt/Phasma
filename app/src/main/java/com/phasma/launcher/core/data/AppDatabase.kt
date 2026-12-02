package com.phasma.launcher.core.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.phasma.launcher.core.data.dao.AppCategoryDao
import com.phasma.launcher.core.data.dao.DefaultStateDao
import com.phasma.launcher.core.data.dao.FavoriteDao
import com.phasma.launcher.core.data.dao.HomeAppDao
import com.phasma.launcher.core.data.dao.ScreenStateDao
import com.phasma.launcher.core.data.dao.WallpaperDao
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.dao.WidgetDataDao
import com.phasma.launcher.core.data.entity.AppCategoryEntity
import com.phasma.launcher.core.data.entity.AppCategoryOverrideEntity
import com.phasma.launcher.core.data.entity.DefaultStateEntity
import com.phasma.launcher.core.data.entity.FavoriteGroupEntity
import com.phasma.launcher.core.data.entity.FavoriteWidgetEntity
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.ScreenStateEntity
import com.phasma.launcher.core.data.entity.SuspendedStateEntity
import com.phasma.launcher.core.data.entity.WallpaperEntity
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.core.data.entity.WidgetEntity

@Database(
    entities = [
        DefaultStateEntity::class,
        ScreenStateEntity::class,
        SuspendedStateEntity::class,
        WallpaperEntity::class,
        WidgetEntity::class,
        WidgetDataEntity::class,
        HomeAppEntity::class,
        FavoriteGroupEntity::class,
        FavoriteWidgetEntity::class,
        AppCategoryEntity::class,
        AppCategoryOverrideEntity::class,
    ],
    version = 8,
    exportSchema = true
)
@TypeConverters(WidgetTypeConverter::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun defaultStateDao(): DefaultStateDao
    abstract fun screenStateDao(): ScreenStateDao
    abstract fun wallpaperDao(): WallpaperDao
    abstract fun widgetDao(): WidgetDao
    abstract fun widgetDataDao(): WidgetDataDao
    abstract fun homeAppDao(): HomeAppDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun appCategoryDao(): AppCategoryDao
}
