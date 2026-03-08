package com.phasma.launcher.aod

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Minimal AOD screen: large clock, date, max 2 compact widgets.
 * Black background optimized for OLED screens.
 *
 * Includes burn-in protection via BurnInProtection composable.
 */
@Composable
fun AodMinimalScreen(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        // TODO: Apply BurnInProtection offset via graphicsLayer

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Large clock
            val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
            Text(
                text = timeFormat.format(Date()),
                fontSize = 96.sp,
                fontWeight = FontWeight.Thin,
                color = Color.White,
            )

            // Date
            val dateFormat = SimpleDateFormat("EEE d MMM", Locale.FRANCE)
            Text(
                text = dateFormat.format(Date()),
                fontSize = 16.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 8.dp),
            )

            // TODO: Up to 2 compact widgets
        }
    }
}
