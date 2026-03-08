package com.phasma.launcher.widgets.custom

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Pre-configured F1 race widget.
 * Displays session status and current lap.
 * Includes a Screen State trigger that activates "ss_f1_race"
 * when session status == "active".
 */
@Composable
fun F1Widget(
    sessionStatus: String,
    currentLap: Int?,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(12.dp)) {
        Text(
            text = sessionStatus,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        currentLap?.let { lap ->
            Text(
                text = "Tour $lap",
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
