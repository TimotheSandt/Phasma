package com.phasma.launcher.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Page indicator (T-13): dots that grow and brighten as the pager moves, following
 * `currentPageOffsetFraction` during the drag. The pager is read in the draw phase only, so a
 * drag redraws the indicator without recomposing it. The "Toutes les apps" page (after the
 * [homePageCount] home pages) is a small 2 × 2 grid instead of a dot. The [leftPageCount] left pages
 * of the suspended Screen States (T-43) come first, as dots.
 */
@Composable
fun PageIndicator(
    pagerState: PagerState,
    homePageCount: Int,
    modifier: Modifier = Modifier,
    leftPageCount: Int = 0,
) {
    val dotCount = pagerState.pageCount
    val homeIndex = pagerState.currentPage - leftPageCount
    val description = when {
        homeIndex < 0 -> "Screen State suspendu ${-homeIndex} sur $leftPageCount"
        homeIndex >= homePageCount -> "Toutes les apps"
        else -> "Page ${homeIndex + 1} sur $homePageCount"
    }
    Canvas(
        modifier = modifier
            .size(PageIndicatorMath.widthDp(dotCount).dp, PageIndicatorMath.SELECTED_DOT_SIZE_DP.dp)
            .semantics { contentDescription = description }
    ) {
        val position = pagerState.currentPage + pagerState.currentPageOffsetFraction
        for (index in 0 until dotCount) {
            val selection = PageIndicatorMath.selection(index, position)
            val sizePx = PageIndicatorMath.dotSizeDp(selection).dp.toPx()
            val color = Color(PageIndicatorMath.dotColor(selection))
            val center = Offset(PageIndicatorMath.centerXDp(index).dp.toPx(), size.height / 2f)
            if (index >= leftPageCount + homePageCount) drawAllAppsGlyph(center, sizePx, color)
            else drawCircle(color = color, radius = sizePx / 2f, center = center)
        }
    }
}

/** 2 × 2 grid of rounded squares, [sizePx] wide, centred on [center]. */
private fun DrawScope.drawAllAppsGlyph(center: Offset, sizePx: Float, color: Color) {
    val gap = sizePx * 0.2f
    val cell = (sizePx - gap) / 2f
    val left = center.x - sizePx / 2f
    val top = center.y - sizePx / 2f
    for (row in 0..1) for (col in 0..1) {
        drawRoundRect(
            color = color,
            topLeft = Offset(left + col * (cell + gap), top + row * (cell + gap)),
            size = Size(cell, cell),
            cornerRadius = CornerRadius(cell * 0.3f),
        )
    }
}

/**
 * Applies [transition] to the page [page] of [pagerState] (T-16). The offset is read inside
 * `graphicsLayer {}`: a drag updates the layer without recomposing the page. [isRtl]: the pager
 * mirrors page placement in RTL, so the compensating translation flips sign.
 */
fun Modifier.pageTransition(pagerState: PagerState, page: Int, transition: PageTransition, isRtl: Boolean): Modifier =
    if (transition == PageTransition.SLIDE) this
    else graphicsLayer {
        val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
        val t = transition.transform(offset)
        alpha = t.alpha
        scaleX = t.scale
        scaleY = t.scale
        translationX = t.translationXPx(size.width, isRtl)
    }

/** "Transition des pages" (T-16): one of [PageTransition]. */
@Composable
fun PageTransitionDialog(current: PageTransition, onChoose: (PageTransition) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transition des pages") },
        text = {
            Column {
                PageTransition.entries.forEach { transition ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = transition == current, role = Role.RadioButton) { onChoose(transition) }
                            .padding(vertical = 4.dp),
                    ) {
                        RadioButton(selected = transition == current, onClick = null)
                        Text(transition.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
