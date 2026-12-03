package com.phasma.launcher.widgets.official.f1live

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.time.Instant
import java.util.Locale

/** Colour of a sector or mini-sector (F1 segment status codes). */
enum class SegmentColor { NONE, YELLOW, GREEN, PURPLE, PIT }

data class SectorLive(
    val time: String?,
    val color: SegmentColor,
    val segments: List<SegmentColor>,
)

data class DriverLive(
    val number: String,
    val code: String,
    val teamColour: Long,
    val position: Int?,
    val gapToLeader: String?,
    val interval: String?,
    val bestLap: String?,
    val lastLap: String?,
    val lastLapColor: SegmentColor,
    val laps: Int?,
    val inPit: Boolean,
    val retired: Boolean,
    val sectors: List<SectorLive>,
    val tyre: String?,
    /** Start of the current lap (feed time of the last lap count change), null when unknown. */
    val lapStartedAt: Instant?,
)

data class PredictionRow(val number: String, val code: String, val teamColour: Long, val position: Int, val predictedPosition: Int, val points: Double, val predictedPoints: Double)

data class TeamPrediction(val name: String, val position: Int, val predictedPosition: Int, val points: Double, val predictedPoints: Double)

/** Everything the live widgets show (T-95), derived from the merged topics. */
data class LiveSession(
    val title: String,
    val sessionType: String?,
    val lap: Int?,
    val totalLaps: Int?,
    val trackStatus: String?,
    val drivers: List<DriverLive>,
    val prediction: List<PredictionRow>,
    val teamPrediction: List<TeamPrediction>,
    val lastMessage: String?,
    /** Feed time of the last update (the widgets compute running laps from it). */
    val at: Instant?,
    /** Phone time (epoch ms) when that update was read. */
    val receivedAt: Long = 0,
)

/** Reads the merged topics into a [LiveSession] (T-95). Pure, tested on the JVM. */
object LiveModel {

    fun segment(status: Int?): SegmentColor = when (status) {
        2048 -> SegmentColor.YELLOW
        2049 -> SegmentColor.GREEN
        2051 -> SegmentColor.PURPLE
        2064 -> SegmentColor.PIT
        else -> SegmentColor.NONE
    }

    private fun lapColor(o: JsonObject?): SegmentColor = when {
        o == null -> SegmentColor.NONE
        o.bool("OverallFastest") -> SegmentColor.PURPLE
        o.bool("PersonalFastest") -> SegmentColor.GREEN
        o.str("Value").isNullOrBlank() -> SegmentColor.NONE
        else -> SegmentColor.YELLOW
    }

    fun build(topics: Map<String, JsonElement>, lapStarts: Map<String, Instant>, at: Instant?, receivedAt: Long = 0): LiveSession {
        val driverList = topics["DriverList"].obj()
        val lines = topics["TimingData"].obj()?.obj("Lines")
        val appLines = topics["TimingAppData"].obj()?.obj("Lines")
        val numbers = (driverList?.keySet().orEmpty() + lines?.keySet().orEmpty()).filter { it.all(Char::isDigit) }.distinct()
        val drivers = numbers.map { n ->
            val d = driverList?.obj(n)
            val line = lines?.obj(n)
            val stints = appLines?.obj(n)?.get("Stints")
            val lastStint = when {
                stints == null -> null
                stints.isJsonArray -> stints.asJsonArray.lastOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                stints.isJsonObject -> stints.asJsonObject.entrySet().maxByOrNull { it.key.toIntOrNull() ?: -1 }?.value?.takeIf { it.isJsonObject }?.asJsonObject
                else -> null
            }
            DriverLive(
                number = n,
                code = d?.str("Tla") ?: n,
                teamColour = colour(d?.str("TeamColour")),
                position = line?.str("Position")?.toIntOrNull() ?: d?.str("Line")?.toIntOrNull(),
                gapToLeader = line?.str("GapToLeader") ?: line?.obj("Stats")?.str("TimeDiffToFastest"),
                interval = line?.obj("IntervalToPositionAhead")?.str("Value") ?: line?.obj("Stats")?.str("TimeDifftoPositionAhead"),
                bestLap = line?.obj("BestLapTime")?.str("Value")?.takeIf { it.isNotBlank() },
                lastLap = line?.obj("LastLapTime")?.str("Value")?.takeIf { it.isNotBlank() },
                lastLapColor = lapColor(line?.obj("LastLapTime")),
                laps = line?.get("NumberOfLaps")?.takeIf { it.isJsonPrimitive }?.asInt,
                inPit = line?.bool("InPit") == true || line?.bool("PitOut") == true,
                retired = line?.bool("Retired") == true || line?.bool("Stopped") == true,
                sectors = sectors(line?.get("Sectors")),
                tyre = lastStint?.str("Compound")?.takeIf { it != "UNKNOWN" },
                lapStartedAt = lapStarts[n],
            )
        }.sortedWith(compareBy<DriverLive> { it.position ?: Int.MAX_VALUE }.thenBy { it.number.toIntOrNull() ?: 0 })
        val byNumber = drivers.associateBy { it.number }
        val prediction = topics["ChampionshipPrediction"].obj()?.obj("Drivers")?.entrySet().orEmpty().mapNotNull { (key, value) ->
            val o = value.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val number = o.str("RacingNumber") ?: key
            PredictionRow(
                number = number,
                code = byNumber[number]?.code ?: driverList?.obj(number)?.str("Tla") ?: number,
                teamColour = byNumber[number]?.teamColour ?: colour(driverList?.obj(number)?.str("TeamColour")),
                position = o.num("CurrentPosition")?.toInt() ?: return@mapNotNull null,
                predictedPosition = o.num("PredictedPosition")?.toInt() ?: return@mapNotNull null,
                points = o.num("CurrentPoints") ?: 0.0,
                predictedPoints = o.num("PredictedPoints") ?: 0.0,
            )
        }.sortedBy { it.predictedPosition }
        val teams = topics["ChampionshipPrediction"].obj()?.obj("Teams")?.entrySet().orEmpty().mapNotNull { (key, value) ->
            val o = value.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            TeamPrediction(
                name = o.str("TeamName") ?: key,
                position = o.num("CurrentPosition")?.toInt() ?: return@mapNotNull null,
                predictedPosition = o.num("PredictedPosition")?.toInt() ?: return@mapNotNull null,
                points = o.num("CurrentPoints") ?: 0.0,
                predictedPoints = o.num("PredictedPoints") ?: 0.0,
            )
        }.sortedBy { it.predictedPosition }
        val info = topics["SessionInfo"].obj()
        val lapCount = topics["LapCount"].obj()
        val messages = topics["RaceControlMessages"].obj()?.get("Messages")
        val lastMessage = when {
            messages == null -> null
            messages.isJsonArray -> messages.asJsonArray.lastOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.str("Message")
            messages.isJsonObject -> messages.asJsonObject.entrySet().maxByOrNull { it.key.toIntOrNull() ?: -1 }?.value?.takeIf { it.isJsonObject }?.asJsonObject?.str("Message")
            else -> null
        }
        return LiveSession(
            title = listOfNotNull(info?.obj("Meeting")?.str("Name"), info?.str("Name")).joinToString(" · ").ifEmpty { "F1" },
            sessionType = info?.str("Type"),
            lap = lapCount?.num("CurrentLap")?.toInt(),
            totalLaps = lapCount?.num("TotalLaps")?.toInt(),
            trackStatus = trackStatus(topics["TrackStatus"].obj()?.str("Status")),
            drivers = drivers,
            prediction = prediction,
            teamPrediction = teams,
            lastMessage = lastMessage,
            at = at,
            receivedAt = receivedAt,
        )
    }

    private fun sectors(element: JsonElement?): List<SectorLive> {
        val items: List<JsonElement> = when {
            element == null -> emptyList()
            element.isJsonArray -> element.asJsonArray.toList()
            element.isJsonObject -> element.asJsonObject.entrySet().sortedBy { it.key.toIntOrNull() ?: 0 }.map { it.value }
            else -> emptyList()
        }
        return items.mapNotNull { it.takeIf(JsonElement::isJsonObject)?.asJsonObject }.map { s ->
            val segments = s.get("Segments")
            val list = when {
                segments == null -> emptyList()
                segments.isJsonArray -> segments.asJsonArray.toList()
                segments.isJsonObject -> segments.asJsonObject.entrySet().sortedBy { it.key.toIntOrNull() ?: 0 }.map { it.value }
                else -> emptyList()
            }
            SectorLive(
                time = s.str("Value")?.takeIf { it.isNotBlank() },
                color = lapColor(s),
                segments = list.map { seg -> segment(seg.takeIf { it.isJsonObject }?.asJsonObject?.num("Status")?.toInt()) },
            )
        }
    }

    /** Text of the track status code (`1` clear… `7` VSC ending). */
    fun trackStatus(code: String?): String? = when (code) {
        "1" -> null
        "2" -> "Drapeau jaune"
        "4" -> "Voiture de sécurité"
        "5" -> "Drapeau rouge"
        "6" -> "Voiture de sécurité virtuelle"
        "7" -> "Fin de VSC"
        null -> null
        else -> "Piste : $code"
    }

    /** `RRGGBB` (or `#RRGGBB`) to ARGB, grey when invalid. */
    fun colour(hex: String?): Long = hex?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { 0xFF000000 or it } ?: 0xFF9E9E9E

    /** `1:23.4` from milliseconds, for the running lap. */
    fun lapClock(millis: Long): String {
        val ms = millis.coerceAtLeast(0)
        return "%d:%02d.%d".format(Locale.ROOT, ms / 60_000, ms / 1_000 % 60, ms / 100 % 10)
    }

    /** `S` soft, `M`, `H`, `I` intermediate, `W` wet. */
    fun tyreLetter(compound: String?): String? = when (compound?.uppercase()) {
        "SOFT" -> "S"
        "MEDIUM" -> "M"
        "HARD" -> "H"
        "INTERMEDIATE" -> "I"
        "WET" -> "W"
        else -> null
    }

    private fun JsonElement?.obj(): JsonObject? = this?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.obj(key: String): JsonObject? = get(key)?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.str(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive }?.asString
    private fun JsonObject.num(key: String): Double? = get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble }.getOrNull() }
    private fun JsonObject.bool(key: String): Boolean = get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() } == true
}

/**
 * The live state of the feed (T-95): merged topics, and when each driver started his lap (the feed
 * has no running lap time: it is counted from the feed time when the lap count changed). Not
 * thread-safe: used by the connection's single reader.
 */
class LiveState {
    private val topics = HashMap<String, JsonElement>()
    private val lapStarts = HashMap<String, Instant>()
    private val lapCounts = HashMap<String, Int>()
    private var last: Instant? = null

    fun snapshot(values: Map<String, JsonElement>) {
        for ((topic, value) in values) apply(topic, value, null)
    }

    fun apply(topic: String, data: JsonElement, at: Instant?) {
        val name = topic.removeSuffix(".z")
        if (name == "Heartbeat") {
            at?.let { last = it }
            return
        }
        topics[name] = LiveMerge.merge(topics[name], data)
        if (at != null) last = at
        if (name == "TimingData" && at != null && data.isJsonObject) {
            data.asJsonObject.get("Lines")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.forEach { (number, line) ->
                val laps = line.takeIf { it.isJsonObject }?.asJsonObject?.get("NumberOfLaps")?.takeIf { it.isJsonPrimitive }?.asInt ?: return@forEach
                if (lapCounts.put(number, laps) != laps) lapStarts[number] = at
            }
        }
    }

    fun session(receivedAt: Long = System.currentTimeMillis()): LiveSession = LiveModel.build(topics, lapStarts, last, receivedAt)

    fun isEmpty(): Boolean = topics.isEmpty()
}
