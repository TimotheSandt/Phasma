package com.phasma.launcher.wallpaper

import com.phasma.launcher.core.data.dao.WallpaperDao
import com.phasma.launcher.core.data.entity.WallpaperEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * CRUD operations for wallpapers and their depth layers.
 * Manages both the Room metadata and local file storage for bitmaps.
 */
@Singleton
class WallpaperRepository @Inject constructor(
    private val wallpaperDao: WallpaperDao
) {

    fun getAll(): Flow<List<WallpaperEntity>> = wallpaperDao.getAll()

    suspend fun getById(id: Int): WallpaperEntity? = wallpaperDao.getById(id)

    suspend fun save(wallpaper: WallpaperEntity): Long = wallpaperDao.insert(wallpaper)

    suspend fun update(wallpaper: WallpaperEntity) = wallpaperDao.update(wallpaper)

    suspend fun delete(wallpaper: WallpaperEntity) {
        // TODO: Also delete associated local files (original, depth map, layers)
        wallpaperDao.delete(wallpaper)
    }
}
