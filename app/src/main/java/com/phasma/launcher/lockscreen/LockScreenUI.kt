package com.phasma.launcher.lockscreen

import com.phasma.launcher.core.theme.safeScreenMargins
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.TextStyle
import com.phasma.launcher.core.theme.LocalLauncherTheme
import androidx.compose.foundation.background
import com.phasma.launcher.core.theme.LockLayout
import com.phasma.launcher.core.theme.LockLook
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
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
    /** T-115 (VE1): the clock behind the subject, with info pills. */
    layout: LockLayout = LockLayout.DEFAULT,
    /** The nearest layer of the wallpaper, drawn over the clock in [LockLayout.BEHIND_SUBJECT]. */
    subject: ImageBitmap? = null,
    /** T-128: veil, clock size, date, pills and hint, as set in the settings. */
    look: LockLook = LockLook.DEFAULT,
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
                    .background(Color.Black.copy(alpha = look.veil))
            )
        } else {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        }

        if (layout == LockLayout.BEHIND_SUBJECT) {
            BehindSubjectLayout(currentTime, timeFormat, dateFormat, subject, screenState, look)
            return@Box
        }

        // ── Clock and date ──────────────────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxSize()
                // T-129: clear of the bars and the cut-out, 32 dp at least (overlay windows get no insets).
                .padding(safeScreenMargins(PaddingValues(32.dp))),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = timeFormat.format(Date(currentTime)),
                fontSize = 72.sp * look.clockSize.scale,
                // Dot font (T-106), else thin strokes as before.
                style = LocalLauncherTheme.current.let { if (it.hasDisplayFace) it.displayStyle else TextStyle(fontWeight = FontWeight.Thin) },
                color = Color.White,
            )

            if (look.showDate) {
                Text(
                    text = dateFormat.format(Date(currentTime)),
                    fontSize = 18.sp,
                    color = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            // Active (or kept) Screen State: its name and compact widgets (T-49).
            screenState?.let { LockScreenStateBlock(it, Modifier.padding(top = 24.dp)) }

            if (look.showHint) {
                Text(
                    text = stringResource(R.string.swipe_to_unlock),
                    fontSize = 14.sp,
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(top = 48.dp),
                )
            }
        }
    }
}

/**
 * VE1 (T-115): the date above a big clock high on the screen, the subject of the wallpaper (its
 * nearest layer, [subject]) drawn over the clock, then three info pills and the Screen State low
 * on the screen. Without layers the clock simply stays in front.
 */
@Composable
private fun BehindSubjectLayout(
    now: Long,
    timeFormat: SimpleDateFormat,
    dateFormat: SimpleDateFormat,
    subject: ImageBitmap?,
    screenState: LockScreenStateDisplay?,
    look: LockLook,
) {
    val theme = LocalLauncherTheme.current
    val clock = 120.sp * look.clockSize.scale
    Box(Modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            // T-129: under the status bar and the cut-out, 72 dp from the top at least.
            modifier = Modifier.fillMaxWidth().padding(safeScreenMargins(PaddingValues(top = 48.dp))).padding(top = 24.dp),
        ) {
            if (look.showDate) Text(dateFormat.format(Date(now)), fontSize = 18.sp, color = Color.White.copy(alpha = 0.9f))
            Text(
                text = timeFormat.format(Date(now)),
                fontSize = clock,
                lineHeight = clock,
                style = if (theme.hasDisplayFace) theme.displayStyle else TextStyle(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
        }
        // Same crop as the wallpaper under it: the subject lands exactly on itself, under the same
        // veil as the wallpaper (tinted only where the subject is opaque).
        subject?.let {
            Image(
                it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = ColorFilter.tint(Color.Black.copy(alpha = look.veil), BlendMode.SrcAtop),
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            // T-129: 16 dp above the navigation bar or above 32 dp, the larger (48 dp from the bottom at least).
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(safeScreenMargins(PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp)))
                .padding(bottom = 16.dp),
        ) {
            val pills = if (look.showPills) rememberLockPills(screenState?.name) else emptyList()
            if (pills.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pills.forEach { pill ->
                        Text(
                            pill,
                            fontSize = 13.sp,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(50))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            screenState?.takeIf { it.widgets.isNotEmpty() }?.let { LockScreenStateBlock(it) }
            if (look.showHint) Text(stringResource(R.string.swipe_to_unlock), fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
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
