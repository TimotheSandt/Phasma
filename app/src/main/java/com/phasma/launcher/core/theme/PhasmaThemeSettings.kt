package com.phasma.launcher.core.theme

/**
 * Look of the launcher's own surfaces (dock, edit bar and buttons, widget picker tiles, widget
 * cards), T-71. Since T-109 (redesign, Q-52) each style also brings its own accent, rounding and
 * typeface ([defaults]), applied when the style is chosen and then changeable one by one.
 */
enum class LauncherStyle(val label: String) {
    /**
     * "Matrice" (T-106): monochrome, solid near-black surfaces with a faint grid of dots, no
     * border; goes with the dot-matrix typeface and the monochrome icons. The default since T-106.
     */
    MATRIX("Matrice"),

    /** D2 "Strates" (T-109): dark green-grey translucent cards, rounded face, coral accent. */
    STRATA("Strates"),

    /** D3 "Spectre" (T-109): frosted glass, thin serif for the clock and titles, icy accent. */
    SPECTRE("Spectre"),

    /** D4 "Instrument" (T-109): light paper-like cards with dark text, technical face, orange. */
    INSTRUMENT("Instrument"),

    /** D5 "Index" (T-109): flat cobalt surfaces, white accent, one tight sans-serif face in heavy weights. */
    INDEX("Index"),

    /** Frosted glass: the wallpaper blurred behind (API 31+), a translucent veil on top. */
    GLASSY("Verre dépoli"),

    /** Solid dark surfaces, nothing shows through. */
    OPAQUE("Opaque");

    /** Accent, rounding and typeface that come with the style (T-109). */
    val defaults: StyleDefaults
        get() = when (this) {
            MATRIX -> StyleDefaults(PhasmaThemeSettings.DEFAULT_ACCENT, PhasmaThemeSettings.DEFAULT_RADIUS_DP, PhasmaTypeface.DOTS)
            GLASSY -> StyleDefaults(
                PhasmaThemeSettings.DEFAULT_ACCENT, PhasmaThemeSettings.DEFAULT_RADIUS_DP, PhasmaTypeface.DOTS,
                motion = MotionStyle.APPEAR, transition = StateChangeStyle.CROSSFADE,
            )
            OPAQUE -> StyleDefaults(
                PhasmaThemeSettings.DEFAULT_ACCENT, PhasmaThemeSettings.DEFAULT_RADIUS_DP, PhasmaTypeface.DOTS,
                motion = MotionStyle.SOBER, transition = StateChangeStyle.CROSSFADE,
            )
            STRATA -> StyleDefaults(
                0xFFFF7A59.toInt(), 18, PhasmaTypeface.ROUNDED, iconStyle = AppIconStyle.LINE,
                motion = MotionStyle.SPRING, transition = StateChangeStyle.DEPTH,
            )
            SPECTRE -> StyleDefaults(
                0xFF9FE3FF.toInt(), 26, PhasmaTypeface.SERIF, WidgetCardStyle.GLASS, AppIconStyle.LINE,
                motion = MotionStyle.APPEAR, transition = StateChangeStyle.CROSSFADE,
            )
            INSTRUMENT -> StyleDefaults(
                0xFFFF5A1F.toInt(), 10, PhasmaTypeface.TECHNICAL, WidgetCardStyle.MODULE, AppIconStyle.TILE,
                motion = MotionStyle.SPRING, transition = StateChangeStyle.INK,
            )
            INDEX -> StyleDefaults(
                0xFFFFFFFF.toInt(), 14, PhasmaTypeface.TIGHT, iconStyle = AppIconStyle.TEXT,
                motion = MotionStyle.SOBER, transition = StateChangeStyle.CROSSFADE,
            )
        }

    /** The wallpaper is blurred behind the surfaces (API 31+): frosted glass and "Spectre". */
    val blurs: Boolean get() = this == GLASSY || this == SPECTRE

    companion object {
        val DEFAULT = MATRIX

        /** Stored name to value; unknown or missing → [DEFAULT]. */
        fun fromStored(name: String?): LauncherStyle = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/**
 * What a [LauncherStyle] brings when chosen (T-109): accent (ARGB), rounding (dp), typeface, widget
 * look and app icon look (T-112), motion and Screen State transition (T-116).
 */
data class StyleDefaults(
    val accentArgb: Int,
    val radiusDp: Int,
    val typeface: PhasmaTypeface,
    val widgetStyle: WidgetCardStyle = WidgetCardStyle.CARD,
    val iconStyle: AppIconStyle = AppIconStyle.DOTS,
    val motion: MotionStyle = MotionStyle.MATRIX,
    val transition: StateChangeStyle = StateChangeStyle.DOTS,
)

/**
 * How the launcher's elements move (T-116, choices MO1, MO3 to MO5 of Q-52; MO2, the depth
 * parallax, is the parallax switch of the home settings). All of them stop when Android's
 * "Supprimer les animations" is on.
 */
enum class MotionStyle(val label: String, val summary: String) {
    /** MO1: a press sinks the item, the release bounces a little. */
    SPRING("Ressort", "Un appui enfonce, le relâché rebondit un peu"),

    /** MO3: items arrive in a wave of dots (300 ms). The signature of "Matrice". */
    MATRIX("Matrice", "Les éléments arrivent en vague de points"),

    /** MO4: items come up from a blur. */
    APPEAR("Apparition", "Du flou vers le net, en montant un peu"),

    /** MO5: a 150 ms fade, nothing else. */
    SOBER("Sobre", "Un fondu court, rien d'autre");

    companion object {
        fun fromStored(name: String?): MotionStyle? = entries.firstOrNull { it.name == name }
    }
}

/** How the screen changes when a Screen State starts or ends (T-116, choices TR1 to TR4 of Q-52). */
enum class StateChangeStyle(val label: String, val summary: String) {
    /** TR1: a wave of dots crosses the screen and leaves the new state behind it. */
    DOTS("Balayage de points", "Une vague de points traverse l'écran"),

    /** TR2: the screen opens from its middle line and settles. */
    DEPTH("Rideau de profondeur", "L'écran s'ouvre depuis le milieu et se pose"),

    /** TR3: the new state flows from the bottom of the screen in a circle of its colour. */
    INK("Encre", "La couleur du nouvel état coule depuis le bas"),

    /** TR4: the old state fades under the new one (300 ms). */
    CROSSFADE("Fondu enchaîné", "Le plus discret");

    companion object {
        fun fromStored(name: String?): StateChangeStyle? = entries.firstOrNull { it.name == name }
    }
}

/** How the app icons are drawn (T-112, choices IC1 to IC5 of Q-52, plus the apps' own colours). */
enum class AppIconStyle(val label: String, val summary: String) {
    /** The apps' own icons, in colour (the look before T-106). */
    ORIGINAL("Couleurs d'origine", "L'icône de chaque app, telle quelle"),

    /** IC1: the glyph made of dots on a dark disc, the "Matrice" look of 0.12 (T-107). */
    DOTS("Pointillés", "Le dessin de l'app en points sur une pastille sombre"),

    /** IC2: the glyph alone in a fine ring over a light veil. */
    LINE("Trait fin", "Le dessin de l'app dans un cercle fin, discret sur un fond chargé"),

    /** IC3: a solid tile in the ink colour, the glyph cut out of it. */
    TILE("Pastilles pleines", "Une tuile pleine, le dessin de l'app en creux"),

    /** IC4: the app's own colour, softened, behind a white glyph. */
    SOFT("Couleurs adoucies", "La couleur de chaque app, adoucie, et un dessin blanc"),

    /** IC5: no icon, the first letters of the name. */
    TEXT("Sans icône", "Les initiales de l'app à la place de l'icône");

    companion object {
        /** Stored name to value; unknown or missing → null (the style's own). */
        fun fromStored(name: String?): AppIconStyle? = entries.firstOrNull { it.name == name }
    }
}

/** Look of the official widgets' cards (T-112, choices WS1 to WS4 of Q-52; WS5 is the depth of each widget, T-30). */
enum class WidgetCardStyle(val label: String, val summary: String) {
    /** WS1: the style's own solid card. */
    CARD("Carte pleine", "Un fond plein aux couleurs du style, toujours lisible"),

    /** WS2: the wallpaper blurred behind (Android 12+), a light veil and a fine border. */
    GLASS("Verre", "Le fond d'écran flouté derrière (Android 12+), un voile sombre avant"),

    /** WS3: the card with a fine frame and an accent mark at its top, like an instrument. */
    MODULE("Module", "Un cadre fin et un repère de la couleur d'accent, pour les données"),

    /** WS4: almost no card, a soft dark veil so that the text stays readable. */
    FLAT("Plat sur le fond", "Presque sans carte : un voile sombre léger garde le texte lisible");

    companion object {
        /** Stored name to value; unknown or missing → null (the style's own). */
        fun fromStored(name: String?): WidgetCardStyle? = entries.firstOrNull { it.name == name }
    }
}

/**
 * Typeface of the clocks, big numbers and titles, with its caption face (T-111, choices TY1 to
 * TY5 of Q-52). All under the SIL Open Font License 1.1 (see `PhasmaFonts`).
 */
enum class PhasmaTypeface(val label: String) {
    /** TY1: Doto (dots) and Space Mono captions in capitals, the "Matrice" pair (T-106). */
    DOTS("Points (Doto)"),

    /** TY2: Unbounded, wide and rounded, Inter Tight captions. */
    ROUNDED("Arrondie (Unbounded)"),

    /** TY3: Instrument Serif, thin and tall, Inter Tight captions. */
    SERIF("Serif fine (Instrument Serif)"),

    /** TY4: Geist and Geist Mono captions in capitals. */
    TECHNICAL("Technique (Geist)"),

    /** TY5: Inter Tight alone, in heavy weights. */
    TIGHT("Compacte (Inter Tight)"),

    /** The system face, light (the look before T-106). */
    SYSTEM("Police du système");

    companion object {
        /** Stored name to value; unknown or missing → null (the style's own typeface). */
        fun fromStored(name: String?): PhasmaTypeface? = entries.firstOrNull { it.name == name }
    }
}

/**
 * Launcher theme (T-71), kept in DataStore by [ThemeSettingsRepository]: [style], corner radius of
 * tiles, buttons and bars ([cornerRadiusDp], always within [MIN_RADIUS_DP]..[MAX_RADIUS_DP]) and
 * accent colour ([accentArgb], ARGB; null = the system colours, Material You on Android 12+).
 * T-106: [dotFont] draws the clocks, big numbers and titles in a dot-matrix typeface (Doto, OFL),
 * [monochromeIcons] draws the app icons in one colour (T-107). Nothing stored: the "Matrice" look
 * ([DEFAULT]), red accent included.
 * T-109/T-111: [typeface] is the face chosen by hand, null meaning the style's own one (its
 * [StyleDefaults]); [dotFont] off still means the system face (the "Police à points" switch of
 * T-106). Radius and accent never stored are the style's own.
 */
data class PhasmaThemeSettings(
    val style: LauncherStyle = LauncherStyle.DEFAULT,
    val cornerRadiusDp: Int = DEFAULT_RADIUS_DP,
    val accentArgb: Int? = DEFAULT_ACCENT,
    val dotFont: Boolean = true,
    val monochromeIcons: Boolean = true,
    val typeface: PhasmaTypeface? = null,
    /** Look of the widget cards chosen by hand (T-112); null: the style's own. */
    val widgetStyle: WidgetCardStyle? = null,
    /** Look of the app icons chosen by hand (T-112); null: the style's own, or [AppIconStyle.ORIGINAL] with [monochromeIcons] off. */
    val iconStyle: AppIconStyle? = null,
    /** Motion chosen by hand (T-116); null: the style's own. */
    val motion: MotionStyle? = null,
    /** Screen State transition chosen by hand (T-116); null: the style's own. */
    val transition: StateChangeStyle? = null,
) {
    /** The motion actually used: the chosen one, else the style's. */
    val effectiveMotion: MotionStyle get() = motion ?: style.defaults.motion

    /** The Screen State transition actually used: the chosen one, else the style's. */
    val effectiveTransition: StateChangeStyle get() = transition ?: style.defaults.transition

    /** The widget look actually drawn: the chosen one, else the style's. */
    val effectiveWidgetStyle: WidgetCardStyle get() = widgetStyle ?: style.defaults.widgetStyle

    /**
     * Settings with the look of a Screen State (T-110): [stateStyle] null or equal to [style]
     * keeps these settings; another style brings its whole look (accent, rounding, typeface,
     * widget look, motion and transition, T-116), the icon choice being kept (a style chosen by hand, or the new style's own).
     */
    fun forState(stateStyle: LauncherStyle?): PhasmaThemeSettings {
        if (stateStyle == null || stateStyle == style) return this
        val defaults = stateStyle.defaults
        return copy(
            style = stateStyle,
            cornerRadiusDp = defaults.radiusDp,
            accentArgb = defaults.accentArgb,
            dotFont = true,
            typeface = null,
            widgetStyle = null,
            motion = null,
            transition = null,
        )
    }

    /**
     * The icon look actually drawn: the chosen one, else the apps' own colours when the
     * "Icônes monochromes" switch of T-107 was turned off, else the style's.
     */
    val effectiveIconStyle: AppIconStyle
        get() = iconStyle ?: if (monochromeIcons) style.defaults.iconStyle else AppIconStyle.ORIGINAL

    /** The face actually drawn: the chosen one, else the style's, else the system's with [dotFont] off. */
    val effectiveTypeface: PhasmaTypeface
        get() = typeface ?: if (dotFont) style.defaults.typeface else PhasmaTypeface.SYSTEM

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

        /**
         * Builds the settings from stored values, each one repaired on its own (bounds, unknown
         * names). A radius or an accent never stored is the style's own (T-109).
         */
        fun fromStored(
            style: String?,
            radiusDp: Int?,
            accent: String?,
            dotFont: Boolean? = null,
            monochromeIcons: Boolean? = null,
            typeface: String? = null,
            widgetStyle: String? = null,
            iconStyle: String? = null,
            motion: String? = null,
            transition: String? = null,
        ): PhasmaThemeSettings {
            val launcherStyle = LauncherStyle.fromStored(style)
            val defaults = launcherStyle.defaults
            return PhasmaThemeSettings(
                style = launcherStyle,
                cornerRadiusDp = clampRadius(radiusDp ?: defaults.radiusDp),
                accentArgb = if (accent == null) defaults.accentArgb else decodeAccent(accent),
                dotFont = dotFont ?: true,
                monochromeIcons = monochromeIcons ?: true,
                typeface = PhasmaTypeface.fromStored(typeface),
                widgetStyle = WidgetCardStyle.fromStored(widgetStyle),
                iconStyle = AppIconStyle.fromStored(iconStyle),
                motion = MotionStyle.fromStored(motion),
                transition = StateChangeStyle.fromStored(transition),
            )
        }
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
        // T-109: the accents of the "Strates", "Spectre", "Instrument" and "Index" styles.
        "Corail vif" to 0xFFFF7A59.toInt(),
        "Glacier" to 0xFF9FE3FF.toInt(),
        "Orange signal" to 0xFFFF5A1F.toInt(),
        "Cobalt" to 0xFF1238FF.toInt(),
    )
}
