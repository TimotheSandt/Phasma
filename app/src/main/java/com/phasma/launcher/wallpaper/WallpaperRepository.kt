package com.phasma.launcher.wallpaper

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.content.Context
import android.util.Log
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.phasma.launcher.core.data.dao.WallpaperDao
import com.phasma.launcher.core.data.entity.WallpaperEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException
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
        private const val TAG = "WallpaperRepository"

        /** Longest side, in px, of any bitmap decoded for depth processing or display. */
        const val MAX_DECODE_DIMENSION = 2048

        /** Layers a wallpaper is cut into unless it already has its own count. */
        const val DEFAULT_LAYER_COUNT = 3

        /** Longest side, in px, of the copy blurred behind glass surfaces ([activeBackdrop]): a blur needs no detail. */
        const val BACKDROP_MAX_DIMENSION = 512

        /** Smallest power-of-two `inSampleSize` that brings the longest side down to at most [maxDimension]. */
        fun sampleSizeFor(width: Int, height: Int, maxDimension: Int): Int {
            var sample = 1
            while (maxOf(width, height) / sample > maxDimension) sample *= 2
            return sample
        }

        private val KEY_ACTIVE_ID = intPreferencesKey("active_wallpaper_id")
        private val KEY_LOCK_SHARED = booleanPreferencesKey("wallpaper_lock_shared")
        private val KEY_LOCK_ID = intPreferencesKey("lock_wallpaper_id")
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

    /**
     * Small copy of the active wallpaper (longest side at most [BACKDROP_MAX_DIMENSION] px,
     * EXIF applied), blurred behind the glass surfaces of the launcher (T-71); null without one.
     */
    val activeBackdrop: Flow<Bitmap?> = activeWallpaper
        .map { it?.originalImagePath }
        .distinctUntilChanged()
        .map { path -> path?.let { decodeBounded(it, applyExif = true, maxDimension = BACKDROP_MAX_DIMENSION) } }
        .flowOn(Dispatchers.IO)

    /** The lock screen's wallpaper (T-128): the home's while shared, else its own ([LockWallpaper]). */
    val lockWallpaper: Flow<WallpaperEntity?> = combine(dataStore.data, wallpaperDao.getAll()) { prefs, wallpapers ->
        LockWallpaper.resolve(prefs[KEY_LOCK_SHARED] ?: true, prefs[KEY_LOCK_ID], prefs[KEY_ACTIVE_ID], wallpapers)
    }.distinctUntilChanged()

    /**
     * T-128: [wallpaperId] becomes the lock screen's own wallpaper (no longer shared with the home).
     * The lock screen's previous own wallpaper is deleted, its files with it (review #148), unless
     * the home uses it.
     */
    suspend fun setLockWallpaper(wallpaperId: Int) {
        var previous: Int? = null
        var active: Int? = null
        dataStore.edit {
            previous = it[KEY_LOCK_ID]
            active = it[KEY_ACTIVE_ID]
            it[KEY_LOCK_ID] = wallpaperId
            it[KEY_LOCK_SHARED] = false
        }
        LockWallpaper.replaced(previous, wallpaperId, active)?.let { wallpaperDao.getById(it) }?.let { delete(it) }
    }

    /** Whether the lock screen shares the home screen wallpaper (default: true). */
    val isLockScreenWallpaperShared: Flow<Boolean> = dataStore.data.map {
        it[KEY_LOCK_SHARED] ?: true
    }

    /**
     * Copy image from URI into internal storage and register it in Room.
     * @return The newly created entity (with its auto-generated id).
     */
    suspend fun importFromUri(uri: Uri): WallpaperEntity? {
        val dir = File(context.filesDir, "wallpapers").also { it.mkdirs() }
        val file = File(dir, "wallpaper_${System.currentTimeMillis()}.jpg")

        val copied = try {
            withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                    true
                } ?: false
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() } // superseded by a newer pick
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "Cannot import wallpaper $uri", e)
            withContext(Dispatchers.IO) { file.delete() }
            false
        }
        // Unreadable or empty source: no entity for an image that does not exist.
        if (!copied || file.length() == 0L) {
            withContext(Dispatchers.IO) { file.delete() }
            return null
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

    /**
     * Cuts [wallpaperId] into depth layers again (T-127: once LaMa is downloaded, what the nearer
     * layers hide is rebuilt by it), with as many layers as before. The new layers go to new files
     * (review #150): the row and the old files change only once they are all written, so a failure
     * or a cancellation keeps the layers in place, and the screens reload the new ones.
     */
    suspend fun recutDepthLayers(wallpaperId: Int): WallpaperEntity? {
        val wallpaper = wallpaperDao.getById(wallpaperId) ?: return null
        val count = wallpaper.layerCount.takeIf { it > 1 } ?: DEFAULT_LAYER_COUNT
        return ensureDepthLayers(wallpaperId, count, recutTag = DepthOutputs.recutTag(System.currentTimeMillis()))
    }

    /**
     * Cuts [wallpaperId] into [layerCount] depth layers unless usable ones are there. With
     * [recutTag] ([recutDepthLayers]), cuts it again anyway into files named with that tag.
     */
    suspend fun ensureDepthLayers(wallpaperId: Int, layerCount: Int = DEFAULT_LAYER_COUNT, recutTag: String? = null): WallpaperEntity? {
        val wallpaper = wallpaperDao.getById(wallpaperId) ?: return null
        val cachedLayers = decodeLayerPaths(wallpaper.layerPathsJson)
        val cacheIsUsable = recutTag == null && wallpaper.layerCount > 1 &&
            cachedLayers.size == wallpaper.layerCount &&
            withContext(Dispatchers.IO) { cachedLayers.all(::isDecodableImage) }
        if (cacheIsUsable) return wallpaper

        if (!modelDownloadManager.isModelAvailable()) {
            return wallpaper
        }

        // No score before the first inference: start with the fast fill (Q-05).
        val score = gpuBenchmark.getCachedScore()
        inpaintingEngine.setLevel(score?.let(gpuBenchmark::scoreToInpaintingLevel) ?: InpaintingLevel.EDGE_BLUR)

        // Decoding, splitting and file writes are heavy: keep them off the main thread.
        // Any failure keeps the original image (no parallax) and lets the next load retry.
        val (depthMapFile, layerPaths) = try {
            depthEstimator.initialize() // a model that fails to load also falls back to the plain image
            val sourceBitmap = withContext(Dispatchers.IO) {
                decodeBounded(wallpaper.originalImagePath, applyExif = true)
            } ?: return wallpaper
            val depthMap = depthEstimator.estimateDepth(sourceBitmap)
            // Measured inside DepthEstimator, around the TFLite call only (no lock wait).
            // The score is calibrated on MiDaS: a Depth Anything time is brought back to it (T-118).
            val model = depthEstimator.lastModel
            if (score == null && model != null) {
                depthEstimator.lastInferenceDurationMs?.let { gpuBenchmark.recordInferenceDuration(DepthModel.midasEquivalentMillis(model, it)) }
            }
            // The best model worked: the fallback file is no longer needed.
            model?.let(modelDownloadManager::keepOnly)
            val layerBitmaps = withContext(Dispatchers.Default) {
                layerSplitter.splitIntoLayers(sourceBitmap, depthMap, layerCount)
            }
            withContext(Dispatchers.IO) {
                writeDepthOutputs(wallpaper.id, depthMap, layerBitmaps, recutTag.orEmpty())
            }
        } catch (e: CancellationException) {
            // Outputs written but never recorded in Room would be orphaned: remove them first.
            withContext(NonCancellable + Dispatchers.IO) { deleteDepthOutputs(wallpaper.id, recutTag) }
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Depth layer generation failed for wallpaper ${wallpaper.id}", e)
            withContext(Dispatchers.IO) { deleteDepthOutputs(wallpaper.id, recutTag) }
            return wallpaper
        }

        val updated = wallpaper.copy(
            depthMapPath = depthMapFile.absolutePath,
            layerCount = layerPaths.size,
            layerPathsJson = encodeLayerPaths(layerPaths),
        )
        // Publishing in Room is part of the generation: if it fails, keep the original image.
        try {
            wallpaperDao.update(updated)
        } catch (e: CancellationException) {
            // The row may already be committed: only clean up if it does not reference the outputs.
            withContext(NonCancellable + Dispatchers.IO) {
                if (wallpaperDao.getById(wallpaper.id)?.layerPathsJson != updated.layerPathsJson) {
                    deleteDepthOutputs(wallpaper.id, recutTag)
                } else if (recutTag != null) {
                    deleteReplaced(wallpaper, updated)
                }
            }
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Depth layer publication failed for wallpaper ${wallpaper.id}", e)
            withContext(Dispatchers.IO) { deleteDepthOutputs(wallpaper.id, recutTag) }
            return wallpaper
        }
        // A recut is published: the previous layers are no longer referenced.
        if (recutTag != null) withContext(NonCancellable + Dispatchers.IO) { deleteReplaced(wallpaper, updated) }
        return updated
    }

    /** Files of [old] that [new] no longer uses (after a recut). */
    private fun deleteReplaced(old: WallpaperEntity, new: WallpaperEntity) {
        DepthOutputs.replaced(
            listOfNotNull(old.depthMapPath) + decodeLayerPaths(old.layerPathsJson),
            listOfNotNull(new.depthMapPath) + decodeLayerPaths(new.layerPathsJson),
        ).forEach { File(it).delete() }
    }

    private fun writeDepthOutputs(
        wallpaperId: Int,
        depthMap: FloatArray,
        layerBitmaps: List<Bitmap>,
        tag: String = "",
    ): Pair<File, List<String>> {
        val dir = File(context.filesDir, "wallpapers").also { it.mkdirs() }
        val depthMapFile = File(dir, DepthOutputs.depthName(wallpaperId, tag))
        depthMapFile.outputStream().buffered().use { output ->
            DepthMapCodec.write(depthMap, output)
        }
        val layerPaths = layerBitmaps.mapIndexed { index, bitmap ->
            val file = File(dir, DepthOutputs.layerName(wallpaperId, index, tag))
            val written = file.outputStream().use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            }
            if (!written) throw IOException("PNG encoding failed for ${file.name}")
            file.absolutePath
        }
        return depthMapFile to layerPaths
    }

    suspend fun loadLayerBitmaps(wallpaper: WallpaperEntity?, maxDimension: Int = MAX_DECODE_DIMENSION): List<Bitmap> {
        if (wallpaper == null) return emptyList()
        return withContext(Dispatchers.IO) {
            val paths = decodeLayerPaths(wallpaper.layerPathsJson)
            val bitmaps = paths.mapNotNull { decodeBounded(it, maxDimension = maxDimension) }
            // All layers or none: a partial stack would hide the original image behind a hole.
            if (bitmaps.size == paths.size && bitmaps.size == wallpaper.layerCount) bitmaps else emptyList()
        }
    }

    /**
     * The nearest layer of [wallpaper] alone (T-115, VE1: the subject drawn over the lock screen's
     * clock), transparent around the subject; null without complete layers.
     */
    suspend fun loadNearestLayer(wallpaper: WallpaperEntity?): Bitmap? {
        if (wallpaper == null || wallpaper.layerCount < 2) return null
        return withContext(Dispatchers.IO) {
            val paths = decodeLayerPaths(wallpaper.layerPathsJson)
            if (paths.size != wallpaper.layerCount) null else decodeBounded(paths.first())
        }
    }

    /** Depth outputs of [wallpaperId]: all of them, or with [tag] only those of that recut. */
    private fun deleteDepthOutputs(wallpaperId: Int, tag: String? = null) {
        val dir = File(context.filesDir, "wallpapers")
        dir.listFiles { file -> DepthOutputs.belongsTo(file.name, wallpaperId, tag) }?.forEach(File::delete)
    }

    /** Cheap check (header only) that a cached layer file still exists and is a readable image. */
    private fun isDecodableImage(path: String): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    /** Decode an image no larger than [MAX_DECODE_DIMENSION] on its longest side. */
    private fun decodeBounded(path: String, applyExif: Boolean = false, maxDimension: Int = MAX_DECODE_DIMENSION): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxDimension)
        }
        val bitmap = BitmapFactory.decodeFile(path, options) ?: return null
        return if (applyExif) applyExifOrientation(path, bitmap) else bitmap
    }

    /** Camera photos often store their rotation/mirror in EXIF only; BitmapFactory ignores it. */
    private fun applyExifOrientation(path: String, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val transform = ExifTransform.of(orientation)
        if (transform.isIdentity) return bitmap
        val matrix = Matrix().apply {
            if (transform.mirror) postScale(-1f, 1f)
            postRotate(transform.rotationDegrees.toFloat())
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            .also { if (it !== bitmap) bitmap.recycle() }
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

/**
 * EXIF orientation (1–8) as "mirror horizontally, then rotate clockwise". Pure, JVM-tested.
 * Values follow the EXIF spec (same constants as ExifInterface.ORIENTATION_*).
 */
data class ExifTransform(val mirror: Boolean, val rotationDegrees: Int) {
    val isIdentity get() = !mirror && rotationDegrees == 0

    companion object {
        fun of(orientation: Int): ExifTransform = when (orientation) {
            2 -> ExifTransform(mirror = true, rotationDegrees = 0)    // FLIP_HORIZONTAL
            3 -> ExifTransform(mirror = false, rotationDegrees = 180) // ROTATE_180
            4 -> ExifTransform(mirror = true, rotationDegrees = 180)  // FLIP_VERTICAL
            5 -> ExifTransform(mirror = true, rotationDegrees = 270)  // TRANSPOSE
            6 -> ExifTransform(mirror = false, rotationDegrees = 90)  // ROTATE_90
            7 -> ExifTransform(mirror = true, rotationDegrees = 90)   // TRANSVERSE
            8 -> ExifTransform(mirror = false, rotationDegrees = 270) // ROTATE_270
            else -> ExifTransform(mirror = false, rotationDegrees = 0) // NORMAL / undefined
        }
    }
}
