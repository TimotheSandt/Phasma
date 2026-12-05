package com.phasma.launcher.core.theme

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Mirror of the home (T-115, RE2; the live preview of T-71 before): the wallpaper (or a gradient
 * without one), the clock in the chosen face, a widget card in the chosen look, four app icons
 * in the chosen icon look, the dock and the accent, drawn by the same [LauncherSurface] as the
 * home. It follows every setting as it changes. Shown by the appearance settings and by the
 * Screen State editor (T-114, EE3); [description] is read by TalkBack.
 */
@Composable
fun HomeMirror(theme: PhasmaThemeSettings, backdrop: Bitmap?, description: String, modifier: Modifier = Modifier) {
    val image: ImageBitmap = remember(backdrop) { backdrop?.asImageBitmap() ?: previewGradient() }
    val bounds = remember { mutableStateOf(Rect.Zero) }
    val values = LauncherThemeValues.from(theme, MaterialTheme.colorScheme.primary)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(250.dp)
            .clip(RoundedCornerShape(16.dp))
            .onGloballyPositioned { bounds.value = it.boundsInRoot() }
            .semantics(mergeDescendants = true) { contentDescription = description },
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
private fun MirrorIcon(label: String, icon: ImageVector, color: Color, values: LauncherThemeValues) {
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

private fun Color.isLight(): Boolean = (red * 0.299f + green * 0.587f + blue * 0.114f) > 0.6f
