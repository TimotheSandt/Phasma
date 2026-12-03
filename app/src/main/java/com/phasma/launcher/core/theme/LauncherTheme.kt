package com.phasma.launcher.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Theme values read by the launcher's own surfaces (T-71): [LauncherSurface] (dock, edit bar,
 * edit buttons) and the widget picker tiles ([tileShape]).
 */
@Immutable
data class LauncherThemeValues(
    val style: LauncherStyle,
    val cornerRadius: Dp,
    /** The chosen accent, or the colour scheme's primary for "Couleurs du système". */
    val accent: Color,
    /** Clocks, big numbers and titles in the dot-matrix face (T-106). */
    val dotFont: Boolean = false,
    /** App icons in one colour (T-107). */
    val monochromeIcons: Boolean = false,
) {
    /** Face of the clocks, big numbers and titles: Doto with [dotFont], else the system's. */
    val displayFamily: FontFamily get() = if (dotFont) PhasmaFonts.dot else FontFamily.Default

    /**
     * Style of a big number or title drawn on the wallpaper (clock, temperature, timer…): the dots
     * of Doto need weight to read, the system face stays light.
     */
    val displayStyle: TextStyle
        get() = TextStyle(fontFamily = displayFamily, fontWeight = if (dotFont) FontWeight.Bold else FontWeight.Light)

    /** Small captions (date under a clock, folder names): Space Mono with [dotFont], else the system's. */
    val captionFamily: FontFamily get() = if (dotFont) PhasmaFonts.mono else FontFamily.Default

    /** Card of an official widget: solid dark grey in "Matrice", a black veil otherwise. */
    val cardColor: Color get() = if (style == LauncherStyle.MATRIX) MATRIX_CARD else Color.Black.copy(alpha = Scrim.CARD)

    /** Background of a folder on the home screen: dark grey in "Matrice", a light veil otherwise (T-108). */
    val folderColor: Color get() = if (style == LauncherStyle.MATRIX) MATRIX_CARD else Color.White.copy(alpha = 0.28f)

    /** Hairline around a widget card; none in "Matrice" (flat cards). */
    val cardBorder: Color? get() = if (style == LauncherStyle.MATRIX) null else Color.White.copy(alpha = 0.08f)

    /** Tiles (widget picker), buttons and bars share one rounding. */
    val shape: Shape get() = RoundedCornerShape(cornerRadius)
    val tileShape: Shape get() = shape

    /** Text and icons drawn on a launcher surface: always light (they sit on the wallpaper). */
    val contentColor: Color get() = Color.White

    /** Veil of the surface; [blurred] is true when the wallpaper is really blurred behind it. */
    fun containerColor(blurred: Boolean): Color = when (style) {
        LauncherStyle.MATRIX -> MATRIX_CONTAINER
        LauncherStyle.OPAQUE -> OPAQUE_CONTAINER
        LauncherStyle.GLASSY -> if (blurred) GLASS_VEIL else GLASS_VEIL_NO_BLUR
    }

    /** Thin light border of the glass; none when opaque. */
    val borderColor: Color? get() = if (style == LauncherStyle.GLASSY) GLASS_BORDER else null

    /** Faint grid of dots drawn on a surface ("Matrice" only), or null. */
    val dotGridColor: Color? get() = if (style == LauncherStyle.MATRIX) MATRIX_DOTS else null

    companion object {
        /** "Matrice" (T-106): near black, slightly translucent so that the surface sits on the wallpaper. */
        val MATRIX_CONTAINER = Color(0xF00D0D0D)
        val MATRIX_CARD = Color(0xE6151515)
        val MATRIX_DOTS = Color.White.copy(alpha = 0.07f)

        /** Spacing of the dot grid of a "Matrice" surface. */
        val DOT_GRID_STEP = 7.dp
        val OPAQUE_CONTAINER = Color(0xFF1F1F24)
        val GLASS_VEIL = Color.White.copy(alpha = 0.16f)

        /** Without a real blur (before Android 12), a darker veil keeps the content readable. */
        val GLASS_VEIL_NO_BLUR = Color(0xFF202028).copy(alpha = 0.55f)
        val GLASS_BORDER = Color.White.copy(alpha = 0.30f)

        /** Blur of the wallpaper behind a glass surface (API 31+). */
        val BLUR_RADIUS = 24.dp

        fun from(settings: PhasmaThemeSettings, systemAccent: Color): LauncherThemeValues = LauncherThemeValues(
            style = settings.style,
            cornerRadius = settings.cornerRadiusDp.dp,
            accent = settings.accentArgb?.let { Color(it) } ?: systemAccent,
            dotFont = settings.dotFont,
            monochromeIcons = settings.monochromeIcons,
        )
    }
}

val LocalLauncherTheme = staticCompositionLocalOf {
    LauncherThemeValues.from(PhasmaThemeSettings.DEFAULT, Color(0xFFBB86FC))
}

/**
 * What a glass surface blurs (T-71): [image] drawn with "crop" scaling (centred, as
 * `ContentScale.Crop`) over [bounds], in root coordinates. Read while drawing only.
 */
class GlassBackdrop(val image: ImageBitmap, val bounds: State<Rect>)

/** Wallpaper behind the launcher surfaces; null: no image (the glass is then a plain veil). */
val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/** Placement of a backdrop image scaled like `ContentScale.Crop` (pure, tested on the JVM). */
object BackdropGeometry {

    /**
     * Where to draw an image of [srcWidth] × [srcHeight] px so that it covers a [dstWidth] ×
     * [dstHeight] area, centred, keeping its ratio: offset from the area's top left and drawn size.
     */
    fun crop(srcWidth: Int, srcHeight: Int, dstWidth: Float, dstHeight: Float): Pair<IntOffset, IntSize> {
        if (srcWidth <= 0 || srcHeight <= 0) return IntOffset.Zero to IntSize.Zero
        val scale = max(dstWidth / srcWidth, dstHeight / srcHeight)
        val width = (srcWidth * scale).roundToInt()
        val height = (srcHeight * scale).roundToInt()
        return IntOffset(((dstWidth - width) / 2f).roundToInt(), ((dstHeight - height) / 2f).roundToInt()) to
            IntSize(width, height)
    }

    /** Top left of the drawn image in the coordinates of a surface whose top left is [surfaceInRoot]. */
    fun origin(backdropBounds: Rect, cropOffset: IntOffset, surfaceInRoot: Offset): Offset =
        Offset(backdropBounds.left + cropOffset.x - surfaceInRoot.x, backdropBounds.top + cropOffset.y - surfaceInRoot.y)
}

/** True when a glass surface can blur what is behind it ([BlurEffect] needs Android 12). */
val supportsRealBlur: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Surface of the launcher (dock, edit bar, edit buttons) in the current [LocalLauncherTheme]:
 * glass (the [LocalGlassBackdrop] blurred on API 31+, a translucent veil and a light border) or
 * opaque. Like Material's `Surface`, it takes the touches that land on it (they do not reach the
 * page below) and sets [LocalContentColor].
 */
@Composable
fun LauncherSurface(
    modifier: Modifier = Modifier,
    shape: Shape = LocalLauncherTheme.current.shape,
    content: @Composable BoxScope.() -> Unit,
) {
    val theme = LocalLauncherTheme.current
    val backdrop = LocalGlassBackdrop.current.takeIf { theme.style == LauncherStyle.GLASSY && supportsRealBlur }
    val position = remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .semantics(mergeDescendants = false) { isTraversalGroup = true }
            .pointerInput(Unit) {} // like Surface: a touch on it does not fall through to the page
            .clip(shape)
            .then(if (backdrop != null) Modifier.onGloballyPositioned { position.value = it.positionInRoot() } else Modifier),
        propagateMinConstraints = true,
    ) {
        if (backdrop != null) {
            Spacer(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val radius = LauncherThemeValues.BLUR_RADIUS.toPx()
                        renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                        clip = true
                    }
                    .drawBehind {
                        val bounds = backdrop.bounds.value
                        val (offset, size) = BackdropGeometry.crop(
                            backdrop.image.width, backdrop.image.height, bounds.width, bounds.height,
                        )
                        val origin = BackdropGeometry.origin(bounds, offset, position.value)
                        drawImage(
                            backdrop.image,
                            dstOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
                            dstSize = size,
                        )
                    },
            )
        }
        val border = theme.borderColor
        val dots = theme.dotGridColor
        Spacer(
            Modifier
                .matchParentSize()
                .background(theme.containerColor(blurred = backdrop != null), shape)
                .then(if (dots != null) Modifier.dotGrid(dots) else Modifier)
                .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier),
        )
        CompositionLocalProvider(LocalContentColor provides theme.contentColor) {
            Box(propagateMinConstraints = true, content = content)
        }
    }
}

/**
 * [PhasmaTheme] with the launcher [settings] (T-71): the accent becomes the colour scheme's
 * primary (none chosen: the system colours), and [LocalLauncherTheme] is provided. "Matrice"
 * (T-106) uses the monochrome colour scheme and, with its dot font, the dotted headings. [darkTheme]:
 * the home screen passes true (its menus and dialogs sit on dark glass, UI audit P1-13, Q-38
 * point 8); the settings follow the system.
 */
@Composable
fun PhasmaLauncherTheme(settings: PhasmaThemeSettings, darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    PhasmaTheme(
        darkTheme = darkTheme,
        accent = settings.accentArgb?.let { Color(it) },
        monochrome = settings.style == LauncherStyle.MATRIX,
        dotFont = settings.dotFont,
    ) {
        val values = LauncherThemeValues.from(settings, MaterialTheme.colorScheme.primary)
        CompositionLocalProvider(LocalLauncherTheme provides values, content = content)
    }
}

/**
 * Faint grid of round dots every [LauncherThemeValues.DOT_GRID_STEP], centred on the area (the
 * texture of the "Matrice" surfaces, T-106). The points are computed once per size.
 */
fun Modifier.dotGrid(color: Color): Modifier = drawWithCache {
    val step = LauncherThemeValues.DOT_GRID_STEP.toPx()
    val points = DotGrid.points(size.width, size.height, step).map { (x, y) -> Offset(x, y) }
    val radius = 0.75.dp.toPx()
    onDrawBehind {
        drawPoints(points, PointMode.Points, color, strokeWidth = radius * 2, cap = StrokeCap.Round)
    }
}

/** Positions of the dots of [dotGrid] (pure, tested on the JVM). */
object DotGrid {

    /**
     * Centres of a grid of [step] over a [width] × [height] area, margins equal on both sides and
     * at least half a step, row by row; empty when the area or the step is not positive.
     */
    fun points(width: Float, height: Float, step: Float): List<Pair<Float, Float>> {
        if (width <= 0f || height <= 0f || step <= 0f) return emptyList()
        val columns = (width / step).toInt()
        val rows = (height / step).toInt()
        if (columns == 0 || rows == 0) return emptyList()
        val left = (width - (columns - 1) * step) / 2f
        val top = (height - (rows - 1) * step) / 2f
        return buildList(columns * rows) {
            for (row in 0 until rows) for (col in 0 until columns) add(left + col * step to top + row * step)
        }
    }
}
