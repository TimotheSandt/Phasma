package com.phasma.launcher.widgets.official.f1live

import android.util.Log
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.phasma.launcher.widgets.official.f1.F1DataException
import com.phasma.launcher.widgets.official.f1.F1TokenRefused
import com.phasma.launcher.widgets.official.f1.F1Race
import com.phasma.launcher.widgets.official.f1.F1SessionTime
import com.phasma.launcher.widgets.official.f1.JolpicaClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** When the live widgets connect (T-95): around the sessions of a race weekend. Pure. */
object LiveWindow {
    /** Connect this long before a session starts. */
    val BEFORE: Duration = Duration.ofMinutes(15)

    fun length(session: F1SessionTime): Duration = if (session.name == F1Race.RACE) Duration.ofHours(3) else Duration.ofMinutes(100)

    /** The session live (or about to be) at [now], or null. */
    fun current(race: F1Race?, now: Instant): F1SessionTime? = race?.sessions?.firstOrNull { s ->
        !now.isBefore(s.start.minus(BEFORE)) && now.isBefore(s.start.plus(length(s)))
    }

    /** The next session that has not ended at [now], or null. */
    fun next(race: F1Race?, now: Instant): F1SessionTime? = race?.sessions?.firstOrNull { now.isBefore(it.start.plus(length(it))) }
}

/** What the live widgets show (T-95). */
sealed interface LiveUi {
    data object NeedsLogin : LiveUi
    data class Expired(val since: Instant) : LiveUi
    /** The feed refused the token (HTTP 401 / 403): sign in again, or « Tester le direct » (revue #98). */
    data object Refused : LiveUi
    data class Waiting(val session: F1SessionTime?, val race: String?) : LiveUi
    data object Connecting : LiveUi
    data class Live(val session: LiveSession) : LiveUi
    data class Failed(val message: String) : LiveUi
}

/**
 * Connection to the F1 live timing feed (T-95, Q-46): SignalR Core over a WebSocket, with the F1 TV
 * token as `Authorization: Bearer`. The load balancer's cookies (AWSALB…) are kept between the
 * negotiation and the WebSocket, as FastF1 does.
 */
@Singleton
class LiveTimingConnection internal constructor(client: OkHttpClient, private val base: HttpUrl) {

    @Inject
    constructor(client: OkHttpClient) : this(client, BASE.toHttpUrl())

    private val jar = object : CookieJar {
        private val cookies = HashMap<String, Cookie>()
        @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = cookies.forEach { this.cookies[it.name] = it }
        @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> = cookies.values.filter { it.matches(url) }
    }
    private val http = client.newBuilder().cookieJar(jar).pingInterval(20, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).build()

    /** Messages of one connection; ends with an [F1DataException] when it breaks. */
    fun messages(token: String): Flow<SignalR.Message> = callbackFlow {
        val connectionToken = withContext(Dispatchers.IO) { negotiate(token) }
        val url = base.newBuilder().addQueryParameter("id", connectionToken).build()
        val wsUrl = url.toString().replaceFirst("https://", "wss://")
        val request = Request.Builder().url(wsUrl).header("Authorization", "Bearer $token").header("User-Agent", USER_AGENT).build()
        val socket = http.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(SignalR.HANDSHAKE)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    for (m in SignalR.parse(text)) {
                        when (m) {
                            is SignalR.Message.Handshake -> if (m.error == null) webSocket.send(SignalR.subscribe()) else close(F1DataException("Refus du direct : ${m.error}"))
                            SignalR.Message.Ping -> webSocket.send(SignalR.PING)
                            is SignalR.Message.Close -> close(F1DataException(m.error?.let { "Direct fermé : $it" } ?: "Direct fermé par F1"))
                            else -> trySend(m)
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val code = response?.code
                    close(if (code == 401 || code == 403) F1TokenRefused("Jeton F1 TV refusé (HTTP $code)", t) else F1DataException("Direct interrompu", t))
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    close(F1DataException("Direct fermé ($code)"))
                }
            },
        )
        awaitClose { socket.close(1000, null) }
    }

    private fun negotiate(token: String): String {
        val url = base.newBuilder().addPathSegment("negotiate").addQueryParameter("negotiateVersion", "1").build()
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer $token")
            .header("User-Agent", USER_AGENT)
            .post(ByteArray(0).toRequestBody(null))
            .build()
        try {
            http.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) throw F1TokenRefused("Jeton F1 TV refusé (HTTP ${response.code}) : reconnectez-vous")
                if (!response.isSuccessful) throw F1DataException("Direct F1 indisponible (HTTP ${response.code})")
                val body = response.body?.string().orEmpty()
                return LiveNegotiation.connectionToken(body) ?: throw F1DataException("Réponse de connexion F1 inattendue")
            }
        } catch (e: IOException) {
            throw F1DataException("Pas de réseau pour le direct F1", e)
        }
    }

    companion object {
        const val BASE = "https://livetiming.formula1.com/signalrcore"
        private const val USER_AGENT = "PHASMA-launcher"
    }
}

/**
 * The token the feed last refused (revue #97, #98): the repository does not try it again, so F1
 * is not called for nothing, until a new token is saved or a successful « Tester le direct »
 * clears it (a refusal can be passing). Thread-safe.
 */
class TokenRefusal {
    @Volatile
    private var refused: String? = null

    fun mark(token: String) {
        refused = token
    }

    fun clear() {
        refused = null
    }

    fun blocks(token: String): Boolean = token == refused
}

/**
 * Whether the live feed may be joined with [token] at [nowSeconds] (T-95): the state to show
 * instead, or null when the token can be used. Pure.
 */
fun liveTokenGate(token: F1TvToken?, refusal: TokenRefusal, nowSeconds: Long): LiveUi? = when {
    token == null -> LiveUi.NeedsLogin
    refusal.blocks(token.value) -> LiveUi.Refused
    !token.isValid(nowSeconds) -> LiveUi.Expired(Instant.ofEpochSecond(token.expiresAt))
    else -> null
}

/** Negotiation answer of SignalR Core (T-95). Pure. */
object LiveNegotiation {
    /** `connectionToken` (protocol 1), else `connectionId`; null when absent or not JSON. */
    fun connectionToken(json: String): String? = try {
        val o = JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
        (o?.get("connectionToken") ?: o?.get("connectionId"))?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
    } catch (e: JsonParseException) {
        null
    }
}

/**
 * Live timing for the widgets (T-95): connects only with a valid F1 TV token and only around a
 * session of the race weekend (Jolpica schedule, T-94), while at least one live widget is shown.
 * One connection is shared by every live widget.
 */
@Singleton
class LiveTimingRepository @Inject constructor(
    private val tokens: F1TvTokenStore,
    private val connection: LiveTimingConnection,
    private val schedule: JolpicaClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val refusal = TokenRefusal()

    /** Until when the feed is joined outside a session window (« Essayer pendant 30 min »). */
    @Volatile
    private var forceUntil: Instant = Instant.EPOCH

    val state: Flow<LiveUi> = flow {
        var failures = 0
        while (true) {
            val token = withContext(Dispatchers.IO) { tokens.load() }
            val now = Instant.now()
            val blocked = liveTokenGate(token, refusal, now.epochSecond)
            if (blocked != null) {
                emit(blocked)
                delay(30_000)
                continue
            }
            val race = try {
                schedule.next()
            } catch (e: F1DataException) {
                null
            }
            if (LiveWindow.current(race, now) == null && !forceUntil.isAfter(now)) {
                emit(LiveUi.Waiting(LiveWindow.next(race, now), race?.name))
                delay(60_000)
                continue
            }
            emit(LiveUi.Connecting)
            try {
                val live = LiveState()
                var lastEmit = 0L
                connection.messages(token!!.value).collect { m ->
                    when (m) {
                        is SignalR.Message.Snapshot -> live.snapshot(m.topics)
                        is SignalR.Message.Feed -> live.apply(m.topic, m.data, m.at)
                        else -> return@collect
                    }
                    failures = 0
                    val t = System.currentTimeMillis()
                    if (!live.isEmpty() && t - lastEmit >= EMIT_EVERY_MS) {
                        lastEmit = t
                        emit(LiveUi.Live(live.session()))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: F1TokenRefused) {
                Log.w(TAG, "Live timing: ${e.message}")
                refusal.mark(token!!.value)
                emit(LiveUi.Refused)
                continue
            } catch (e: F1DataException) {
                Log.w(TAG, "Live timing: ${e.message}")
                emit(LiveUi.Failed(e.message ?: "Direct interrompu"))
            }
            failures++
            delay((5_000L shl failures.coerceAtMost(4)).coerceAtMost(60_000))
        }
    }.shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    /**
     * Connects once now, outside any session (F1 then serves the last session's state), and says
     * what came back within [timeoutMs]: used by the account screen to check the token.
     */
    suspend fun test(timeoutMs: Long = 20_000): String {
        val token = withContext(Dispatchers.IO) { tokens.load() } ?: return "Aucun jeton : connectez-vous d'abord"
        if (!token.isValid(Instant.now().epochSecond)) return "Jeton expiré : reconnectez-vous"
        return try {
            val snapshot = withTimeoutOrNull(timeoutMs) {
                connection.messages(token.value).first { it is SignalR.Message.Snapshot } as SignalR.Message.Snapshot
            }
            if (snapshot == null) {
                "Connecté, mais aucune donnée en ${timeoutMs / 1_000} s"
            } else {
                refusal.clear() // the token works again: the widgets may use it
                val live = LiveState().apply { snapshot(snapshot.topics) }.session()
                "Connexion réussie : ${snapshot.topics.size} flux reçus (${live.title}, ${live.drivers.size} pilotes)"
            }
        } catch (e: F1DataException) {
            e.message ?: "Échec"
        } catch (e: NoSuchElementException) {
            "Connexion fermée avant les données"
        }
    }

    /** Shows the live widgets the feed for [minutes] even outside a session (to try them). */
    fun forceFor(minutes: Long) {
        forceUntil = Instant.now().plus(Duration.ofMinutes(minutes))
    }

    private companion object {
        const val TAG = "F1Live"
        const val EMIT_EVERY_MS = 500L
    }
}
