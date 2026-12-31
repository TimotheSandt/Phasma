package com.phasma.volume.style

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext

/** Couleurs proposées, en plus de celle du thème. */
internal val COULEURS = listOf(
    0xFFE5302A, 0xFFFF8A3D, 0xFFFFC857, 0xFF7BD88F, 0xFF4CC9F0, 0xFF6C8CFF, 0xFFD0BCFF, 0xFFFF7AB6, 0xFFFFFFFF,
).map { it.toInt() }

@Composable
internal fun couleursPanneau(style: StylePanneau): ColorScheme {
    val contexte = LocalContext.current
    val sombre = isSystemInDarkTheme()
    return remember(style.theme, style.couleur, sombre) {
        val base = base(style.theme, contexte, sombre)
        style.couleur?.let { teinter(base, Color(it)) } ?: base
    }
}

private fun base(theme: ThemePanneau, contexte: Context, sombre: Boolean): ColorScheme = when (theme) {
    ThemePanneau.SOMBRE -> darkColorScheme()
    ThemePanneau.CLAIR -> lightColorScheme()
    ThemePanneau.MATRICE -> teinter(
        darkColorScheme(
            surface = Color.Black, surfaceContainerHigh = Color.Black,
            onSurface = Color.White, onSurfaceVariant = Color(0xFFB3B3B3), outline = Color(0xFF5C5C5C),
        ),
        Color(0xFFE5302A),
    )
    ThemePanneau.SYSTEME -> when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> if (sombre) darkColorScheme() else lightColorScheme()
        sombre -> dynamicDarkColorScheme(contexte)
        else -> dynamicLightColorScheme(contexte)
    }
}

/** Applique une couleur aux éléments actifs, avec un texte lisible dessus et un fond de curseur assorti. */
private fun teinter(base: ColorScheme, couleur: Color): ColorScheme {
    val dessus = if (couleur.luminance() > 0.4f) Color.Black else Color.White
    val piste = couleur.copy(alpha = 0.25f).compositeOver(base.surfaceContainerHigh)
    return base.copy(
        primary = couleur, onPrimary = dessus,
        secondaryContainer = piste, onSecondaryContainer = base.onSurface,
        primaryContainer = piste, onPrimaryContainer = base.onSurface,
    )
}
