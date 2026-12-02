package com.phasma.launcher.core.theme

/** Look of the launcher's own surfaces (dock, edit bar and buttons, widget picker tiles), T-71. */
enum class LauncherStyle(val label: String) {
    /**
     * "Matrice" (T-106): monochrome, solid near-black surfaces with a faint grid of dots, no
     * border; goes with the dot-matrix typeface and the monochrome icons. The default since T-106.
     */
    MATRIX("Matrice"),

    /** Frosted glass: the wallpaper blurred behind (API 31+), a translucent veil on top. */
    GLASSY("Verre dépoli"),

    /** Solid dark surfaces, nothing shows through. */
    OPAQUE("Opaque");

    companion object {
        val DEFAULT = MATRIX

        /** Stored name to value; unknown or missing → [DEFAULT]. */
        fun fromStored(name: String?): LauncherStyle = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/**
 * Launcher theme (T-71), kept in DataStore by [ThemeSettingsRepository]: [style], corner radius of
 * tiles, buttons and bars ([cornerRadiusDp], always within [MIN_RADIUS_DP]..[MAX_RADIUS_DP]) and
 * accent colour ([accentArgb], ARGB; null = the system colours, Material You on Android 12+).
 * T-106: [dotFont] draws the clocks, big numbers and titles in a dot-matrix typeface (Doto, OFL),
 * [monochromeIcons] draws the app icons in one colour (T-107). Nothing stored: the "Matrice" look
 * ([DEFAULT]), red accent included.
 */
data class PhasmaThemeSettings(
    val style: LauncherStyle = LauncherStyle.DEFAULT,
    val cornerRadiusDp: Int = DEFAULT_RADIUS_DP,
    val accentArgb: Int? = DEFAULT_ACCENT,
    val dotFont: Boolean = true,
    val monochromeIcons: Boolean = true,
) {
    companion object {
        const val MIN_RADIUS_DP = 0
        const val MAX_RADIUS_DP = 32

        /** The rounding of the widget picker tiles before T-71 (`LauncherShapes`, Q-23). */
        const val DEFAULT_RADIUS_DP = 20

        val DEFAULT = PhasmaThemeSettings()

        fun clampRadius(dp: Int): Int = dp.coerceIn(MIN_RADIUS_DP, MAX_RADIUS_DP)

        /** Accent of the "Matrice" look when none was ever chosen (T-106): a signal red. */
        const val DEFAULT_ACCENT: Int = 0xFFE5302A.toInt()

        /** Value stored for "system colours". */
        const val SYSTEM_ACCENT = "system"

        /** Accent to its stored form: `#AARRGGBB`, or [SYSTEM_ACCENT] for null. */
        fun encodeAccent(argb: Int?): String =
            if (argb == null) SYSTEM_ACCENT else "#%08X".format(argb)

        /**
         * Stored accent back to ARGB: never stored → [DEFAULT_ACCENT] (T-106); [SYSTEM_ACCENT] or
         * unreadable → null (system colours).
         */
        fun decodeAccent(stored: String?): Int? {
            if (stored == null) return DEFAULT_ACCENT
            if (!stored.startsWith("#")) return null
            val hex = stored.substring(1)
            if (hex.length != 8 || hex.any { Character.digit(it, 16) < 0 }) return null
            return hex.toLong(16).toInt()
        }

        /** Builds the settings from stored values, each one repaired on its own (bounds, unknown names). */
        fun fromStored(
            style: String?,
            radiusDp: Int?,
            accent: String?,
            dotFont: Boolean? = null,
            monochromeIcons: Boolean? = null,
        ): PhasmaThemeSettings = PhasmaThemeSettings(
            style = LauncherStyle.fromStored(style),
            cornerRadiusDp = clampRadius(radiusDp ?: DEFAULT_RADIUS_DP),
            accentArgb = decodeAccent(accent),
            dotFont = dotFont ?: true,
            monochromeIcons = monochromeIcons ?: true,
        )
    }
}

/** Accent colours offered by the settings (ARGB), after "Couleurs du système". */
object ThemeAccents {
    val presets: List<Pair<String, Int>> = listOf(
        "Rouge" to PhasmaThemeSettings.DEFAULT_ACCENT,
        "Violet" to 0xFFBB86FC.toInt(),
        "Bleu" to 0xFF64B5F6.toInt(),
        "Turquoise" to 0xFF4DD0E1.toInt(),
        "Vert" to 0xFF81C784.toInt(),
        "Ambre" to 0xFFFFC107.toInt(),
        "Corail" to 0xFFFF8A65.toInt(),
        "Rose" to 0xFFF48FB1.toInt(),
        "Blanc" to 0xFFFFFFFF.toInt(),
    )
}
