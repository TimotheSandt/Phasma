package com.phasma.launcher.settings

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DateRange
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

/**
 * "Apparence" (T-71): style, corner radius, accent colour, faces, widget and icon looks, motion.
 * The live preview is the mirror ([HomeMirror]) kept above the page (T-115, RE2).
 */
@Composable
internal fun AppearanceSection(theme: PhasmaThemeSettings, viewModel: SettingsViewModel, onRadiusPreview: (Int) -> Unit = {}) {
    SectionHeader("Apparence")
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
        onPreview = onRadiusPreview,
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
 * Mirror of the home (T-115, RE2; the live preview of T-71 before): the wallpaper (or a gradient
 * without one), the clock in the chosen face, a widget card in the chosen look, four app icons
 * in the chosen icon look, the dock and the accent, drawn by the same [LauncherSurface] as the
 * home. It follows every setting as it changes.
 */
@Composable
internal fun HomeMirror(theme: PhasmaThemeSettings, backdrop: Bitmap?, modifier: Modifier = Modifier) {
    val image: ImageBitmap = remember(backdrop) { backdrop?.asImageBitmap() ?: previewGradient() }
    val bounds = remember { mutableStateOf(Rect.Zero) }
    val values = LauncherThemeValues.from(theme, MaterialTheme.colorScheme.primary)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(250.dp)
            .clip(RoundedCornerShape(16.dp))
            .onGloballyPositioned { bounds.value = it.boundsInRoot() }
            .semantics(mergeDescendants = true) { contentDescription = "Miroir de l'accueil : ${SettingsSummaries.appearance(theme)}" },
    ) {
        Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        val glass = remember(image) { GlassBackdrop(image, bounds) }
        CompositionLocalProvider(LocalLauncherTheme provides values, LocalGlassBackdrop provides glass) {
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.matchParentSize().padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("10:24", color = Color.White, fontSize = 40.sp, style = values.displayStyle)
                        Text("jeudi 3 décembre", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                    }
                    // A widget card in the chosen look (T-112).
                    LauncherSurface(
                        modifier = Modifier.size(width = 120.dp, height = 72.dp),
                        shape = values.tileShape,
                        blur = values.widgetStyle == WidgetCardStyle.GLASS,
                        container = values::widgetCardColor,
                        border = values.widgetCardBorder,
                        dots = null,
                        contentColor = values.cardContent,
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text("Météo", color = values.cardMuted, fontSize = 11.sp)
                            Text("12°", color = values.cardContent, fontSize = 22.sp, style = values.displayStyle)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    listOf("Agenda" to Icons.Filled.DateRange, "Appel" to Icons.Filled.Call, "Mail" to Icons.Filled.Email, "Plans" to Icons.Filled.Place)
                        .forEachIndexed { i, (label, icon) -> MirrorIcon(label, icon, MIRROR_COLORS[i], values) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LauncherSurface(modifier = Modifier.weight(1f).height(52.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            repeat(4) { Box(Modifier.size(28.dp).clip(CircleShape).background(values.surfaceContent.copy(alpha = 0.8f))) }
                        }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(44.dp).clip(values.shape).background(values.accent),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = if (values.accent.isLight()) Color.Black else Color.White)
                    }
                }
            }
        }
    }
}

private val MIRROR_COLORS = listOf(Color(0xFF4285F4), Color(0xFF34A853), Color(0xFFEA4335), Color(0xFFFBBC05))

/** One app of the mirror in the chosen icon look (IC1 to IC5 or the apps' colours), as the home draws it. */
@Composable
private fun MirrorIcon(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, values: LauncherThemeValues) {
    val size = 40.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size).let { base ->
            when (values.iconStyle) {
                AppIconStyle.ORIGINAL -> base.clip(CircleShape).background(color)
                AppIconStyle.DOTS -> base.clip(CircleShape).background(Color(0xFF151515))
                AppIconStyle.LINE -> base.clip(CircleShape).background(Color.White.copy(alpha = 0.12f))
                    .border(1.5.dp, Color.White, CircleShape)
                AppIconStyle.TILE -> base.clip(RoundedCornerShape(12.dp)).background(Color.White)
                AppIconStyle.SOFT -> base.clip(CircleShape).background(color.copy(alpha = 1f).let { Color(it.red * 0.55f, it.green * 0.55f, it.blue * 0.55f) })
                AppIconStyle.TEXT -> base
            }
        }) {
            when (values.iconStyle) {
                AppIconStyle.TEXT -> Text(label.take(2), color = Color.White, fontSize = 16.sp, style = values.displayStyle)
                AppIconStyle.TILE -> Icon(icon, contentDescription = null, tint = Color(0xFF151515), modifier = Modifier.size(22.dp))
                AppIconStyle.DOTS -> Icon(icon, contentDescription = null, tint = Color(0xFFE8E8E8), modifier = Modifier.size(22.dp))
                else -> Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        Text(label, color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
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
