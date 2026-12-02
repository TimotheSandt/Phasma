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
    content: @Composable () -> Unit
) {
    val baseScheme = when {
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
