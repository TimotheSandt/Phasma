package com.phasma.launcher.lockscreen

import androidx.compose.ui.text.TextStyle
import com.phasma.launcher.core.theme.LocalLauncherTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.phasma.launcher.R
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared Compose UI for the lock screen.
 * Used by both LockScreenOverlayService and LockScreenActivity.
 *
 * @param screenState Screen State to show (name, compact widgets), null for the Default State.
 * @param wallpaperPath Optional path to the current wallpaper image.
 *                      When null, falls back to a solid black background.
 *                      Controlled by WallpaperRepository.isLockScreenWallpaperShared.
 */
@Composable
fun LockScreenUI(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
    wallpaperPath: String? = null,
    screenState: LockScreenStateDisplay? = null,
) {
    // Live clock — ticks every second
    var currentTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            currentTime = System.currentTimeMillis()
        }
    }

    val haptic = LocalHapticFeedback.current
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val unlockThreshold = -300f

    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEEE d MMMM", Locale.FRANCE) }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragOffset < unlockThreshold) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onUnlock()
                        }
                        dragOffset = 0f
                    },
                    onDragCancel = { dragOffset = 0f },
                    onVerticalDrag = { _, dragAmount -> dragOffset += dragAmount }
                )
            }
    ) {
        // ── Background ──────────────────────────────────────────────────────
        if (wallpaperPath != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(File(wallpaperPath))
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Dim overlay for text readability
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f))
            )
        } else {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        }

        // ── Clock and date ──────────────────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = timeFormat.format(Date(currentTime)),
                fontSize = 72.sp,
                // Dot font (T-106), else thin strokes as before.
                style = LocalLauncherTheme.current.let { if (it.hasDisplayFace) it.displayStyle else TextStyle(fontWeight = FontWeight.Thin) },
                color = Color.White,
            )

            Text(
                text = dateFormat.format(Date(currentTime)),
                fontSize = 18.sp,
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 8.dp),
            )

            // Active (or kept) Screen State: its name and compact widgets (T-49).
            screenState?.let { LockScreenStateBlock(it, Modifier.padding(top = 24.dp)) }

            Text(
                text = stringResource(R.string.swipe_to_unlock),
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.padding(top = 48.dp),
            )
        }
    }
}

/** Name of the Screen State and its compact widgets, under the date. */
@Composable
private fun LockScreenStateBlock(state: LockScreenStateDisplay, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = state.name,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = Color(state.accentColor.toInt()),
        )
        state.widgets.forEach { widget ->
            Text(text = widget.title, fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
            widget.lines.forEach { (label, value) ->
                Text(text = "$label : $value", fontSize = 15.sp, color = Color.White)
            }
        }
    }
}
