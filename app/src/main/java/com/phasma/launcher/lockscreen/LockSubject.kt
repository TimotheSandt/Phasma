package com.phasma.launcher.lockscreen

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.phasma.launcher.core.data.entity.WallpaperEntity
import com.phasma.launcher.core.theme.LockLayout
import com.phasma.launcher.wallpaper.WallpaperRepository
import kotlinx.coroutines.CancellationException

private const val TAG = "LockSubject"

/**
 * The subject of [wallpaper] (its nearest depth layer) for [LockLayout.BEHIND_SUBJECT] (T-115,
 * VE1), read off the main thread; null in the other layout, without layers, or when the layer
 * cannot be read (the clock then simply stays in front: the lock screen never crashes on it).
 */
@Composable
internal fun rememberSubjectLayer(wallpaper: WallpaperEntity?, layout: LockLayout, repository: WallpaperRepository): ImageBitmap? {
    var subject by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(wallpaper?.id, wallpaper?.layerPathsJson, layout) {
        // The old subject must not stay over the new wallpaper while the new one is read.
        subject = null
        if (layout != LockLayout.BEHIND_SUBJECT) return@LaunchedEffect
        subject = try {
            repository.loadNearestLayer(wallpaper)?.asImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Subject layer not read", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Subject layer not read, out of memory", e)
            null
        }
    }
    return subject
}
