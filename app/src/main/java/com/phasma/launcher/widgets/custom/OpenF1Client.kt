package com.phasma.launcher.widgets.custom

import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Request budget under OpenF1's free limits (3 requests/s, 30/min, docs/QUESTIONS.md Q-29), with a
 * margin: at most [perSecond] calls in any second and [perMinute] in any minute. Pure (the clock is
 * passed in), so tested on the JVM; [OpenF1Client] waits [waitMillis] before each call.
 */
class RequestBudget(private val perSecond: Int = 2, private val perMinute: Int = 25) {
    private val sent = ArrayDeque<Long>()

    /** Milliseconds to wait at [now] before the next call may go (0: now). */
    fun waitMillis(now: Long): Long {
        while (sent.isNotEmpty() && now - sent.first >= MINUTE) sent.removeFirst()
        var wait = 0L
        if (sent.size >= perMinute) wait = maxOf(wait, sent.first + MINUTE - now)
        val lastSecond = sent.filter { now - it < SECOND }
        if (lastSecond.size >= perSecond) wait = maxOf(wait, lastSecond.first() + SECOND - now)
        return wait
    }

    /** Records a call sent at [now]. */
    fun record(now: Long) {
        sent.addLast(now)
    }

    private companion object {
        const val SECOND = 1_000L
        const val MINUTE = 60_000L
    }
}

/** What the F1 widget reads from OpenF1 (a fake replaces it in JVM tests). */
interface F1DataSource {
    suspend fun latestSession(): F1Session?
    suspend fun races(year: Int): List<F1Session>
    suspend fun drivers(sessionKey: Int): List<F1Driver>
    suspend fun positions(sessionKey: Int): List<F1PositionChange>
    suspend fun raceControl(sessionKey: Int): List<F1RaceControl>
    suspend fun laps(sessionKey: Int, lapNumber: Int): List<F1Lap>

    /** Samples in `[fromMillis, toMillis)`, of one driver or (null) of every car. */
    suspend fun locations(sessionKey: Int, fromMillis: Long, toMillis: Long, driver: Int? = null): List<F1Sample>
}

/**
 * OpenF1 REST client (T-74), free tier: historical data, no token, no account
 * (https://openf1.org, checked 2026-12-01, Q-29). Reuses the app's [OkHttpClient] (NetworkModule)
 * with a [CALL_TIMEOUT_SEC] timeout for the whole call, and keeps every call under [RequestBudget].
 * Bodies above [MAX_BODY_BYTES] are refused. A 404 "No results found." is an empty list.
 * @throws OpenF1Exception on a network, HTTP or body error (429 = rate limited).
 */
@Singleton
class OpenF1Client internal constructor(
    client: OkHttpClient,
    private val baseUrl: HttpUrl,
    private val budget: RequestBudget,
    private val clock: () -> Long,
) : F1DataSource {

    @Inject
    constructor(client: OkHttpClient) : this(client, BASE_URL.toHttpUrl(), RequestBudget(), System::currentTimeMillis)

    // No redirect followed: a 3xx is an error, never a request to another host (revue #57).
    private val http = client.newBuilder()
        .callTimeout(CALL_TIMEOUT_SEC, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
    private val gate = Mutex()

    override suspend fun latestSession(): F1Session? =
        OpenF1Parser.sessions(get("sessions", "session_key" to "latest")).firstOrNull()

    override suspend fun races(year: Int): List<F1Session> =
        OpenF1Parser.sessions(get("sessions", "year" to year.toString(), "session_type" to "Race"))

    override suspend fun drivers(sessionKey: Int): List<F1Driver> =
        OpenF1Parser.drivers(get("drivers", "session_key" to sessionKey.toString()))

    override suspend fun positions(sessionKey: Int): List<F1PositionChange> =
        OpenF1Parser.positions(get("position", "session_key" to sessionKey.toString()))

    override suspend fun raceControl(sessionKey: Int): List<F1RaceControl> =
        OpenF1Parser.raceControl(get("race_control", "session_key" to sessionKey.toString()))

    override suspend fun laps(sessionKey: Int, lapNumber: Int): List<F1Lap> =
        OpenF1Parser.laps(get("laps", "session_key" to sessionKey.toString(), "lap_number" to lapNumber.toString()))

    override suspend fun locations(sessionKey: Int, fromMillis: Long, toMillis: Long, driver: Int?): List<F1Sample> {
        val params = buildList {
            add("session_key" to sessionKey.toString())
            driver?.let { add("driver_number" to it.toString()) }
        }
        // Comparison filters are part of the parameter name (`date>=…`): sent percent-encoded,
        // as `date%3E%3D…` (checked with curl against api.openf1.org).
        val filters = listOf(
            "date%3E%3D" + OpenF1Parser.formatDate(fromMillis),
            "date%3C" + OpenF1Parser.formatDate(toMillis),
        )
        return OpenF1Parser.locations(get("location", params, filters))
    }

    private suspend fun get(endpoint: String, vararg params: Pair<String, String>): String =
        get(endpoint, params.toList(), emptyList())

    /** GET `/v1/[endpoint]?params&encodedFilters`, after waiting for the [RequestBudget]. */
    private suspend fun get(endpoint: String, params: List<Pair<String, String>>, encodedFilters: List<String>): String {
        val url = baseUrl.newBuilder().addPathSegment(endpoint).apply {
            params.forEach { (name, value) -> addQueryParameter(name, value) }
            encodedFilters.forEach { addEncodedQueryParameter(it, null) }
        }.build()
        gate.withLock {
            val wait = budget.waitMillis(clock())
            if (wait > 0) delay(wait)
            budget.record(clock())
        }
        return execute(url)
    }

    /**
     * Runs the call on OkHttp's threads; cancelling the caller cancels the [Call] at once, so a
     * widget leaving the screen leaves no request running (revue #57).
     */
    private suspend fun execute(url: HttpUrl): String = suspendCancellableCoroutine { cont ->
        val request = Request.Builder().url(url).header("Accept", "application/json").get().build()
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(OpenF1Exception("OpenF1 unreachable: ${e.message}", e))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    Result.success(read(response))
                } catch (e: OpenF1Exception) {
                    Result.failure(e)
                } catch (e: IOException) {
                    Result.failure(OpenF1Exception("OpenF1 unreachable: ${e.message}", e))
                }
                cont.resumeWith(result)
            }
        })
    }

    private fun read(response: Response): String = response.use {
        if (it.code == 404) return "[]"
        if (!it.isSuccessful) throw OpenF1Exception("OpenF1 HTTP ${it.code}", httpCode = it.code)
        val peeked = it.peekBody(MAX_BODY_BYTES + 1)
        if (peeked.contentLength() > MAX_BODY_BYTES) {
            throw OpenF1Exception("OpenF1 response larger than ${MAX_BODY_BYTES / 1024} KiB")
        }
        peeked.string()
    }

    companion object {
        const val BASE_URL = "https://api.openf1.org/v1/"
        const val CALL_TIMEOUT_SEC = 20L

        /** A whole session of `/position` is about 80 KiB, 20 s of `/location` for 22 cars about 220 KiB. */
        const val MAX_BODY_BYTES = 2L * 1024L * 1024L
    }
}
