package com.phasma.launcher.launcher

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix

/**
 * Monochrome app icons (T-107, "Matrice" look): an app that ships a monochrome layer in its
 * adaptive icon (Android 13 themed icons) is drawn as a light glyph on a dark disc; any other
 * app keeps its icon, in shades of grey. Pure rules, unit tested; drawn by `AppIconImage`.
 */
object MonochromeIcons {

    /** How an icon is drawn. */
    enum class Look {
        /** The app's own icon, in colour. */
        ORIGINAL,

        /** The monochrome glyph on a disc. */
        GLYPH,

        /** The app's icon without colour (no monochrome layer). */
        GRAYSCALE,

        /** No bitmap at all: a grey placeholder. */
        NONE,
    }

    fun look(monochrome: Boolean, hasGlyph: Boolean, hasIcon: Boolean): Look = when {
        monochrome && hasGlyph -> Look.GLYPH
        !hasIcon -> Look.NONE
        monochrome -> Look.GRAYSCALE
        else -> Look.ORIGINAL
    }

    /**
     * Bounds of an adaptive icon layer for an icon of [width] × [height]: as the system lays
     * them, a quarter of the size beyond each edge (the layer is 108 dp for a 72 dp icon).
     */
    fun layerBounds(width: Int, height: Int): List<Int> =
        listOf(-width / 4, -height / 4, width + width / 4, height + height / 4)

    /** Disc behind a glyph, and the glyph. */
    val DISC = Color(0xFF1E1E1E)
    val GLYPH_COLOR = Color(0xFFF2F2F2)

    /** Drops the colour of an icon without a glyph. */
    val GRAYSCALE_FILTER: ColorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
}
