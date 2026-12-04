package com.phasma.launcher.launcher

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.phasma.launcher.core.theme.AppIconStyle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * How one app icon is drawn for an [AppIconStyle] (T-112, choices IC1 to IC5 of Q-52): what sits
 * behind ([Frame]) and what is drawn on it ([Content]). Pure rules, unit tested; drawn by
 * `AppIconImage`. The glyph is the monochrome layer of an adaptive icon (Android 13 themed icons,
 * T-107); an app without one keeps its own icon, without colour.
 */
data class AppIconLook(val frame: Frame, val content: Content, val dotted: Boolean = false) {

    enum class Frame {
        NONE,

        /** Dark disc (IC1, the T-107 look). */
        DISC,

        /** Fine ring over a light veil (IC2). */
        RING,

        /** Solid tile in the ink colour, the glyph cut out of it (IC3). */
        TILE,

        /** Disc in the app's own colour, softened (IC4). */
        SOFT,
    }

    enum class Content {
        /** The app's own icon, in colour. */
        ORIGINAL,

        /** The monochrome glyph. */
        GLYPH,

        /** The app's icon without colour. */
        GRAYSCALE,

        /** The first letters of the name (IC5). */
        INITIALS,

        /** Nothing to draw: a grey placeholder. */
        PLACEHOLDER,
    }

    companion object {
        fun of(style: AppIconStyle, hasGlyph: Boolean, hasIcon: Boolean): AppIconLook {
            if (style == AppIconStyle.TEXT) return AppIconLook(Frame.NONE, Content.INITIALS)
            if (!hasGlyph && !hasIcon) return AppIconLook(Frame.NONE, Content.PLACEHOLDER)
            if (style == AppIconStyle.ORIGINAL) {
                return AppIconLook(Frame.NONE, if (hasIcon) Content.ORIGINAL else Content.PLACEHOLDER)
            }
            if (!hasGlyph) {
                // No monochrome layer: the icon itself, grey, except IC4 where colour is the point.
                return AppIconLook(Frame.NONE, if (style == AppIconStyle.SOFT) Content.ORIGINAL else Content.GRAYSCALE)
            }
            return when (style) {
                AppIconStyle.DOTS -> AppIconLook(Frame.DISC, Content.GLYPH, dotted = true)
                AppIconStyle.LINE -> AppIconLook(Frame.RING, Content.GLYPH)
                AppIconStyle.TILE -> AppIconLook(Frame.TILE, Content.GLYPH)
                AppIconStyle.SOFT -> AppIconLook(Frame.SOFT, Content.GLYPH)
                AppIconStyle.ORIGINAL, AppIconStyle.TEXT -> error("handled above")
            }
        }

        /**
         * Up to two letters for IC5: the initials of the first two words ("Google Maps" → "GM"),
         * else the first two letters ("Agenda" → "Ag"); "?" for an empty name.
         */
        fun initials(label: String): String {
            val words = label.trim().split(Regex("\\s+")).filter { w -> w.firstOrNull()?.isLetterOrDigit() == true }
            return when {
                words.isEmpty() -> "?"
                words.size == 1 -> words[0].take(2).let { it.first().uppercase() + it.drop(1) }
                else -> (words[0].first().toString() + words[1].first()).uppercase()
            }
        }

        /**
         * The app's colour for IC4: [average] (the mean colour of its icon) kept in hue, its
         * saturation tamed and its lightness brought down so that a white glyph stays readable
         * (3:1, the WCAG contrast of graphics) whatever the icon. A grey icon gives a dark grey.
         */
        fun softened(average: Color): Color {
            val (h, s, l) = hsl(average)
            val soft = hslToColor(h, (s * 0.6f).coerceAtMost(0.55f), l.coerceIn(0.24f, 0.40f))
            return if (contrastWithWhite(soft) >= 3f) soft else hslToColor(h, s * 0.6f, 0.24f)
        }

        /** Contrast ratio between [color] (opaque) and white. */
        fun contrastWithWhite(color: Color): Float = 1.05f / (color.luminance() + 0.05f)

        private fun hsl(c: Color): Triple<Float, Float, Float> {
            val r = c.red
            val g = c.green
            val b = c.blue
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            val l = (mx + mn) / 2f
            val d = mx - mn
            if (d == 0f) return Triple(0f, 0f, l)
            val s = d / (1f - abs(2f * l - 1f))
            val h = when (mx) {
                r -> 60f * (((g - b) / d) % 6f)
                g -> 60f * ((b - r) / d + 2f)
                else -> 60f * ((r - g) / d + 4f)
            }.let { if (it < 0f) it + 360f else it }
            return Triple(h, s.coerceIn(0f, 1f), l)
        }

        private fun hslToColor(h: Float, s: Float, l: Float): Color =
            Color.hsl(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }
}
