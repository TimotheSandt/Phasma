package com.phasma.volume.style

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.phasma.polices.R
import kotlin.math.max
import kotlin.math.min

/** Couleurs proposées, en plus de celle du style. */
internal val COULEURS = listOf(
    0xFFE5302A, 0xFFFF5A1F, 0xFFFF7A59, 0xFFFFC107, 0xFF81C784, 0xFF4DD0E1, 0xFF9FE3FF, 0xFF64B5F6, 0xFFBB86FC, 0xFFF48FB1, 0xFFFFFFFF,
).map { it.toInt() }

/** Couleurs, formes et polices d'une [Apparence], prêtes pour Compose. */
@Immutable
internal class Habillage(a: Apparence) {
    val fond = Color(a.style.fond)
    val encre = Color(a.style.encre)
    val discret = Color(a.style.discret)
    val piste = Color(a.style.piste)
    val bouton = Color(a.style.bouton)
    val ligne = a.style.ligne?.let { Color(it) }
    val trame = a.style.trame

    /** Un accent choisi trop proche du fond (blanc sur papier) rendrait les curseurs invisibles. */
    val accent = Color(a.accent).let { if (contraste(it, fond) < CONTRASTE_MINI) encre else it }
    val surAccent = if (accent.luminance() > 0.25f) Color(0xFF141414) else Color.White

    val rayon = a.rayonDp.dp
    val titre = police(a.police)
    val graisse = when (a.police) {
        PoliceStyle.DOTS, PoliceStyle.TECHNICAL -> FontWeight.Bold
        PoliceStyle.ROUNDED -> FontWeight.SemiBold
        PoliceStyle.TIGHT -> FontWeight.ExtraBold
        PoliceStyle.SERIF, PoliceStyle.SYSTEM -> FontWeight.Normal
    }
    val legende = when (a.police) {
        PoliceStyle.DOTS -> FontFamily(Font(R.font.space_mono_regular))
        PoliceStyle.TECHNICAL -> variable(R.font.geist_mono)
        PoliceStyle.ROUNDED, PoliceStyle.SERIF, PoliceStyle.TIGHT -> variable(R.font.inter_tight)
        PoliceStyle.SYSTEM -> FontFamily.Default
    }
    val capitales = a.police == PoliceStyle.DOTS || a.police == PoliceStyle.TECHNICAL

    /** Arrondi d'un élément posé dans une carte : suit celui du style, sans devenir pointu. */
    fun rayonInterieur(maximum: Dp): Dp = min(maximum.value, max(6f, rayon.value - 6f)).dp

    /** Couleurs Material assorties, pour les écrans de l'appli seule. */
    fun materiel(): ColorScheme {
        val opaque = fond.copy(alpha = 1f)
        val carte = bouton.compositeOver(opaque)
        val base = if (opaque.luminance() > 0.5f) lightColorScheme() else darkColorScheme()
        return base.copy(
            primary = accent, onPrimary = surAccent, background = opaque, onBackground = encre, surface = opaque, onSurface = encre,
            onSurfaceVariant = discret, surfaceContainerHigh = carte, surfaceContainerHighest = piste.compositeOver(opaque),
            secondaryContainer = piste.compositeOver(opaque), onSecondaryContainer = encre, outline = discret,
        )
    }

    private companion object {
        const val CONTRASTE_MINI = 1.6f

        fun contraste(a: Color, b: Color): Float {
            val x = a.luminance() + 0.05f
            val y = b.copy(alpha = 1f).luminance() + 0.05f
            return max(x, y) / min(x, y)
        }

        fun police(p: PoliceStyle): FontFamily = when (p) {
            PoliceStyle.DOTS -> variable(R.font.doto, FontVariation.Setting("ROND", 100f))
            PoliceStyle.ROUNDED -> variable(R.font.unbounded)
            PoliceStyle.SERIF -> FontFamily(Font(R.font.instrument_serif))
            PoliceStyle.TECHNICAL -> variable(R.font.geist)
            PoliceStyle.TIGHT -> variable(R.font.inter_tight)
            PoliceStyle.SYSTEM -> FontFamily.Default
        }

        @OptIn(ExperimentalTextApi::class)
        fun variable(fichier: Int, vararg axes: FontVariation.Setting): FontFamily = FontFamily(
            listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map { g ->
                Font(fichier, g, variationSettings = FontVariation.Settings(FontVariation.weight(g.weight), *axes))
            },
        )
    }
}

internal val LocalHabillage = staticCompositionLocalOf { Habillage(Apparence()) }

@Composable
internal fun Habiller(apparence: Apparence, contenu: @Composable () -> Unit) {
    val h = remember(apparence) { Habillage(apparence) }
    CompositionLocalProvider(LocalHabillage provides h, content = contenu)
}

/** Thème Material des écrans de l'appli seule, aux couleurs du style choisi pour le panneau. */
@Composable
fun ThemeVolume(apparence: Apparence, contenu: @Composable () -> Unit) = Habiller(apparence) {
    val h = LocalHabillage.current
    val base = Typography()
    MaterialTheme(
        h.materiel(),
        typography = base.copy(
            headlineMedium = base.headlineMedium.copy(fontFamily = h.titre, fontWeight = h.graisse),
            titleLarge = base.titleLarge.copy(fontFamily = h.titre, fontWeight = h.graisse),
        ),
        content = contenu,
    )
}

/** Vrai si le fond est clair : les icônes de la barre d'état doivent alors être sombres. */
fun fondClair(apparence: Apparence): Boolean = Color(apparence.style.fond).copy(alpha = 1f).luminance() > 0.5f
