package com.phasma.launcher.core.theme

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/** Icons missing from material-icons-core, drawn on the usual 24 × 24 grid (audit UI P2-7). */
object PhasmaIcons {

    /** Three stacked sheets: depth layers ("Profondeur", Screen States). */
    val Layers: ImageVector by lazy {
        materialIcon(name = "Phasma.Layers") {
            materialPath {
                // Top sheet.
                moveTo(12f, 3f); lineTo(2f, 9f); lineTo(12f, 15f); lineTo(22f, 9f); close()
            }
            materialPath {
                // Lower sheet, seen under the top one.
                moveTo(4.1f, 12.3f); lineTo(2f, 13.6f); lineTo(12f, 19.6f); lineTo(22f, 13.6f); lineTo(19.9f, 12.3f)
                lineTo(12f, 17.1f); close()
            }
        }
    }

    /** Three level bars: sound per app. */
    val Sound: ImageVector by lazy {
        materialIcon(name = "Phasma.Sound") {
            materialPath {
                moveTo(4f, 9f); lineTo(8f, 9f); lineTo(8f, 15f); lineTo(4f, 15f); close()
                moveTo(10f, 4f); lineTo(14f, 4f); lineTo(14f, 20f); lineTo(10f, 20f); close()
                moveTo(16f, 7f); lineTo(20f, 7f); lineTo(20f, 17f); lineTo(16f, 17f); close()
            }
        }
    }

    /** Landscape in a frame (sky cut out, mountains filled): wallpaper. */
    val Wallpaper: ImageVector by lazy {
        materialIcon(name = "Phasma.Wallpaper") {
            materialPath {
                moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close()
                moveTo(6f, 6f); lineTo(6f, 15.5f); lineTo(9.5f, 11f); lineTo(12.5f, 14.5f); lineTo(15f, 11.5f)
                lineTo(18f, 15.5f); lineTo(18f, 6f); close()
            }
        }
    }

    /** Four rounded squares: widgets. */
    val Widgets: ImageVector by lazy {
        materialIcon(name = "Phasma.Widgets") {
            materialPath {
                moveTo(3f, 3f); lineTo(11f, 3f); lineTo(11f, 11f); lineTo(3f, 11f); close()
                moveTo(13f, 3f); lineTo(21f, 3f); lineTo(21f, 11f); lineTo(13f, 11f); close()
                moveTo(3f, 13f); lineTo(11f, 13f); lineTo(11f, 21f); lineTo(3f, 21f); close()
                moveTo(13f, 13f); lineTo(21f, 13f); lineTo(21f, 21f); lineTo(13f, 21f); close()
            }
        }
    }

    /** Grid of nine dots: the category tiles of the drawer. */
    val Apps: ImageVector by lazy {
        materialIcon(name = "Phasma.Apps") {
            materialPath {
                for (row in 0..2) for (col in 0..2) {
                    val x = 4f + col * 7f
                    val y = 4f + row * 7f
                    moveTo(x, y); lineTo(x + 4f, y); lineTo(x + 4f, y + 4f); lineTo(x, y + 4f); close()
                }
            }
        }
    }

    /** Two bars: pause ("Suspendre"). */
    val Pause: ImageVector by lazy {
        materialIcon(name = "Phasma.Pause") {
            materialPath {
                moveTo(6f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(6f, 19f); close()
                moveTo(14f, 5f); lineTo(18f, 5f); lineTo(18f, 19f); lineTo(14f, 19f); close()
            }
        }
    }

    /** Four corners pointing out: make an icon or a folder large (T-108). */
    val Expand: ImageVector by lazy {
        materialIcon(name = "Phasma.Expand") {
            materialPath {
                moveTo(3f, 3f); lineTo(10f, 3f); lineTo(10f, 5f); lineTo(5f, 5f); lineTo(5f, 10f); lineTo(3f, 10f); close()
                moveTo(21f, 3f); lineTo(21f, 10f); lineTo(19f, 10f); lineTo(19f, 5f); lineTo(14f, 5f); lineTo(14f, 3f); close()
                moveTo(21f, 21f); lineTo(14f, 21f); lineTo(14f, 19f); lineTo(19f, 19f); lineTo(19f, 14f); lineTo(21f, 14f); close()
                moveTo(3f, 21f); lineTo(3f, 14f); lineTo(5f, 14f); lineTo(5f, 19f); lineTo(10f, 19f); lineTo(10f, 21f); close()
            }
        }
    }

    /** Four corners pointing in: back to one cell (T-108). */
    val Collapse: ImageVector by lazy {
        materialIcon(name = "Phasma.Collapse") {
            materialPath {
                moveTo(8f, 3f); lineTo(10f, 3f); lineTo(10f, 10f); lineTo(3f, 10f); lineTo(3f, 8f); lineTo(8f, 8f); close()
                moveTo(14f, 3f); lineTo(16f, 3f); lineTo(16f, 8f); lineTo(21f, 8f); lineTo(21f, 10f); lineTo(14f, 10f); close()
                moveTo(14f, 14f); lineTo(21f, 14f); lineTo(21f, 16f); lineTo(16f, 16f); lineTo(16f, 21f); lineTo(14f, 21f); close()
                moveTo(3f, 14f); lineTo(10f, 14f); lineTo(10f, 21f); lineTo(8f, 21f); lineTo(8f, 16f); lineTo(3f, 16f); close()
            }
        }
    }
}
