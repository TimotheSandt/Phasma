package com.phasma.launcher.launcher.categories

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.launcher.AppIconLook
import com.phasma.launcher.launcher.AppIconLook.Content
import com.phasma.launcher.launcher.AppIconLook.Frame
import com.phasma.launcher.launcher.AppInfo
import com.phasma.launcher.launcher.MonochromeIcons
import kotlin.math.roundToInt

/**
 * Icon of [app] at [size], in the theme's icon look (T-112, IC1 to IC5; T-107 before). The ink of
 * the ring, tile and initials is the surrounding content colour (white on the wallpaper, the
 * surface's text colour on a surface).
 */
@Composable
fun AppIconImage(app: AppInfo, size: Dp, modifier: Modifier = Modifier) {
    val theme = LocalLauncherTheme.current
    val bitmap = app.icon
    val glyph = app.monoIcon
    val look = AppIconLook.of(theme.iconStyle, glyph != null, bitmap != null)
    val ink = LocalContentColor.current
    val box = modifier.size(size)
    when (look.content) {
        Content.PLACEHOLDER -> Box(box.background(Color.Gray, RoundedCornerShape(size / 6)))
        Content.INITIALS -> Box(box, contentAlignment = Alignment.Center) {
            Text(
                AppIconLook.initials(app.label),
                color = ink,
                style = theme.displayStyle,
                fontSize = (size.value * 0.40f).sp,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
            )
        }
        Content.ORIGINAL -> Image(bitmap = bitmap!!, contentDescription = null, contentScale = ContentScale.Fit, modifier = box)
        Content.GRAYSCALE -> Image(
            bitmap = bitmap!!,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = MonochromeIcons.GRAYSCALE_FILTER,
            modifier = box,
        )
        Content.GLYPH -> {
            val glyphColor: Color
            val frame: Modifier
            when (look.frame) {
                Frame.DISC, Frame.NONE -> {
                    glyphColor = MonochromeIcons.GLYPH_COLOR
                    frame = Modifier.clip(CircleShape).background(MonochromeIcons.DISC)
                }
                Frame.RING -> {
                    glyphColor = ink
                    frame = Modifier.clip(CircleShape).background(ink.copy(alpha = RING_VEIL)).border(RING_WIDTH, ink.copy(alpha = 0.85f), CircleShape)
                }
                Frame.TILE -> {
                    glyphColor = if (ink.luminance() > 0.5f) TILE_DARK else Color.White
                    frame = Modifier.clip(RoundedCornerShape(size * 0.28f)).background(ink)
                }
                Frame.SOFT -> {
                    glyphColor = Color.White
                    val tint = remember(bitmap) { bitmap?.let(::averageColor)?.let(AppIconLook::softened) ?: SOFT_FALLBACK }
                    frame = Modifier.clip(CircleShape).background(tint)
                }
            }
            Box(box.then(frame)) {
                Image(
                    bitmap = glyph!!,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(glyphColor, BlendMode.SrcIn),
                    modifier = Modifier.fillMaxSize().then(if (look.dotted) Modifier.dotted(rememberDotBrush()) else Modifier),
                )
            }
        }
    }
}

/** Keeps only the parts of the content under a grid of dots (IC1, "Pointillés"). */
private fun Modifier.dotted(dots: ShaderBrush): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(dots, blendMode = BlendMode.DstIn)
    }

/** One dot per [DOT_STEP], repeated: drawn once per density. */
@Composable
private fun rememberDotBrush(): ShaderBrush {
    val density = LocalDensity.current
    return remember(density) {
        val step = with(density) { DOT_STEP.toPx() }.roundToInt().coerceAtLeast(2)
        val tile = ImageBitmap(step, step)
        Canvas(tile).drawCircle(Offset(step / 2f, step / 2f), step * 0.42f, Paint().apply { color = Color.White; isAntiAlias = true })
        ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    }
}

/** Mean colour of the opaque pixels of [icon] (IC4), from a 12 × 12 copy; null when unreadable. */
private fun averageColor(icon: ImageBitmap): Color? = try {
    val small = Bitmap.createScaledBitmap(icon.asAndroidBitmap(), 12, 12, true)
    var r = 0L
    var g = 0L
    var b = 0L
    var n = 0
    for (y in 0 until small.height) for (x in 0 until small.width) {
        val p = small.getPixel(x, y)
        if ((p ushr 24) < 128) continue
        r += (p shr 16) and 0xFF
        g += (p shr 8) and 0xFF
        b += p and 0xFF
        n++
    }
    if (n == 0) null else Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
} catch (_: IllegalArgumentException) {
    null
} catch (_: IllegalStateException) {
    null
}

private val DOT_STEP = 1.8.dp
private val RING_WIDTH = 1.5.dp
private const val RING_VEIL = 0.12f
private val TILE_DARK = Color(0xFF111214)
private val SOFT_FALLBACK = Color(0xFF3A3F45)
