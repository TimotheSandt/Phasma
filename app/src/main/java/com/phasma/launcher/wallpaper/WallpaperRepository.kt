package com.phasma.launcher.wallpaper

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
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
    private val modelDownloadManager: ModelDownloadManager,
    private val depthEstimator: DepthEstimator,
    private val layerSplitter: LayerSplitter,
    private val gpuBenchmark: GpuBenchmark,
    private val inpaintingEngine: InpaintingEngine,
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

    suspend fun ensureDepthLayers(wallpaperId: Int, layerCount: Int = 3): WallpaperEntity? {
        val wallpaper = wallpaperDao.getById(wallpaperId) ?: return null
        if (decodeLayerPaths(wallpaper.layerPathsJson).size == wallpaper.layerCount && wallpaper.layerCount > 1) {
            return wallpaper
        }

        if (!modelDownloadManager.isModelAvailable()) {
            return wallpaper
        }

        val score = gpuBenchmark.getCachedScore() ?: gpuBenchmark.runBenchmark()
        inpaintingEngine.setLevel(gpuBenchmark.scoreToInpaintingLevel(score))

        depthEstimator.initialize()

        // Decoding, splitting and file writes are heavy: keep them off the main thread.
        val sourceBitmap = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(wallpaper.originalImagePath)
        } ?: return wallpaper
        val depthMap = depthEstimator.estimateDepth(sourceBitmap)
        val layerBitmaps = withContext(Dispatchers.Default) {
            layerSplitter.splitIntoLayers(sourceBitmap, depthMap, layerCount)
        }
        val (depthMapFile, layerPaths) = withContext(Dispatchers.IO) {
            writeDepthOutputs(wallpaper.id, depthMap, layerBitmaps)
        }

        val updated = wallpaper.copy(
            depthMapPath = depthMapFile.absolutePath,
            layerCount = layerPaths.size,
            layerPathsJson = encodeLayerPaths(layerPaths),
        )
        wallpaperDao.update(updated)
        return updated
    }

    private fun writeDepthOutputs(
        wallpaperId: Int,
        depthMap: FloatArray,
        layerBitmaps: List<Bitmap>,
    ): Pair<File, List<String>> {
        val dir = File(context.filesDir, "wallpapers").also { it.mkdirs() }
        val depthMapFile = File(dir, "depth_$wallpaperId.bin")
        depthMapFile.outputStream().buffered().use { output ->
            DepthMapCodec.write(depthMap, output)
        }
        val layerPaths = layerBitmaps.mapIndexed { index, bitmap ->
            val file = File(dir, "wallpaper_${wallpaperId}_layer_$index.png")
            file.outputStream().use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            }
            file.absolutePath
        }
        return depthMapFile to layerPaths
    }

    suspend fun loadLayerBitmaps(wallpaper: WallpaperEntity?): List<Bitmap> {
        if (wallpaper == null) return emptyList()
        return withContext(Dispatchers.IO) {
            decodeLayerPaths(wallpaper.layerPathsJson)
                .mapNotNull(BitmapFactory::decodeFile)
        }
    }

    /** Delete a wallpaper and all its associated local files. */
    suspend fun delete(wallpaper: WallpaperEntity) {
        File(wallpaper.originalImagePath).delete()
        wallpaper.depthMapPath?.let { File(it).delete() }
        decodeLayerPaths(wallpaper.layerPathsJson).forEach { File(it).delete() }
        wallpaperDao.delete(wallpaper)
    }

    private fun encodeLayerPaths(paths: List<String>): String {
        val array = JSONArray()
        paths.forEach(array::put)
        return array.toString()
    }

    private fun decodeLayerPaths(json: String): List<String> {
        return runCatching {
            val array = JSONArray(json)
            buildList(array.length()) {
                for (index in 0 until array.length()) {
                    add(array.getString(index))
                }
            }
        }.getOrDefault(emptyList())
    }
}
