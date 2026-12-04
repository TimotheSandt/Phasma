package com.phasma.launcher.lockscreen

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

/**
 * The subject of [wallpaper] (its nearest depth layer) for [LockLayout.BEHIND_SUBJECT] (T-115,
 * VE1), read off the main thread; null in the other layout or without layers.
 */
@Composable
internal fun rememberSubjectLayer(wallpaper: WallpaperEntity?, layout: LockLayout, repository: WallpaperRepository): ImageBitmap? {
    var subject by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(wallpaper?.id, wallpaper?.layerPathsJson, layout) {
        subject = if (layout == LockLayout.BEHIND_SUBJECT) repository.loadNearestLayer(wallpaper)?.asImageBitmap() else null
    }
    return subject
}
