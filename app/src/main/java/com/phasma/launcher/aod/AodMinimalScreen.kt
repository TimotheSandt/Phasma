package com.phasma.launcher.aod

import com.phasma.launcher.core.theme.ScreenEdges
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.text.TextStyle
import com.phasma.launcher.core.theme.LocalLauncherTheme
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.ZoneId

/** [DatePatterns] of the device (ICU of Android, CLDR skeletons). */
private val AndroidDatePatterns = DatePatterns { locale, skeleton -> DateFormat.getBestDateTimePattern(locale, skeleton) }

/** Dim grey text: few lit pixels on OLED. */
private val ClockColor = Color(0xFFBDBDBD)
private val DimColor = Color(0xFF8A8A8A)

/**
 * Minimal AOD screen (T-60): large clock, date, at most two compact widgets ([AodWidgetChoice]).
 * Pure black background (OLED pixels off), thin grey text, no panel behind the widgets.
 * The whole column moves by [rememberBurnInShift] (T-61) in its draw layer.
 */
@Composable
fun AodMinimalScreen(widgets: AodWidgets, modifier: Modifier = Modifier, contours: ImageBitmap? = null) {
    val shift = rememberBurnInShift()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        // VE2 (T-115): only the borders of the wallpaper's layers, dim and fine, shifted with the rest.
        contours?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().burnInShift(shift))
        }
        Column(
            // T-129: 32 dp from the sides at least, with room for the burn-in shift.
            modifier = Modifier.padding(horizontal = ScreenEdges.SIDE * 2).burnInShift(shift),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AodClock()
            widgets.stateName?.let { name ->
                Text(
                    text = name,
                    fontSize = 14.sp,
                    color = DimColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
            widgets.widgets.take(AodWidgetChoice.MAX_WIDGETS).forEach { widget ->
                AodCompactWidgetView(widget, Modifier.padding(top = 16.dp))
            }
        }
    }
}

/** Time and date; recomposed once a minute only (this scope), never every second. */
@Composable
private fun AodClock() {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(AodTimeFormat.millisUntilNextMinute(value))
        }
    }
    val zone = ZoneId.systemDefault()
    Text(
        text = AodTimeFormat.time(now, zone, locale, DateFormat.is24HourFormat(context)),
        fontSize = 96.sp,
        // Dot font (T-106): medium dots, few pixels lit; otherwise thin strokes, as before.
        style = LocalLauncherTheme.current.let { if (it.dotFont) it.displayStyle.copy(fontWeight = FontWeight.Medium) else if (it.hasDisplayFace) it.displayStyle else TextStyle(fontWeight = FontWeight.Thin) },
        color = ClockColor,
    )
    Text(
        text = AodTimeFormat.date(now, zone, locale, AndroidDatePatterns),
        fontSize = 16.sp,
        color = DimColor,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun AodCompactWidgetView(widget: AodCompactWidget, modifier: Modifier = Modifier) {
    Column(modifier = modifier.widthIn(max = 280.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(widget.title, fontSize = 12.sp, color = DimColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        widget.rows.forEach { (label, value) ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, fontSize = 13.sp, color = DimColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, fontSize = 13.sp, color = ClockColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
