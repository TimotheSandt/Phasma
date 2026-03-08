package com.phasma.launcher.lockscreen

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phasma.launcher.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared Compose UI for the lock screen.
 * Used by both LockScreenOverlayService and LockScreenActivity.
 *
 * Displays:
 *  - Clock (analog or digital, configurable)
 *  - Date
 *  - Compact widgets
 *  - Swipe-up to unlock gesture with haptic feedback
 */
@Composable
fun LockScreenUI(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val unlockThreshold = -300f // Swipe up threshold in px

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragOffset < unlockThreshold) {
                            // TODO: Trigger haptic feedback (EFFECT_CLICK)
                            onUnlock()
                        }
                        dragOffset = 0f
                    },
                    onVerticalDrag = { _, dragAmount ->
                        dragOffset += dragAmount
                    }
                )
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Clock
            val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
            Text(
                text = timeFormat.format(Date()),
                fontSize = 72.sp,
                fontWeight = FontWeight.Thin,
                color = Color.White,
            )

            // Date
            val dateFormat = SimpleDateFormat("EEEE d MMMM", Locale.FRANCE)
            Text(
                text = dateFormat.format(Date()),
                fontSize = 18.sp,
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 8.dp),
            )

            // TODO: Compact widgets area

            // Unlock hint
            Text(
                text = stringResource(R.string.swipe_to_unlock),
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.padding(top = 48.dp),
            )
        }
    }
}
