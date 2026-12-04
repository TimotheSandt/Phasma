package com.phasma.launcher.settings

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.phasma.launcher.core.theme.MotionStyle
import com.phasma.launcher.core.theme.StateChangeStyle
import com.phasma.launcher.core.theme.GlassBackdrop
import com.phasma.launcher.core.theme.LauncherStyle
import com.phasma.launcher.core.theme.LauncherSurface
import com.phasma.launcher.core.theme.LauncherThemeValues
import com.phasma.launcher.core.theme.LocalGlassBackdrop
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.core.theme.PhasmaTypeface
import com.phasma.launcher.core.theme.ThemeAccents
import com.phasma.launcher.core.theme.WidgetCardStyle
import com.phasma.launcher.core.theme.AppIconStyle
import com.phasma.launcher.core.theme.supportsRealBlur

/** "Apparence" (T-71): live preview, style, corner radius, accent colour. */
@Composable
internal fun AppearanceSection(theme: PhasmaThemeSettings, backdrop: Bitmap?, viewModel: SettingsViewModel) {
    SectionHeader("Apparence")
    // The slider moves the preview at once; the radius is saved when the finger is lifted.
    var previewRadius by remember(theme.cornerRadiusDp) { mutableIntStateOf(theme.cornerRadiusDp) }
    ThemePreview(
        theme = theme.copy(cornerRadiusDp = previewRadius),
        backdrop = backdrop,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    Text(
        "Style des boutons, du dock et du sélecteur de widgets",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    RadioGroup(
        choices = LauncherStyle.entries,
        selected = theme.style,
        label = { it.label },
        summary = {
            when (it) {
                LauncherStyle.MATRIX -> "Monochrome : surfaces noires pleines à trame de points, sans bordure"
                LauncherStyle.STRATA -> "Cartes vert-de-gris translucides, police arrondie, accent corail"
                LauncherStyle.SPECTRE ->
                    if (supportsRealBlur) "Verre flouté, heure en serif fine, accent glacier"
                    else "Voile sombre (le flou demande Android 12), heure en serif fine, accent glacier"
                LauncherStyle.INSTRUMENT -> "Cartes claires à encre sombre, police technique, accent orange"
                LauncherStyle.INDEX -> "Aplats bleu cobalt, une seule police compacte et grasse"
                LauncherStyle.GLASSY ->
                    if (supportsRealBlur) "Le fond d'écran flouté derrière, un voile clair"
                    else "Un voile sombre translucide (le flou demande Android 12)"
                LauncherStyle.OPAQUE -> "Des surfaces sombres pleines"
            }
        },
        onSelect = viewModel::setStyle,
    )
    Text(
        "Choisir un style reprend son accent, son arrondi et sa police ; chacun se change ensuite ci-dessous.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    IntSliderRow(
        title = "Arrondi des coins",
        value = theme.cornerRadiusDp,
        range = PhasmaThemeSettings.MIN_RADIUS_DP..PhasmaThemeSettings.MAX_RADIUS_DP,
        unit = "dp",
        onPreview = { previewRadius = it },
        onCommit = viewModel::setCornerRadius,
    )
    Text(
        "Couleur d'accent",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    AccentPicker(selected = theme.accentArgb, onSelect = viewModel::setAccent)
    val styleAccent = theme.style.defaults.accentArgb
    if (theme.accentArgb != styleAccent) {
        ActionRow("Reprendre la couleur du style", "L'accent de « ${theme.style.label} »", onClick = viewModel::useStyleAccent)
    }
    Text(
        "Police des horloges et des titres",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    // T-111: "Celle du style" (nothing chosen) then each face; "Police du système" replaces the
    // "Police à points" switch of T-106 turned off.
    val chosenTypeface: PhasmaTypeface? = when {
        theme.typeface != null -> theme.typeface
        !theme.dotFont -> PhasmaTypeface.SYSTEM
        else -> null
    }
    RadioGroup(
        choices = listOf<PhasmaTypeface?>(null) + PhasmaTypeface.entries,
        selected = chosenTypeface,
        label = { it?.label ?: "Celle du style (${theme.style.defaults.typeface.label})" },
        onSelect = viewModel::setTypeface,
    )
    Text(
        "Style des widgets",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    // T-112 (WS1 to WS4): "Celui du style" (nothing chosen) then each look. WS5, a widget between
    // the layers of the wallpaper, is chosen widget by widget (its depth, T-30).
    RadioGroup(
        choices = listOf<WidgetCardStyle?>(null) + WidgetCardStyle.entries,
        selected = theme.widgetStyle,
        label = { it?.label ?: "Celui du style (${theme.style.defaults.widgetStyle.label})" },
        summary = { it?.summary ?: "Change avec le style" },
        onSelect = viewModel::setWidgetStyle,
    )
    Text(
        "Style des icônes",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    // T-112 (IC1 to IC5): replaces the "Icônes monochromes" switch of T-107 ("off" = the apps'
    // colours). The glyph comes from the apps that ship one (Android 13+), the others stay grey.
    RadioGroup(
        choices = listOf<AppIconStyle?>(null) + AppIconStyle.entries,
        selected = theme.iconStyle ?: AppIconStyle.ORIGINAL.takeIf { !theme.monochromeIcons },
        label = { it?.label ?: "Celui du style (${theme.style.defaults.iconStyle.label})" },
        summary = { it?.summary ?: "Change avec le style ; les apps sans dessin à une couleur restent en gris" },
        onSelect = viewModel::setIconStyle,
    )
    Text(
        "Animations",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    // T-116 (MO1, MO3 to MO5; MO2 is the parallax switch of the home settings). All of them stop
    // with Android's "Supprimer les animations".
    RadioGroup(
        choices = listOf<MotionStyle?>(null) + MotionStyle.entries,
        selected = theme.motion,
        label = { it?.label ?: "Celles du style (${theme.style.defaults.motion.label})" },
        summary = { it?.summary ?: "Changent avec le style ; coupées par « Supprimer les animations » d'Android" },
        onSelect = viewModel::setMotion,
    )
    Text(
        "Changement d'état",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    // T-116 (TR1 to TR4): how the screen changes when a Screen State starts or ends.
    RadioGroup(
        choices = listOf<StateChangeStyle?>(null) + StateChangeStyle.entries,
        selected = theme.transition,
        label = { it?.label ?: "Celui du style (${theme.style.defaults.transition.label})" },
        summary = { it?.summary ?: "Change avec le style" },
        onSelect = viewModel::setTransition,
    )
    ActionRow(
        "Réinitialiser l'apparence",
        "Style Matrice, coins de 20 dp, accent rouge, police à points, icônes en pointillés",
        onClick = viewModel::resetTheme,
    )
}

/** "Couleurs du système" then the [ThemeAccents.presets], as round swatches. */
@Composable
private fun AccentPicker(selected: Int?, onSelect: (Int?) -> Unit) {
    val choices: List<Pair<String, Int?>> = listOf("Couleurs du système" to null) + ThemeAccents.presets
    val systemColor = MaterialTheme.colorScheme.primary
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .selectableGroup(),
    ) {
        choices.forEach { (name, argb) ->
            val isSelected = argb == selected
            val color = argb?.let { Color(it) } ?: systemColor
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (argb == null) Brush.sweepGradient(listOf(color, Color(0xFF4DD0E1), Color(0xFFFFC107), color))
                        else Brush.linearGradient(listOf(color, color)),
                    )
                    .border(if (isSelected) 3.dp else 1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(argb) })
                    .semantics { contentDescription = name },
            ) {
                if (isSelected) Icon(Icons.Filled.Check, contentDescription = null, tint = if (color.isLight()) Color.Black else Color.White)
            }
        }
    }
}

private fun Color.isLight(): Boolean = (red * 0.299f + green * 0.587f + blue * 0.114f) > 0.6f

/**
 * Live preview of the theme (T-71): the wallpaper (or a gradient without one), a tile, an edit
 * button, the "Terminé" button and a dock, drawn by the same [LauncherSurface] as the home.
 */
@Composable
private fun ThemePreview(theme: PhasmaThemeSettings, backdrop: Bitmap?, modifier: Modifier = Modifier) {
    val image: ImageBitmap = remember(backdrop) { backdrop?.asImageBitmap() ?: previewGradient() }
    val bounds = remember { mutableStateOf(Rect.Zero) }
    val values = LauncherThemeValues.from(theme, MaterialTheme.colorScheme.primary)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(230.dp)
            .clip(RoundedCornerShape(16.dp))
            .onGloballyPositioned { bounds.value = it.boundsInRoot() }
            .semantics(mergeDescendants = true) { contentDescription = "Aperçu du thème" },
    ) {
        Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        val glass = remember(image) { GlassBackdrop(image, bounds) }
        CompositionLocalProvider(LocalLauncherTheme provides values, LocalGlassBackdrop provides glass) {
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.matchParentSize().padding(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    LauncherSurface(modifier = Modifier.size(72.dp), shape = values.tileShape) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Settings, contentDescription = null) }
                    }
                    LauncherSurface {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Text("Ajouter une page", color = values.surfaceContent, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LauncherSurface(modifier = Modifier.weight(1f).height(60.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            repeat(4) { Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.85f))) }
                        }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(48.dp).clip(values.shape).background(values.accent),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = if (values.accent.isLight()) Color.Black else Color.White)
                    }
                }
            }
        }
    }
}

/** Colourful stand-in wallpaper for the preview, so that the blur shows without a wallpaper. */
private fun previewGradient(): ImageBitmap {
    val size = 128
    val bitmap = ImageBitmap(size, size)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(size.toFloat(), size.toFloat())) {
        drawRect(Brush.linearGradient(listOf(Color(0xFF1A237E), Color(0xFF880E4F), Color(0xFFFF6F00))))
        drawCircle(Color(0xFF4DD0E1), radius = 22f, center = Offset(36f, 92f))
        drawCircle(Color(0xFFFFEB3B), radius = 16f, center = Offset(96f, 40f))
    }
    return bitmap
}
