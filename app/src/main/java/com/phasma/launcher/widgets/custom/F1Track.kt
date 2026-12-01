package com.phasma.launcher.widgets.custom

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A point in OpenF1 circuit coordinates (or, after [TrackFrame.project], in widget pixels). */
data class TrackPoint(val x: Float, val y: Float)

/**
 * Outline of a circuit in OpenF1 coordinates (T-74): the simplified path of one lap of one car,
 * and the bounds every car position is projected with ([frame]). Built by [CircuitTracks.build].
 */
data class CircuitTrack(
    val points: List<TrackPoint>,
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
) {
    val width: Float get() = maxX - minX
    val height: Float get() = maxY - minY

    /**
     * Mapping into a [widthPx] × [heightPx] rectangle with [paddingPx] on each side: the same scale on
     * both axes (proportions kept), centred, y axis inverted (OpenF1's y grows upwards, the screen's downwards).
     */
    fun frame(widthPx: Float, heightPx: Float, paddingPx: Float = 0f): TrackFrame {
        val innerW = max(widthPx - 2 * paddingPx, 1f)
        val innerH = max(heightPx - 2 * paddingPx, 1f)
        val scale = min(innerW / max(width, MIN_EXTENT), innerH / max(height, MIN_EXTENT))
        val offsetX = paddingPx + (innerW - width * scale) / 2f
        val offsetY = paddingPx + (innerH - height * scale) / 2f
        return TrackFrame(scale, offsetX, offsetY, minX, maxY)
    }

    private companion object {
        const val MIN_EXTENT = 1f
    }
}

/** Projection of circuit coordinates into widget pixels (see [CircuitTrack.frame]). */
data class TrackFrame(val scale: Float, val offsetX: Float, val offsetY: Float, val minX: Float, val maxY: Float) {
    fun project(x: Float, y: Float): TrackPoint =
        TrackPoint(offsetX + (x - minX) * scale, offsetY + (maxY - y) * scale)

    fun project(point: TrackPoint): TrackPoint = project(point.x, point.y)
}

/** Pure construction of a [CircuitTrack] from `/location` samples (T-74), tested on a recorded lap. */
object CircuitTracks {

    /** Fewer distinct points than this is not a lap (car in the garage, missing data). */
    const val MIN_POINTS = 20

    /** Simplification tolerance, as a fraction of the larger side of the circuit (0.4 %). */
    const val TOLERANCE_RATIO = 0.004f

    /**
     * Track of one lap: [samples] of one car sorted by time, repeated positions (car stopped) removed,
     * then simplified ([simplify]). Null when fewer than [MIN_POINTS] distinct points remain or the
     * points have no extent.
     */
    fun build(samples: List<F1Sample>): CircuitTrack? {
        val points = samples.sortedBy { it.timeMillis }
            .map { TrackPoint(it.x, it.y) }
            .fold(ArrayList<TrackPoint>()) { acc, p -> if (acc.lastOrNull() != p) acc.add(p); acc }
        if (points.size < MIN_POINTS) return null
        val minX = points.minOf { it.x }
        val maxX = points.maxOf { it.x }
        val minY = points.minOf { it.y }
        val maxY = points.maxOf { it.y }
        val extent = max(maxX - minX, maxY - minY)
        if (extent <= 0f) return null
        return CircuitTrack(simplify(points, extent * TOLERANCE_RATIO), minX, maxX, minY, maxY)
    }

    /**
     * Ramer–Douglas–Peucker: keeps the first and last points and every point farther than [epsilon]
     * from the chord of its section. Iterative (a lap has a few hundred points, no deep recursion).
     */
    fun simplify(points: List<TrackPoint>, epsilon: Float): List<TrackPoint> {
        if (points.size < 3) return points
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.lastIndex)
        while (stack.isNotEmpty()) {
            val (first, last) = stack.removeLast()
            var farthest = -1
            var farthestDistance = epsilon
            for (i in first + 1 until last) {
                val d = distanceToSegment(points[i], points[first], points[last])
                if (d > farthestDistance) {
                    farthest = i
                    farthestDistance = d
                }
            }
            if (farthest >= 0) {
                keep[farthest] = true
                stack.addLast(first to farthest)
                stack.addLast(farthest to last)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    internal fun distanceToSegment(p: TrackPoint, a: TrackPoint, b: TrackPoint): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val length2 = dx * dx + dy * dy
        if (length2 == 0f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / length2).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    /** True when the lap closes on itself (last point within 5 % of the circuit size of the first). */
    fun isClosed(track: CircuitTrack): Boolean {
        val first = track.points.firstOrNull() ?: return false
        val last = track.points.last()
        return abs(first.x - last.x) + abs(first.y - last.y) <= max(track.width, track.height) * 0.05f
    }
}
