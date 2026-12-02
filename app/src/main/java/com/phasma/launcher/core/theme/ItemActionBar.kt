package com.phasma.launcher.core.theme

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * Row of icon buttons right under a selected item of home (an app or a widget), or right above it
 * when [above] (the item touches the bottom of the page) — UI audit P1-9, Timothe's feedback of
 * 2026-12-02 for the widgets. [itemHeight] is the height of the item it is attached to. A popup
 * that does not take the focus: the gesture that selected the item can go on dragging it.
 */
@Composable
fun ItemActionBar(itemHeight: Dp, above: Boolean, onDismiss: () -> Unit, buttons: @Composable RowScope.() -> Unit) {
    val density = LocalDensity.current
    val offsetY = with(density) { if (above) -(BAR_HEIGHT + GAP).roundToPx() else (itemHeight + GAP).roundToPx() }
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    Popup(
        alignment = Alignment.TopCenter,
        offset = IntOffset(0, offsetY),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
    ) {
        AnimatedVisibility(
            visibleState = visible,
            enter = fadeIn(tween(Motion.FAST)) + scaleIn(tween(Motion.FAST, easing = Motion.enter), initialScale = 0.9f),
        ) {
            val shape = RoundedCornerShape(Radius.xl)
            Row(
                modifier = Modifier
                    .shadow(Elevation.bar, shape)
                    .background(Color.Black.copy(alpha = Scrim.ACTION), shape)
                    .height(BAR_HEIGHT)
                    .padding(horizontal = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                content = buttons,
            )
        }
    }
}

/** Icon-only button of an [ItemActionBar]; [label] is read by TalkBack. [tint] marks a destructive action. */
@Composable
fun ItemActionButton(icon: ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = label, tint = tint)
    }
}

/** Thin vertical line before the destructive actions of an [ItemActionBar]. */
@Composable
fun ItemActionDivider() {
    Box(Modifier.padding(horizontal = Spacing.xs).width(1.dp).height(24.dp).background(Color.White.copy(alpha = 0.2f)))
}

private val BAR_HEIGHT = 52.dp
private val GAP = 6.dp
