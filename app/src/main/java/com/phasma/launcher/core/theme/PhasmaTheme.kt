package com.phasma.launcher.core.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext

private val PhasmaDarkColorScheme = darkColorScheme(
    primary = Color(0xFFBB86FC),
    secondary = Color(0xFF03DAC6),
    tertiary = Color(0xFFCF6679),
    background = Color(0xFF121212),
    surface = Color(0xFF1E1E1E),
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = Color.White,
    onSurface = Color.White,
)

/**
 * "Matrice" (T-106): black, greys and white; the accent alone brings colour. Containers are
 * graded greys so that menus, dialogs and cards stay apart.
 */
private val MatrixDarkColorScheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    secondary = Color(0xFFBDBDBD),
    onSecondary = Color.Black,
    tertiary = Color(0xFF9E9E9E),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0B0B0B),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1C),
    onSurfaceVariant = Color(0xFFBDBDBD),
    surfaceContainerLowest = Color(0xFF050505),
    surfaceContainerLow = Color(0xFF111111),
    surfaceContainer = Color(0xFF161616),
    surfaceContainerHigh = Color(0xFF1C1C1C),
    surfaceContainerHighest = Color(0xFF242424),
    secondaryContainer = Color(0xFF2A2A2A),
    onSecondaryContainer = Color.White,
    outline = Color(0xFF5C5C5C),
    outlineVariant = Color(0xFF2E2E2E),
)

private val MatrixLightColorScheme = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    secondary = Color(0xFF424242),
    onSecondary = Color.White,
    tertiary = Color(0xFF616161),
    background = Color(0xFFF2F2F2),
    onBackground = Color.Black,
    surface = Color(0xFFF7F7F7),
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFE6E6E6),
    onSurfaceVariant = Color(0xFF424242),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFEFEFEF),
    surfaceContainerHigh = Color(0xFFE9E9E9),
    surfaceContainerHighest = Color(0xFFE2E2E2),
    secondaryContainer = Color(0xFFE0E0E0),
    onSecondaryContainer = Color.Black,
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFFD0D0D0),
)

private val PhasmaLightColorScheme = lightColorScheme(
    primary = Color(0xFF6200EE),
    secondary = Color(0xFF03DAC6),
    tertiary = Color(0xFFB00020),
)

@Composable
fun PhasmaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    /** Launcher accent (T-71): replaces the primary colour; null keeps the scheme's own. */
    accent: Color? = null,
    /** "Matrice" (T-106): the monochrome scheme, whatever [dynamicColor]. */
    monochrome: Boolean = false,
    /** Dotted display and headline styles (T-106). */
    dotFont: Boolean = false,
    /** Face of the headings (T-111); null: Doto with [dotFont], else the system's. */
    typeface: PhasmaTypeface? = null,
    content: @Composable () -> Unit
) {
    val baseScheme = when {
        monochrome -> if (darkTheme) MatrixDarkColorScheme else MatrixLightColorScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> PhasmaDarkColorScheme
        else -> PhasmaLightColorScheme
    }
    // On a light scheme, a pale accent (amber, white…) would not stand out: it is darkened.
    val primary = accent?.let { if (darkTheme) it else lerp(it, Color.Black, LIGHT_ACCENT_DARKENING) }
    val colorScheme = if (primary == null) baseScheme else baseScheme.copy(
        primary = primary,
        onPrimary = if (primary.luminance() > 0.5f) Color.Black else Color.White,
    )

    MaterialTheme(
        colorScheme = colorScheme,
        // One family of rounded corners for menus, cards, dialogs and sheets (UI audit P1-1).
        shapes = PhasmaShapes,
        typography = typeface?.let { PhasmaFonts.typography(it) } ?: PhasmaFonts.typography(dotFont),
        content = content
    )
}

/** Rounded corners of the Material components, matched to the launcher surfaces (UI audit P1-1). */
private val PhasmaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Share of black mixed into the accent on a light colour scheme. */
private const val LIGHT_ACCENT_DARKENING = 0.45f
