package com.phasma.launcher.aod

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Pixel-shift rule for OLED burn-in protection (T-61), pure and deterministic.
 *
 * Time is split in periods of [PERIOD_MS]. Period 0 stays at (0, 0). At the start of period k ≥ 1
 * the content glides in a straight line, over [TRANSITION_MS], from the target of period k − 1 to
 * the target of period k, then stays there until the next period: no jump. Each target is drawn
 * from `(seed, k)`, every axis in [−[MAX_SHIFT_DP], +[MAX_SHIFT_DP]] dp.
 */
object BurnInShift {

    const val MAX_SHIFT_DP = 8f
    const val PERIOD_MS = 60_000L
    const val TRANSITION_MS = 5_000L

    /** Update step while gliding (0.32 dp at most per step on one axis). */
    const val GLIDE_STEP_MS = 100L

    /** A shift in dp. */
    data class Shift(val x: Float, val y: Float) {
        companion object {
            val ZERO = Shift(0f, 0f)
        }
    }

    /** Resting place of period [period] (0 for period 0 and before). */
    fun target(period: Long, seed: Long): Shift {
        if (period <= 0) return Shift.ZERO
        val random = Random(seed * 1_000_003L + period)
        return Shift(random.nextFloat() * 2 * MAX_SHIFT_DP - MAX_SHIFT_DP, random.nextFloat() * 2 * MAX_SHIFT_DP - MAX_SHIFT_DP)
    }

    /** Shift [elapsedMs] after the AOD started (negative time = 0). */
    fun offsetAt(elapsedMs: Long, seed: Long): Shift {
        if (elapsedMs <= 0) return Shift.ZERO
        val period = elapsedMs / PERIOD_MS
        val phase = elapsedMs % PERIOD_MS
        val to = target(period, seed)
        if (period == 0L || phase >= TRANSITION_MS) return to
        val from = target(period - 1, seed)
        val f = phase.toFloat() / TRANSITION_MS
        return Shift(from.x + (to.x - from.x) * f, from.y + (to.y - from.y) * f)
    }

    /** Wait before the next update: a glide step while moving, else until the next period. */
    fun nextUpdateDelay(elapsedMs: Long): Long {
        if (elapsedMs < 0) return -elapsedMs
        val period = elapsedMs / PERIOD_MS
        val phase = elapsedMs % PERIOD_MS
        return if (period > 0 && phase < TRANSITION_MS) GLIDE_STEP_MS else PERIOD_MS - phase
    }
}

/**
 * Current burn-in shift, updated by [BurnInShift] (a step every [BurnInShift.GLIDE_STEP_MS] while
 * gliding, nothing in between). Read it only in [burnInShift] so that it never recomposes the screen.
 */
@Composable
fun rememberBurnInShift(): State<DpOffset> {
    val shift: MutableState<DpOffset> = remember { mutableStateOf(DpOffset(0.dp, 0.dp)) }
    LaunchedEffect(Unit) {
        val seed = System.currentTimeMillis()
        val start = SystemClock.elapsedRealtime()
        while (true) {
            val elapsed = SystemClock.elapsedRealtime() - start
            val s = BurnInShift.offsetAt(elapsed, seed)
            shift.value = DpOffset(s.x.dp, s.y.dp)
            delay(BurnInShift.nextUpdateDelay(elapsed))
        }
    }
    return shift
}

/** Moves the content by [shift] in the draw layer only (no recomposition, no relayout). */
fun Modifier.burnInShift(shift: State<DpOffset>): Modifier = graphicsLayer {
    translationX = shift.value.x.toPx()
    translationY = shift.value.y.toPx()
}
