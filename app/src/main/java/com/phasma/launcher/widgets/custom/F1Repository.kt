package com.phasma.launcher.widgets.custom

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Everything loaded once for a session: drivers, classification changes, race control, track. */
data class F1SessionData(
    val mode: F1Mode,
    val drivers: Map<Int, F1Driver> = emptyMap(),
    val positions: List<F1PositionChange> = emptyList(),
    val raceControl: List<F1RaceControl> = emptyList(),
    val track: CircuitTrack? = null,
    val loadedAt: Long = 0L,
) {
    val session: F1Session?
        get() = when (mode) {
            is F1Mode.Live -> mode.session
            is F1Mode.Replay -> mode.session
            F1Mode.None -> null
        }

    /** Session time shown at [wallMillis]: replay loop from [loadedAt], or now minus the live delay. */
    fun sessionTimeAt(wallMillis: Long): Long? = when (mode) {
        is F1Mode.Live -> wallMillis - LIVE_DELAY_MILLIS
        is F1Mode.Replay -> ReplayClock(loadedAt, mode.session.startMillis, mode.session.endMillis).sessionTimeAt(wallMillis)
        F1Mode.None -> null
    }

    companion object {
        /** OpenF1 live data is about 3 s behind the track; 5 s leaves room for the next chunk. */
        const val LIVE_DELAY_MILLIS = 5_000L
    }
}

/** One car on the widget, in circuit coordinates (projected when drawn). */
data class F1CarDot(val driver: F1Driver, val point: TrackPoint, val position: Int?)

/** One frame of the widget (T-74). [live] false = « Relecture » label, always. */
data class F1Frame(
    val live: Boolean,
    val title: String,
    val elapsed: String,
    val track: CircuitTrack?,
    val cars: List<F1CarDot>,
    val standings: List<F1Driver>,
    val status: String?,
    /** A session running now that the free tier cannot show live, or null. */
    val inProgress: String?,
)

sealed interface F1UiState {
    data object Loading : F1UiState
    data class Unavailable(val message: String) : F1UiState
    data class Ready(val frame: F1Frame) : F1UiState
}

/** Loads a session's data from OpenF1 (T-74), with the circuit outline from [cache] when known. */
class F1Loader(
    private val source: F1DataSource,
    private val cache: F1TrackCache,
    private val clock: () -> Long,
    private val liveAccess: Boolean = OpenF1Access.LIVE,
) {
    /** Warning log (android.util.Log by default; JVM tests replace it). */
    internal var warn: (String, Throwable) -> Unit = { message, e -> Log.w("F1Widget", message, e) }

    suspend fun load(): F1SessionData {
        val now = clock()
        val latest = source.latestSession()
        val season = F1ModeDecision.seasonOf(now)
        var mode = F1ModeDecision.choose(now, latest, source.races(season), liveAccess)
        if (mode == F1Mode.None) mode = F1ModeDecision.choose(now, latest, source.races(season - 1), liveAccess)
        val session = when (mode) {
            is F1Mode.Live -> mode.session
            is F1Mode.Replay -> mode.session
            F1Mode.None -> return F1SessionData(mode, loadedAt = now)
        }
        val drivers = source.drivers(session.sessionKey).associateBy { it.number }
        val positions = source.positions(session.sessionKey)
        val raceControl = source.raceControl(session.sessionKey)
        // Without an outline the cars and classification still show ("Tracé indisponible"); retried at the next load.
        val track = cache.get(session) ?: try {
            buildTrack(session)?.also { cache.put(session, it) }
        } catch (e: OpenF1Exception) {
            warn("Circuit outline not built", e)
            null
        }
        return F1SessionData(mode, drivers, positions, raceControl, track, loadedAt = now)
    }

    /**
     * Outline from one lap of one car: the fastest valid lap among [TRACK_LAPS] (lap 1 starts on the
     * grid, lap 2 or 3 is a full flying lap in a race), then that car's samples during the lap.
     */
    internal suspend fun buildTrack(session: F1Session): CircuitTrack? {
        for (lapNumber in TRACK_LAPS) {
            val lap = source.laps(session.sessionKey, lapNumber)
                .filter { it.startMillis != null && it.durationSec != null && it.durationSec in LAP_SECONDS }
                .minByOrNull { it.durationSec!! }
                ?: continue
            val start = lap.startMillis!!
            val samples = source.locations(session.sessionKey, start, start + (lap.durationSec!! * 1000).toLong(), lap.driver)
            CircuitTracks.build(samples)?.let { return it }
        }
        return null
    }

    private companion object {
        val TRACK_LAPS = listOf(2, 3)
        val LAP_SECONDS = 55.0..200.0
    }
}

/**
 * Data and playback of the « F1 en direct » widget (T-74). The session data is loaded once and
 * shared by every F1 widget (reloaded after [RELOAD_MILLIS], when a new race may have ended);
 * [frames] then plays it at the widget's cadence ([F1Cadence]). Nothing runs while no one collects:
 * the widget collects only while it is displayed and the app started, so a hidden widget costs no network.
 */
@Singleton
class F1Repository internal constructor(
    private val source: F1DataSource,
    private val loader: F1Loader,
    private val clock: () -> Long,
) {
    @Inject
    constructor(client: OpenF1Client, caches: F1TrackCacheProvider) :
        this(client, F1Loader(client, caches.cache, System::currentTimeMillis), System::currentTimeMillis)

    /** Warning log (android.util.Log by default; JVM tests replace it). */
    internal var warn: (String, Throwable) -> Unit = { message, e -> Log.w(TAG, message, e) }

    private val lock = Mutex()
    private var data: F1SessionData? = null

    private suspend fun sessionData(): F1SessionData = lock.withLock {
        data?.takeIf { clock() - it.loadedAt < RELOAD_MILLIS } ?: loader.load().also { data = it }
    }

    /**
     * Frames for one widget: [fast] while a Screen State showing it is active (see [F1Cadence]).
     * Produced on [Dispatchers.IO] (disk cache, parsing): the collector only receives the frames.
     */
    fun frames(fast: Boolean): Flow<F1UiState> = framesOn(fast).flowOn(Dispatchers.IO)

    /** [frames] without the dispatcher switch (tests run it on their virtual-time dispatcher). */
    internal fun framesOn(fast: Boolean): Flow<F1UiState> = flow {
        emit(F1UiState.Loading)
        while (true) {
            val loaded = try {
                sessionData()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warn("F1 session not loaded", e)
                emit(F1UiState.Unavailable("OpenF1 injoignable, nouvel essai dans une minute"))
                delay(RETRY_MILLIS)
                continue
            }
            if (loaded.mode == F1Mode.None) {
                emit(F1UiState.Unavailable("Aucune course à rejouer"))
                delay(RELOAD_MILLIS)
                continue
            }
            play(loaded, fast) { emit(it) }
        }
    }

    /**
     * Plays [data] until it is due for a reload; [emit] receives each frame. In fast mode the next
     * chunk is fetched in the background while the frames go on (no freeze at each request).
     */
    private suspend fun play(data: F1SessionData, fast: Boolean, emit: suspend (F1UiState) -> Unit) = coroutineScope {
        val session = data.session ?: return@coroutineScope
        val buffer = LocationBuffer()
        var nextFetchAllowed = 0L
        var pending: Deferred<List<F1Sample>?>? = null
        var pendingRange: LongRange? = null

        suspend fun fetch(range: LongRange): List<F1Sample>? = try {
            source.locations(session.sessionKey, range.first, range.last + 1)
        } catch (e: CancellationException) {
            throw e
        } catch (e: OpenF1Exception) {
            warn("F1 positions not fetched", e)
            nextFetchAllowed = clock() + if (e.rateLimited) RETRY_MILLIS else ERROR_PAUSE_MILLIS
            null
        }

        while (clock() - data.loadedAt < RELOAD_MILLIS) {
            val time = data.sessionTimeAt(clock()) ?: return@coroutineScope
            val done = pending?.takeIf { it.isCompleted }
            if (done != null) {
                val range = pendingRange!!
                pending = null
                done.await()?.let { buffer.add(it, to = range.last + 1, keepFrom = time - F1Cadence.KEEP_BEHIND_MILLIS) }
            }
            val covered = buffer.coveredUntil
            if (covered != null && (covered < time || covered > time + F1Cadence.FAST_CHUNK_MILLIS * 2)) buffer.clear()
            val range = F1Cadence.nextFetch(time, buffer.coveredUntil, fast)
            if (range != null && pending == null && clock() >= nextFetchAllowed) {
                if (fast && buffer.coveredUntil != null) {
                    pendingRange = range
                    pending = async { fetch(range) }
                } else {
                    fetch(range)?.let { chunk ->
                        buffer.clear()
                        buffer.add(chunk, to = range.last + 1, keepFrom = time - F1Cadence.KEEP_BEHIND_MILLIS)
                    }
                }
            }
            emit(F1UiState.Ready(frameAt(data, time, buffer.samples)))
            delay(if (fast) F1Cadence.FAST_FRAME_MILLIS else F1Cadence.STANDBY_PERIOD_MILLIS)
        }
        pending?.cancel()
    }

    companion object {
        private const val TAG = "F1Widget"
        const val RELOAD_MILLIS = 6 * 60 * 60 * 1000L
        const val RETRY_MILLIS = 60_000L
        const val ERROR_PAUSE_MILLIS = 10_000L

        /** One frame at session [time] (pure, tested on the JVM). */
        fun frameAt(data: F1SessionData, time: Long, samples: Map<Int, List<F1Sample>>): F1Frame {
            val session = requireNotNull(data.session)
            val standings = F1Frames.standingsAt(time, data.positions)
            val positionOf = standings.withIndex().associate { (i, driver) -> driver to i + 1 }
            val cars = F1Frames.carsAt(time, samples).mapNotNull { (number, point) ->
                val driver = data.drivers[number] ?: return@mapNotNull null
                F1CarDot(driver, point, positionOf[number])
            }.sortedByDescending { it.position ?: Int.MAX_VALUE } // leader drawn last, on top
            val inProgress = (data.mode as? F1Mode.Replay)?.sessionInProgress?.let {
                "${it.sessionName} ${it.countryName} en cours : direct réservé aux abonnés OpenF1"
            }
            return F1Frame(
                live = data.mode is F1Mode.Live,
                title = listOf(session.countryName, session.sessionName, session.year.toString())
                    .filter { it.isNotBlank() && it != "0" }.joinToString(" · "),
                elapsed = F1Frames.elapsedLabel(time, session.startMillis),
                track = data.track,
                cars = cars,
                standings = standings.mapNotNull { data.drivers[it] },
                status = F1Frames.statusAt(time, data.raceControl)?.message,
                inProgress = inProgress,
            )
        }
    }
}
