package com.phasma.launcher.widgets.custom

import java.time.Instant
import java.time.ZoneOffset

/** What the F1 widget shows (T-74, Q-29). */
sealed interface F1Mode {
    /** Live session: needs OpenF1's paid access, never chosen while [OpenF1Access.LIVE] is false. */
    data class Live(val session: F1Session) : F1Mode

    /**
     * Replay of a finished race, always labelled « Relecture ». [sessionInProgress] is the session
     * running right now, if any, that the free tier cannot show live (the widget says so).
     */
    data class Replay(val session: F1Session, val sessionInProgress: F1Session?) : F1Mode

    /** No finished race to replay (start of the 2023 data, or OpenF1 returned none). */
    data object None : F1Mode
}

/** Access to OpenF1 live data (Q-29). */
object OpenF1Access {
    /**
     * Live data during a session requires a paid OpenF1 subscription and an OAuth token
     * (openf1.org, checked 2026-12-01). PHASMA has no account nor token: replay only (docs/GAPS.md).
     */
    const val LIVE = false
}

/** Pure choice between live and replay (T-74), tested on the JVM. */
object F1ModeDecision {

    /**
     * A race ended less than this ago may not be in the historical data yet: it is not replayed
     * (OpenF1 publishes it "after the session"; one hour is a margin, Q-29).
     */
    const val REPLAY_DELAY_MILLIS = 60 * 60 * 1000L

    /**
     * [latest] is OpenF1's `session_key=latest`; [races] the race sessions of the current (and, if
     * needed, previous) season. Live when [latest] is running at [now] and [liveAccess]; otherwise
     * the last race finished [REPLAY_DELAY_MILLIS] before [now] (cancelled ones skipped).
     */
    fun choose(now: Long, latest: F1Session?, races: List<F1Session>, liveAccess: Boolean): F1Mode {
        val inProgress = latest?.takeIf { !it.cancelled && now in it.startMillis..it.endMillis }
        if (inProgress != null && liveAccess) return F1Mode.Live(inProgress)
        val last = races
            .filter { !it.cancelled && it.endMillis + REPLAY_DELAY_MILLIS <= now }
            .maxByOrNull { it.endMillis }
            ?: return F1Mode.None
        return F1Mode.Replay(last, inProgress)
    }

    /** UTC year of [now]: the season whose races are asked first. */
    fun seasonOf(now: Long): Int = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).year
}

/**
 * Replay clock (T-74): the session is played at real speed from its start, from [anchorMillis]
 * (wall clock, when the data was loaded) on, and loops at its end.
 */
data class ReplayClock(val anchorMillis: Long, val sessionStart: Long, val sessionEnd: Long) {
    private val duration: Long get() = (sessionEnd - sessionStart).coerceAtLeast(1L)

    fun sessionTimeAt(wallMillis: Long): Long = sessionStart + Math.floorMod(wallMillis - anchorMillis, duration)
}

/** Pure computations of one frame of the widget (T-74), tested on the JVM. */
object F1Frames {

    /** A car with no sample within this time of the frame is not drawn (retired, no data, gap in the data). */
    const val MAX_HOLD_MILLIS = 5_000L

    /**
     * Position of each car at [time], linearly interpolated between the two samples around it when
     * they are at most [MAX_HOLD_MILLIS] apart. Otherwise (first or last sample, or a gap in the data)
     * the nearest sample is held if it is within [MAX_HOLD_MILLIS], else the car is not drawn.
     * [samplesByDriver] lists must be sorted by time.
     */
    fun carsAt(time: Long, samplesByDriver: Map<Int, List<F1Sample>>): Map<Int, TrackPoint> =
        samplesByDriver.mapNotNull { (driver, samples) -> interpolate(time, samples)?.let { driver to it } }.toMap()

    fun interpolate(time: Long, samples: List<F1Sample>): TrackPoint? {
        if (samples.isEmpty()) return null
        val index = upperBound(samples, time) // first sample strictly after time
        if (index == 0) {
            val first = samples.first()
            return if (first.timeMillis - time <= MAX_HOLD_MILLIS) TrackPoint(first.x, first.y) else null
        }
        val before = samples[index - 1]
        if (index == samples.size) {
            return if (time - before.timeMillis <= MAX_HOLD_MILLIS) TrackPoint(before.x, before.y) else null
        }
        val after = samples[index]
        if (after.timeMillis - before.timeMillis > MAX_HOLD_MILLIS) {
            // Gap in the data: never a straight line across it.
            val nearest = if (time - before.timeMillis <= after.timeMillis - time) before else after
            return if (kotlin.math.abs(nearest.timeMillis - time) <= MAX_HOLD_MILLIS) TrackPoint(nearest.x, nearest.y) else null
        }
        val span = (after.timeMillis - before.timeMillis).toFloat()
        if (span <= 0f) return TrackPoint(after.x, after.y)
        val t = (time - before.timeMillis) / span
        return TrackPoint(before.x + (after.x - before.x) * t, before.y + (after.y - before.y) * t)
    }

    private fun upperBound(samples: List<F1Sample>, time: Long): Int {
        var low = 0
        var high = samples.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (samples[mid].timeMillis <= time) low = mid + 1 else high = mid
        }
        return low
    }

    /**
     * Classification at [time]: each driver's latest position change at or before [time] (or his
     * first one, the grid, before the start), sorted by position; drivers sharing a position (data
     * not yet updated) keep the most recent change first.
     */
    fun standingsAt(time: Long, changes: List<F1PositionChange>): List<Int> {
        val byDriver = changes.groupBy { it.driver }.mapValues { (_, list) ->
            val sorted = list.sortedBy { it.timeMillis }
            sorted.lastOrNull { it.timeMillis <= time } ?: sorted.first()
        }
        return byDriver.values
            .sortedWith(compareBy<F1PositionChange> { it.position }.thenByDescending { it.timeMillis })
            .map { it.driver }
    }

    /**
     * Track status at [time]: the latest race-control message at or before it that is a track-wide
     * flag (category Flag, scope Track) or a SafetyCar / Vsc message (any scope), or null. Flags for one
     * driver or one sector (blue, black and white, sector yellow…) never replace it.
     */
    fun statusAt(time: Long, messages: List<F1RaceControl>): F1RaceControl? =
        messages
            .filter { it.timeMillis <= time && isTrackStatus(it) }
            .maxByOrNull { it.timeMillis }

    private fun isTrackStatus(message: F1RaceControl): Boolean = when (message.category) {
        "Flag" -> message.scope == "Track" && message.flag != "BLUE"
        "SafetyCar", "Vsc" -> true
        else -> false
    }

    /** `+mm:ss` (or `+h:mm:ss`) elapsed since the session start. */
    fun elapsedLabel(time: Long, sessionStart: Long): String {
        val seconds = ((time - sessionStart) / 1000L).coerceAtLeast(0L)
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) "+%d:%02d:%02d".format(h, m, s) else "+%02d:%02d".format(m, s)
    }
}

/**
 * Samples of the cars kept for the replay (T-74): chunks from `/location` are merged per driver,
 * sorted, and samples older than what the frame needs are dropped. Pure, tested on the JVM.
 */
class LocationBuffer {
    private val byDriver = HashMap<Int, List<F1Sample>>()

    /** End (exclusive) of the period already fetched, or null when empty. */
    var coveredUntil: Long? = null
        private set

    val samples: Map<Int, List<F1Sample>> get() = byDriver

    /** Adds the samples of `[from, to)` and drops those before [keepFrom]. */
    fun add(chunk: List<F1Sample>, to: Long, keepFrom: Long) {
        chunk.groupBy { it.driver }.forEach { (driver, list) ->
            byDriver[driver] = (byDriver[driver].orEmpty() + list).distinctBy { it.timeMillis }.sortedBy { it.timeMillis }
        }
        byDriver.replaceAll { _, list -> list.filter { it.timeMillis >= keepFrom } }
        byDriver.values.removeAll { it.isEmpty() }
        coveredUntil = maxOf(coveredUntil ?: to, to)
    }

    fun clear() {
        byDriver.clear()
        coveredUntil = null
    }
}

/**
 * Refresh plan of the F1 widget (T-74, follows v0.6 « temps réel », Q-26 / Q-29), pure:
 *  - fast (a Screen State showing the widget is active, and the widget is displayed): continuous
 *    replay, `/location` fetched by chunks of [FAST_CHUNK_MILLIS] ahead of the frame, frames every
 *    [FAST_FRAME_MILLIS] (≈ 3 requests a minute);
 *  - standby (displayed, no such state): one snapshot every [STANDBY_PERIOD_MILLIS] (1 request a minute);
 *  - not displayed: the caller stops collecting, no network at all.
 */
object F1Cadence {
    const val FAST_CHUNK_MILLIS = 20_000L
    const val FAST_LOOKAHEAD_MILLIS = 8_000L
    const val FAST_FRAME_MILLIS = 100L
    const val STANDBY_PERIOD_MILLIS = 60_000L
    const val STANDBY_WINDOW_MILLIS = 3_000L

    /** Samples kept before the frame time: a silent car is held that long ([F1Frames.MAX_HOLD_MILLIS]). */
    const val KEEP_BEHIND_MILLIS = F1Frames.MAX_HOLD_MILLIS

    /**
     * The `/location` period to fetch now for a frame at session [time], or null when the buffer
     * already covers it. A clock that jumped (replay loop, buffer behind or far ahead) restarts at [time].
     */
    fun nextFetch(time: Long, coveredUntil: Long?, fast: Boolean): LongRange? {
        if (!fast) return time until time + STANDBY_WINDOW_MILLIS
        val covered = coveredUntil?.takeIf { it in time..time + FAST_CHUNK_MILLIS + FAST_LOOKAHEAD_MILLIS }
        val from = covered ?: time
        if (covered != null && covered - time >= FAST_LOOKAHEAD_MILLIS) return null
        return from until from + FAST_CHUNK_MILLIS
    }
}
