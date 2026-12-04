package com.phasma.launcher.widgets.official.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Icons of the device and media widgets (T-131, T-133), missing from material-icons-core, drawn on the usual
 * 24 × 24 grid. [Icon] tints them. Shapes with a slash use the even-odd rule, so the slash shows
 * as a cut where it crosses the shape.
 */
internal object DeviceIcons {
    private fun icon(name: String, path: String, evenOdd: Boolean = false): ImageVector =
        ImageVector.Builder("Phasma.$name", 24.dp, 24.dp, 24f, 24f)
            .addPath(
                pathData = addPathNodes(path),
                pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
                fill = SolidColor(Color.Black),
            )
            .build()

    private const val SLASH = "M2.7 1.3L22.7 21.3L21.3 22.7L1.3 2.7Z"
    private const val WEDGE = "M12 20.5L1.2 8.7A15.5 15.5 0 0 1 22.8 8.7Z"
    private const val BELL = "M12 22c1.1 0 2-.9 2-2h-4c0 1.1.9 2 2 2z" +
        "M18 16v-5c0-3.07-1.64-5.64-4.5-6.32V4c0-.83-.67-1.5-1.5-1.5S10.5 3.17 10.5 4v.68C7.63 5.36 6 7.92 6 11v5l-2 2v1h16v-1z"

    val Wifi by lazy { icon("Wifi", WEDGE) }
    val WifiOff by lazy { icon("WifiOff", WEDGE + SLASH, evenOdd = true) }
    val Signal by lazy { icon("Signal", "M3 18h3v3H3zM8 14h3v7H8zM13 9h3v12h-3zM18 4h3v17h-3z") }
    val Airplane by lazy {
        icon("Airplane", "M21 16v-2l-8-5V3.5C13 2.67 12.33 2 11.5 2S10 2.67 10 3.5V9l-8 5v2l8-2.5V19l-2 1.5V22l3.5-1 3.5 1v-1.5L13 19v-5.5z")
    }
    val Bluetooth by lazy {
        icon(
            "Bluetooth",
            "M17.71 7.71L12 2h-1v7.59L6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 11 14.41V22h1l5.71-5.71-4.3-4.29z" +
                "M13 5.83l1.88 1.88L13 9.59zM14.88 16.29L13 18.17v-3.76z",
            evenOdd = true,
        )
    }
    val DoNotDisturb by lazy { icon("DoNotDisturb", "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20zM7 11h10v2H7z", evenOdd = true) }
    val Torch by lazy { icon("Torch", "M6 2h12v3H6zM6 7h12v1l-2 3v11H8V11L6 8z") }
    val Bell by lazy { icon("Bell", BELL) }
    val BellOff by lazy { icon("BellOff", BELL + SLASH, evenOdd = true) }
    val Vibrate by lazy { icon("Vibrate", "M8 3h8v18H8zM4.5 7h2v10h-2zM17.5 7h2v10h-2zM1 9.5h2v5H1zM21 9.5h2v5h-2z") }
    val Music by lazy { icon("Music", "M12 3v10.55A4 4 0 1 0 14 17V7h4V3z") }
    val SkipNext by lazy { icon("SkipNext", "M6 18l8.5-6L6 6zM16 6h2v12h-2z") }
    val SkipPrevious by lazy { icon("SkipPrevious", "M6 6h2v12H6zM9.5 12L18 18V6z") }
    val Mic by lazy {
        icon("Mic", "M12 14a3 3 0 0 0 3-3V5a3 3 0 0 0-6 0v6a3 3 0 0 0 3 3zM17.3 11c0 3-2.54 5.1-5.3 5.1S6.7 14 6.7 11H5c0 3.41 2.72 6.23 6 6.72V21h2v-3.28c3.28-.48 6-3.3 6-6.72z")
    }
    val Rotation by lazy { icon("Rotation", "M9 1.5L22.5 15L15 22.5L1.5 9ZM9 4.3L19.7 15L15 19.7L4.3 9Z", evenOdd = true) }
}
