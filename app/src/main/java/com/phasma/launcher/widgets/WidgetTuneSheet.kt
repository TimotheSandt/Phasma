package com.phasma.launcher.widgets

import com.phasma.launcher.wallpaper.WidgetDepth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.phasma.launcher.core.theme.WidgetCardStyle

/**
 * Rules of the in-place widget sheet (T-115, choice SW2 of Q-52): the sizes offered and where the
 * widget goes for each. Pure, tested on the JVM.
 */
object WidgetTune {

    /** Sizes offered to a widget that does not list its own (system and JSON widgets). */
    val GENERIC_SIZES = listOf(1 to 1, 2 to 1, 2 to 2, 3 to 2, 4 to 1, 4 to 2, 4 to 3)

    /** Per-widget look of an official widget, in its own settings (no Room column). */
    const val LOOK_KEY = "look"

    /** [preferred] (or [GENERIC_SIZES]) within [limits] and [grid], largest last, no repeat. */
    fun sizes(preferred: List<Pair<Int, Int>>?, limits: SpanLimits, grid: GridSize): List<Pair<Int, Int>> =
        (preferred ?: GENERIC_SIZES)
            .filter { (w, h) -> w >= limits.minWidth && h >= limits.minHeight && w <= grid.columns && h <= grid.rows }
            .filter { (w, h) -> !limits.square || w == h }
            .distinct()
            .sortedBy { (w, h) -> w * h }

    /**
     * Where the widget at [rect] goes at [size]: same top-left cell, moved left or up only as far
     * as the grid needs.
     */
    fun target(rect: GridRect, size: Pair<Int, Int>, grid: GridSize): GridRect {
        val (w, h) = size
        return GridRect(rect.x.coerceAtMost(grid.columns - w).coerceAtLeast(0), rect.y.coerceAtMost(grid.rows - h).coerceAtLeast(0), w, h)
    }

    /** True when [target] fits the grid without covering [others]. */
    fun isFree(target: GridRect, others: List<GridRect>, grid: GridSize): Boolean =
        grid.contains(target) && others.none { it.overlaps(target) }

    /** The look stored for one official widget, or null: the one of the home. */
    fun lookOf(settings: Map<String, String>?): WidgetCardStyle? = WidgetCardStyle.fromStored(settings?.get(LOOK_KEY))
}

/**
 * The sheet that tunes a widget where it stands (T-115, SW2): its size, its look (official widgets)
 * and its place among the wallpaper's layers, each applied at once while the widget stays on the home.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun WidgetTuneSheet(
    title: String,
    rect: GridRect,
    sizes: List<Pair<Int, Int>>,
    canTake: (Pair<Int, Int>) -> Boolean,
    onSize: (Pair<Int, Int>) -> Unit,
    look: WidgetCardStyle?,
    onLook: ((WidgetCardStyle?) -> Unit)?,
    depthChoices: List<Int>,
    depth: Int,
    onDepth: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding(),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (sizes.size > 1) {
                Text("Taille", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sizes.forEach { size ->
                        val (w, h) = size
                        FilterChip(
                            selected = rect.width == w && rect.height == h,
                            enabled = canTake(size),
                            onClick = { onSize(size) },
                            label = { Text("$w × $h") },
                        )
                    }
                }
            }
            if (onLook != null) {
                Text("Style", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = look == null, onClick = { onLook(null) }, label = { Text("Celui de l'accueil") })
                    WidgetCardStyle.entries.forEach { style ->
                        FilterChip(selected = look == style, onClick = { onLook(style) }, label = { Text(style.label) })
                    }
                }
            }
            if (depthChoices.size > 1) {
                Text("Place dans la profondeur", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    depthChoices.forEach { choice ->
                        FilterChip(selected = depth == choice, onClick = { onDepth(choice) }, label = { Text(WidgetDepth.label(choice)) })
                    }
                }
            }
        }
    }
}
