package com.phasma.launcher.wallpaper

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.phasma.launcher.core.data.dao.WallpaperDao
import com.phasma.launcher.core.data.entity.WallpaperEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * CRUD operations for wallpapers and their depth layers.
 * Manages both Room metadata and local file storage for bitmaps.
 *
 * Active wallpaper is persisted in DataStore (id reference).
 * Depth layers are generated lazily by DepthEstimator/LayerSplitter (v0.3).
 */
@Singleton
class WallpaperRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val wallpaperDao: WallpaperDao,
    private val dataStore: DataStore<Preferences>,
) {

    companion object {
        private val KEY_ACTIVE_ID = intPreferencesKey("active_wallpaper_id")
        private val KEY_LOCK_SHARED = booleanPreferencesKey("wallpaper_lock_shared")
    }

    fun getAll(): Flow<List<WallpaperEntity>> = wallpaperDao.getAll()

    /**
     * Emits the currently active wallpaper entity (or null if none is set).
     * Updates automatically when the active ID or the wallpaper list changes.
     */
    val activeWallpaper: Flow<WallpaperEntity?> = combine(
        dataStore.data.map { it[KEY_ACTIVE_ID] },
        wallpaperDao.getAll()
    ) { activeId, wallpapers ->
        if (activeId == null) null
        else wallpapers.firstOrNull { it.id == activeId }
    }

    /** Whether the lock screen shares the home screen wallpaper (default: true). */
    val isLockScreenWallpaperShared: Flow<Boolean> = dataStore.data.map {
        it[KEY_LOCK_SHARED] ?: true
    }

    /**
     * Copy image from URI into internal storage and register it in Room.
     * @return The newly created entity (with its auto-generated id).
     */
    suspend fun importFromUri(uri: Uri): WallpaperEntity {
        val dir = File(context.filesDir, "wallpapers").also { it.mkdirs() }
        val file = File(dir, "wallpaper_${System.currentTimeMillis()}.jpg")

        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }

        val entity = WallpaperEntity(originalImagePath = file.absolutePath)
        val id = wallpaperDao.insert(entity).toInt()
        return entity.copy(id = id)
    }

    /** Persist the active wallpaper id to DataStore. */
    suspend fun setActive(wallpaperId: Int) {
        dataStore.edit { it[KEY_ACTIVE_ID] = wallpaperId }
    }

    /** Toggle whether the lock screen uses the same wallpaper as the home screen. */
    suspend fun setLockScreenShared(shared: Boolean) {
        dataStore.edit { it[KEY_LOCK_SHARED] = shared }
    }

    suspend fun getById(id: Int): WallpaperEntity? = wallpaperDao.getById(id)

    suspend fun update(wallpaper: WallpaperEntity) = wallpaperDao.update(wallpaper)

    /** Delete a wallpaper and all its associated local files. */
    suspend fun delete(wallpaper: WallpaperEntity) {
        File(wallpaper.originalImagePath).delete()
        wallpaper.depthMapPath?.let { File(it).delete() }
        wallpaperDao.delete(wallpaper)
    }
}
