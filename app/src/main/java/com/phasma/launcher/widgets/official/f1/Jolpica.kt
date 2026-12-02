package com.phasma.launcher.widgets.official.f1

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.annotations.SerializedName
import com.phasma.launcher.widgets.custom.RequestBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class DriverStanding(
    val position: Int,
    val points: Double,
    val wins: Int,
    val code: String,
    val name: String,
    val teamId: String,
    val teamName: String,
)

data class TeamStanding(val position: Int, val points: Double, val wins: Int, val teamId: String, val name: String)

data class Standings<T>(val season: String, val round: Int, val rows: List<T>)

/** A session of a race weekend, start instant (UTC). */
data class F1SessionTime(val name: String, val start: Instant)

data class F1Race(
    val season: String,
    val round: Int,
    val name: String,
    val circuit: String,
    val locality: String,
    val country: String,
    /** Sessions in order, the race last. */
    val sessions: List<F1SessionTime>,
) {
    val raceStart: Instant? get() = sessions.lastOrNull { it.name == RACE }?.start

    companion object {
        const val RACE = "Course"
    }
}

data class RaceResult(val position: Int, val code: String, val teamId: String, val points: Double, val status: String, val time: String?, val fastestLap: Boolean)

data class LastRace(val race: F1Race, val results: List<RaceResult>)

/** Jolpica (Ergast successor) JSON to models (T-94). Pure, tested on the JVM. */
object JolpicaParser {
    private val gson = Gson()

    fun drivers(json: String): Standings<DriverStanding> {
        val list = table(json).standings?.lists?.firstOrNull() ?: throw F1DataException("Classement pilotes vide")
        return Standings(list.season.orEmpty(), list.round?.toIntOrNull() ?: 0, list.drivers.orEmpty().mapNotNull { d ->
            val driver = d.driver ?: return@mapNotNull null
            val team = d.constructors?.lastOrNull()
            DriverStanding(
                position = d.position?.toIntOrNull() ?: return@mapNotNull null,
                points = d.points?.toDoubleOrNull() ?: 0.0,
                wins = d.wins?.toIntOrNull() ?: 0,
                code = driver.code ?: driver.familyName?.take(3)?.uppercase() ?: "???",
                name = listOfNotNull(driver.givenName, driver.familyName).joinToString(" "),
                teamId = team?.id.orEmpty(),
                teamName = team?.name.orEmpty(),
            )
        })
    }

    fun teams(json: String): Standings<TeamStanding> {
        val list = table(json).standings?.lists?.firstOrNull() ?: throw F1DataException("Classement constructeurs vide")
        return Standings(list.season.orEmpty(), list.round?.toIntOrNull() ?: 0, list.constructors.orEmpty().mapNotNull { c ->
            TeamStanding(
                position = c.position?.toIntOrNull() ?: return@mapNotNull null,
                points = c.points?.toDoubleOrNull() ?: 0.0,
                wins = c.wins?.toIntOrNull() ?: 0,
                teamId = c.constructor?.id.orEmpty(),
                name = c.constructor?.name.orEmpty(),
            )
        })
    }

    /** Races of a `races.json` / `next.json` answer. */
    fun races(json: String): List<F1Race> = table(json).races?.races.orEmpty().mapNotNull { it.toRace() }

    fun lastRace(json: String): LastRace? {
        val dto = table(json).races?.races?.firstOrNull() ?: return null
        val race = dto.toRace() ?: return null
        val results = dto.results.orEmpty().mapNotNull { r ->
            RaceResult(
                position = r.position?.toIntOrNull() ?: return@mapNotNull null,
                code = r.driver?.code ?: r.driver?.familyName?.take(3)?.uppercase() ?: "???",
                teamId = r.constructor?.id.orEmpty(),
                points = r.points?.toDoubleOrNull() ?: 0.0,
                status = r.status.orEmpty(),
                time = r.time?.time,
                fastestLap = r.fastestLap?.rank == "1",
            )
        }.sortedBy { it.position }
        return LastRace(race, results)
    }

    private fun RaceDto.toRace(): F1Race? {
        val sessions = listOfNotNull(
            fp1?.at("Essais 1"), fp2?.at("Essais 2"), fp3?.at("Essais 3"),
            sprintQualifying?.at("Qualif. sprint"), sprint?.at("Sprint"), qualifying?.at("Qualifications"),
            SessionDto(date, time).at(F1Race.RACE),
        ).sortedBy { it.start }
        return F1Race(
            season = season.orEmpty(),
            round = round?.toIntOrNull() ?: return null,
            name = raceName?.let(::frenchName) ?: return null,
            circuit = circuit?.name.orEmpty(),
            locality = circuit?.location?.locality.orEmpty(),
            country = circuit?.location?.country.orEmpty(),
            sessions = sessions,
        )
    }

    private fun SessionDto.at(name: String): F1SessionTime? {
        val d = date ?: return null
        return try {
            val instant = if (time.isNullOrBlank()) LocalDate.parse(d).atStartOfDay(java.time.ZoneOffset.UTC).toInstant() else Instant.parse("${d}T$time")
            F1SessionTime(name, instant)
        } catch (e: DateTimeParseException) {
            null
        }
    }

    /** `Abu Dhabi Grand Prix` → `GP d'Abu Dhabi`, `Qatar Grand Prix` → `GP du Qatar` (English otherwise kept). */
    fun frenchName(name: String): String {
        val place = name.removeSuffix(" Grand Prix").trim()
        if (place == name) return name
        return "GP " + (FRENCH_GP[place] ?: place)
    }

    private val FRENCH_GP = mapOf(
        "Australian" to "d'Australie", "Chinese" to "de Chine", "Japanese" to "du Japon", "Bahrain" to "de Bahreïn",
        "Saudi Arabian" to "d'Arabie saoudite", "Miami" to "de Miami", "Emilia Romagna" to "d'Émilie-Romagne",
        "Monaco" to "de Monaco", "Spanish" to "d'Espagne", "Barcelona-Catalunya" to "de Barcelone", "Canadian" to "du Canada",
        "Austrian" to "d'Autriche", "British" to "de Grande-Bretagne", "Belgian" to "de Belgique", "Hungarian" to "de Hongrie",
        "Dutch" to "des Pays-Bas", "Italian" to "d'Italie", "Azerbaijan" to "d'Azerbaïdjan", "Singapore" to "de Singapour",
        "United States" to "des États-Unis", "Mexico City" to "de Mexico", "São Paulo" to "de São Paulo",
        "Las Vegas" to "de Las Vegas", "Qatar" to "du Qatar", "Abu Dhabi" to "d'Abu Dhabi", "Madrid" to "de Madrid",
    )

    private fun table(json: String): MrDataDto = try {
        gson.fromJson(json, RootDto::class.java)?.data ?: throw F1DataException("Réponse F1 vide")
    } catch (e: JsonParseException) {
        throw F1DataException("Réponse F1 illisible", e)
    } catch (e: IllegalStateException) {
        throw F1DataException("Réponse F1 illisible", e)
    }

    private class RootDto(@SerializedName("MRData") val data: MrDataDto?)
    private class MrDataDto(
        @SerializedName("StandingsTable") val standings: StandingsTableDto?,
        @SerializedName("RaceTable") val races: RaceTableDto?,
    )
    private class StandingsTableDto(@SerializedName("StandingsLists") val lists: List<StandingsListDto>?)
    private class StandingsListDto(
        val season: String?,
        val round: String?,
        @SerializedName("DriverStandings") val drivers: List<DriverStandingDto>?,
        @SerializedName("ConstructorStandings") val constructors: List<ConstructorStandingDto>?,
    )
    private class DriverStandingDto(
        val position: String?,
        val points: String?,
        val wins: String?,
        @SerializedName("Driver") val driver: DriverDto?,
        @SerializedName("Constructors") val constructors: List<ConstructorDto>?,
    )
    private class ConstructorStandingDto(val position: String?, val points: String?, val wins: String?, @SerializedName("Constructor") val constructor: ConstructorDto?)
    private class DriverDto(val code: String?, val givenName: String?, val familyName: String?)
    private class ConstructorDto(@SerializedName("constructorId") val id: String?, val name: String?)
    private class RaceTableDto(@SerializedName("Races") val races: List<RaceDto>?)
    private class RaceDto(
        val season: String?,
        val round: String?,
        val raceName: String?,
        @SerializedName("Circuit") val circuit: CircuitDto?,
        val date: String?,
        val time: String?,
        @SerializedName("FirstPractice") val fp1: SessionDto?,
        @SerializedName("SecondPractice") val fp2: SessionDto?,
        @SerializedName("ThirdPractice") val fp3: SessionDto?,
        @SerializedName("Qualifying") val qualifying: SessionDto?,
        @SerializedName("Sprint") val sprint: SessionDto?,
        @SerializedName("SprintQualifying") val sprintQualifying: SessionDto?,
        @SerializedName("Results") val results: List<ResultDto>?,
    )
    private class SessionDto(val date: String?, val time: String?)
    private class CircuitDto(@SerializedName("circuitName") val name: String?, @SerializedName("Location") val location: LocationDto?)
    private class LocationDto(val locality: String?, val country: String?)
    private class ResultDto(
        val position: String?,
        val points: String?,
        val status: String?,
        @SerializedName("Driver") val driver: DriverDto?,
        @SerializedName("Constructor") val constructor: ConstructorDto?,
        @SerializedName("Time") val time: TimeDto?,
        @SerializedName("FastestLap") val fastestLap: FastestLapDto?,
    )
    private class TimeDto(val time: String?)
    private class FastestLapDto(val rank: String?)
}

open class F1DataException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The F1 TV token was refused by the feed (HTTP 401 / 403): a new sign-in is needed (T-95). */
class F1TokenRefused(message: String, cause: Throwable? = null) : F1DataException(message, cause)

/** Team colours of the 2026 grid (Jolpica `constructorId`), grey for an unknown team. Pure. */
object F1Teams {
    private val COLOURS = mapOf(
        "mercedes" to 0xFF27F4D2, "ferrari" to 0xFFE8002D, "red_bull" to 0xFF3671C6, "mclaren" to 0xFFFF8000,
        "rb" to 0xFF6692FF, "alpine" to 0xFFFF87BC, "haas" to 0xFFB6BABD, "audi" to 0xFFF50537, "sauber" to 0xFF52E252,
        "williams" to 0xFF64C4FF, "aston_martin" to 0xFF229971, "cadillac" to 0xFFAAAAAD,
    )

    fun colour(teamId: String): Long = COLOURS[teamId] ?: 0xFF9E9E9E
}

/** What the standings widgets read (a fake replaces it in JVM tests). */
interface F1StandingsSource {
    suspend fun drivers(): Standings<DriverStanding>
    suspend fun teams(): Standings<TeamStanding>
    suspend fun next(): F1Race?
    suspend fun last(): LastRace?
}

/**
 * Jolpica client (T-94): https://api.jolpi.ca/ergast/f1 (free, no key, about 4 requests/s and
 * 500/h). Every answer is kept [ttlMillis] in memory and shared by every F1 widget: the standings
 * only change after a session.
 */
@Singleton
class JolpicaClient internal constructor(
    client: OkHttpClient,
    private val baseUrl: HttpUrl,
    private val clock: () -> Long,
    private val ttlMillis: Long = TTL_MILLIS,
) : F1StandingsSource {

    @Inject
    constructor(client: OkHttpClient) : this(client, BASE_URL.toHttpUrl(), System::currentTimeMillis)

    private val http = client.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
    private val mutex = Mutex()
    private val cache = HashMap<String, Pair<Long, String>>()
    private val budget = RequestBudget(perSecond = 2, perMinute = 20)

    override suspend fun drivers() = JolpicaParser.drivers(get("current/driverstandings.json"))
    override suspend fun teams() = JolpicaParser.teams(get("current/constructorstandings.json"))
    override suspend fun next(): F1Race? = JolpicaParser.races(get("current/next.json")).firstOrNull()
    override suspend fun last(): LastRace? = JolpicaParser.lastRace(get("current/last/results.json"))

    private suspend fun get(path: String): String = mutex.withLock {
        cache[path]?.let { (at, body) -> if (clock() - at < ttlMillis) return@withLock body }
        val wait = budget.waitMillis(clock())
        if (wait > 0) delay(wait)
        budget.record(clock())
        val url = baseUrl.newBuilder().addPathSegments(path).build()
        val body = withContext(Dispatchers.IO) {
            try {
                http.newCall(Request.Builder().url(url).header("User-Agent", "PHASMA-launcher").build()).execute().use { response ->
                    if (!response.isSuccessful) throw F1DataException(if (response.code == 429) "Trop de demandes F1, réessai plus tard" else "Données F1 indisponibles (HTTP ${response.code})")
                    val source = response.body?.source() ?: throw F1DataException("Réponse F1 vide")
                    if (source.request(MAX_BODY_BYTES + 1)) throw F1DataException("Réponse F1 trop grande")
                    source.buffer.readUtf8()
                }
            } catch (e: IOException) {
                throw F1DataException("Pas de réseau pour la F1", e)
            }
        }
        cache[path] = clock() to body
        body
    }

    companion object {
        const val BASE_URL = "https://api.jolpi.ca/ergast/f1/"
        const val TTL_MILLIS = 30 * 60_000L
        private const val MAX_BODY_BYTES = 1024L * 1024
    }
}
