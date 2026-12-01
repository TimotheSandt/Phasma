package com.phasma.launcher.core.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shapes shared by the launcher's own surfaces (widget picker tiles, Q-23 / T-31). A single
 * place, so that a future theme setting can change the rounding everywhere at once.
 */
object LauncherShapes {

    /** Corner radius of square tiles (widget picker apps). */
    val tileCornerRadius: Dp = 20.dp

    val tile: RoundedCornerShape = RoundedCornerShape(tileCornerRadius)
}
