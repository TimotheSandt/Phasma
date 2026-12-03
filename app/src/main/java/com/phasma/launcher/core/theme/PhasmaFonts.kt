package com.phasma.launcher.core.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import com.phasma.launcher.R

/**
 * Typefaces of the "Matrice" look (T-106), both under the SIL Open Font License 1.1 (texts in
 * `assets/licenses/`, shipped in the APK as the licence asks):
 * - Doto (Oliver Lalan, 2024): a variable dot-matrix face, for clocks, big numbers and titles;
 * - Space Mono (Colophon, 2016): a monospace face, for small captions in capitals.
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

    /**
     * Typography of the Material components: with [dotFont], the display and headline styles
     * (dialog titles, big headings) in Doto, bold so that the dots stay readable; the body text
     * stays in the system face, small dots being hard to read.
     */
    fun typography(dotFont: Boolean): Typography {
        val base = Typography()
        if (!dotFont) return base
        fun TextStyle.dotted() = copy(fontFamily = dot, fontWeight = FontWeight.Bold, letterSpacing = 0.02.em)
        return base.copy(
            displayLarge = base.displayLarge.dotted(),
            displayMedium = base.displayMedium.dotted(),
            displaySmall = base.displaySmall.dotted(),
            headlineLarge = base.headlineLarge.dotted(),
            headlineMedium = base.headlineMedium.dotted(),
            headlineSmall = base.headlineSmall.dotted(),
        )
    }
}
