package com.phasma.launcher.widgets.custom

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Disk cache of circuit outlines (T-74), one small text file per circuit in [dir]:
 * `circuit-<circuit_key>.txt` (or `meeting-<meeting_key>.txt` when OpenF1 gives no circuit key).
 * Format: a `v1 minX maxX minY maxY` line, then one `x y` line per point. A file that cannot be
 * read or parsed is a miss (the track is fetched again), never an error shown to the user.
 */
class F1TrackCache(private val dir: File) {

    /** Warning log (android.util.Log by default; JVM tests replace it). */
    internal var warn: (String, Throwable?) -> Unit = { message, e -> Log.w(TAG, message, e) }

    fun get(session: F1Session): CircuitTrack? {
        val file = fileFor(session)
        if (!file.isFile) return null
        return try {
            parse(file.readLines())
        } catch (e: IOException) {
            warn("Circuit cache ${file.name} unreadable", e)
            null
        }
    }

    fun put(session: F1Session, track: CircuitTrack) {
        val file = fileFor(session)
        try {
            dir.mkdirs()
            val tmp = File(dir, "${file.name}.tmp")
            tmp.writeText(format(track))
            if (!tmp.renameTo(file)) {
                tmp.delete()
                warn("Circuit cache ${file.name} not written", null)
            }
        } catch (e: IOException) {
            warn("Circuit cache ${file.name} not written", e)
        }
    }

    internal fun fileFor(session: F1Session): File =
        File(dir, session.circuitKey?.let { "circuit-$it.txt" } ?: "meeting-${session.meetingKey}.txt")

    internal companion object {
        private const val TAG = "F1Widget"
        private const val HEADER = "v1"

        fun format(track: CircuitTrack): String = buildString {
            append("$HEADER ${track.minX} ${track.maxX} ${track.minY} ${track.maxY}\n")
            track.points.forEach { append("${it.x} ${it.y}\n") }
        }

        fun parse(lines: List<String>): CircuitTrack? {
            val header = lines.firstOrNull()?.split(' ') ?: return null
            if (header.size != 5 || header[0] != HEADER) return null
            val bounds = header.drop(1).map { it.toFloatOrNull() ?: return null }
            val points = lines.drop(1).filter { it.isNotBlank() }.map { line ->
                val parts = line.split(' ')
                if (parts.size != 2) return null
                TrackPoint(parts[0].toFloatOrNull() ?: return null, parts[1].toFloatOrNull() ?: return null)
            }
            if (points.size < 2) return null
            return CircuitTrack(points, bounds[0], bounds[1], bounds[2], bounds[3])
        }
    }
}

/** The app's [F1TrackCache], in `filesDir/f1/`. */
@Singleton
class F1TrackCacheProvider @Inject constructor(@ApplicationContext context: Context) {
    val cache = F1TrackCache(File(context.filesDir, "f1"))
}
