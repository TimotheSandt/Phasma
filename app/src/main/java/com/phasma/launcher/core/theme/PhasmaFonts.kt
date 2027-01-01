package com.phasma.launcher.core.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import com.phasma.polices.R

/**
 * Typefaces of the launcher, all under the SIL Open Font License 1.1 (texts in
 * `assets/licenses/` of the `:polices` module, shipped in the APK as the licence asks):
 * - Doto (Oliver Lalan, 2024): a variable dot-matrix face, for clocks, big numbers and titles;
 * - Space Mono (Colophon, 2016): a monospace face, for small captions in capitals;
 * - T-111 (Q-52, TY2 to TY5): Unbounded (NORD), Instrument Serif (Instrument), Geist and Geist
 *   Mono (Vercel), Inter Tight (Rasmus Andersson), the variable ones with their weight axis set.
 */
object PhasmaFonts {

    /** Doto with round dots (`ROND` 100); the weight sets the size of the dots. */
    @OptIn(ExperimentalTextApi::class) // Font(resId, …, variationSettings): stable in API, marked experimental
    val dot: FontFamily = FontFamily(
        listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold, FontWeight.Black).map { weight ->
            Font(
                R.font.doto,
                weight = weight,
                variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight), FontVariation.Setting("ROND", 100f)),
            )
        },
    )

    val mono: FontFamily = FontFamily(
        Font(R.font.space_mono_regular, FontWeight.Normal),
        Font(R.font.space_mono_bold, FontWeight.Bold),
    )

    private val variableWeights = listOf(
        FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold,
        FontWeight.Bold, FontWeight.ExtraBold, FontWeight.Black,
    )

    /** One variable font file as a family: each weight sets the `wght` axis. */
    @OptIn(ExperimentalTextApi::class)
    private fun variable(resId: Int): FontFamily = FontFamily(
        variableWeights.map { weight ->
            Font(resId, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
        },
    )

    /** TY2: Unbounded, wide and rounded (variable, 200 to 900). */
    val rounded: FontFamily = variable(R.font.unbounded)

    /** TY3: Instrument Serif (one regular weight). */
    val serif: FontFamily = FontFamily(Font(R.font.instrument_serif, FontWeight.Normal))

    /** TY4: Geist (variable, 100 to 900). */
    val technical: FontFamily = variable(R.font.geist)

    /** TY4 captions: Geist Mono (variable). */
    val technicalMono: FontFamily = variable(R.font.geist_mono)

    /** TY5, and the captions of TY2 and TY3: Inter Tight (variable, 100 to 900). */
    val tight: FontFamily = variable(R.font.inter_tight)

    /** Face of the clocks, big numbers and titles for [typeface]. */
    fun display(typeface: PhasmaTypeface): FontFamily = when (typeface) {
        PhasmaTypeface.DOTS -> dot
        PhasmaTypeface.ROUNDED -> rounded
        PhasmaTypeface.SERIF -> serif
        PhasmaTypeface.TECHNICAL -> technical
        PhasmaTypeface.TIGHT -> tight
        PhasmaTypeface.SYSTEM -> FontFamily.Default
    }

    /**
     * Weight of the display face: the dots of Doto need weight to read, Instrument Serif has a
     * single weight, the system face stays light.
     */
    fun displayWeight(typeface: PhasmaTypeface): FontWeight = when (typeface) {
        PhasmaTypeface.DOTS, PhasmaTypeface.TECHNICAL -> FontWeight.Bold
        PhasmaTypeface.ROUNDED -> FontWeight.SemiBold
        PhasmaTypeface.SERIF -> FontWeight.Normal
        PhasmaTypeface.TIGHT -> FontWeight.ExtraBold
        PhasmaTypeface.SYSTEM -> FontWeight.Light
    }

    /** Face of the small captions (date under a clock, folder names) for [typeface]. */
    fun caption(typeface: PhasmaTypeface): FontFamily = when (typeface) {
        PhasmaTypeface.DOTS -> mono
        PhasmaTypeface.TECHNICAL -> technicalMono
        PhasmaTypeface.ROUNDED, PhasmaTypeface.SERIF, PhasmaTypeface.TIGHT -> tight
        PhasmaTypeface.SYSTEM -> FontFamily.Default
    }

    /** Captions in spaced capitals: the monospace caption faces (Space Mono, Geist Mono). */
    fun capsCaptions(typeface: PhasmaTypeface): Boolean =
        typeface == PhasmaTypeface.DOTS || typeface == PhasmaTypeface.TECHNICAL

    /**
     * Typography of the Material components: with a display face, the display and headline
     * styles (dialog titles, big headings) in it; the body text stays in the system face.
     */
    fun typography(typeface: PhasmaTypeface): Typography {
        val base = Typography()
        if (typeface == PhasmaTypeface.SYSTEM) return base
        val family = display(typeface)
        val weight = displayWeight(typeface)
        fun TextStyle.styled() = copy(
            fontFamily = family,
            fontWeight = weight,
            letterSpacing = if (typeface == PhasmaTypeface.DOTS) 0.02.em else letterSpacing,
        )
        return base.copy(
            displayLarge = base.displayLarge.styled(),
            displayMedium = base.displayMedium.styled(),
            displaySmall = base.displaySmall.styled(),
            headlineLarge = base.headlineLarge.styled(),
            headlineMedium = base.headlineMedium.styled(),
            headlineSmall = base.headlineSmall.styled(),
        )
    }

    /**
     * T-106 form: with [dotFont], the headings in Doto, bold so that the dots stay readable; the
     * body text stays in the system face, small dots being hard to read.
     */
    fun typography(dotFont: Boolean): Typography = typography(if (dotFont) PhasmaTypeface.DOTS else PhasmaTypeface.SYSTEM)
}
