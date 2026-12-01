package com.phasma.launcher.widgets

import android.util.Log
import com.phasma.launcher.widgets.WidgetDataFetcher.FetchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.utf8Size
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.random.Random
import javax.inject.Singleton

/**
 * WebSocket client for JSON widgets that declare an `api.webSocketUrl` (T-55). [WebSocketEventSession]
 * calls [open] while a Screen State showing the widget is active (decision tree of T-54,
 * `screenstates/EventPolling.kt`).
 *
 * Same protections as [WidgetDataFetcher] (Q-15, Q-27):
 *  - `wss://` only (`ws://` is refused, see Q-27); no userinfo; no placeholder in the scheme, host
 *    or port;
 *  - `{{KEY}}` in the url and in `api.headers` are resolved only for tokens bound to the origin of
 *    the WebSocket url taken as https (`wss://host:port` → `https://host:port`), checked again on
 *    the resolved url before each connection;
 *  - redirects are not followed (a redirected handshake fails), so token headers never leave the origin;
 *  - a message larger than [MAX_MESSAGE_BYTES] closes the connection (code 1009) and is dropped.
 *
 * Errors never echo the resolved url or headers: they may carry tokens.
 */
@Singleton
class WidgetWebSocketClient internal constructor(
    client: OkHttpClient,
    private val tokenRepository: TokenRepository,
    private val policy: Policy,
    private val log: (String) -> Unit,
) {

    @Inject
    constructor(client: OkHttpClient, tokenRepository: TokenRepository) :
        this(client, tokenRepository, Policy(), { message -> Log.w(TAG, message) })

    /**
     * [allowCleartext] exists for JVM tests (MockWebServer has no TLS here); it is false in the app.
     * Backoff: [initialBackoffMs] after the first failure, doubled each time, at most [maxBackoffMs],
     * with jitter ([withJitter]); reset once a connection opens. [pingIntervalMs]: a missing pong
     * after this delay fails the connection, which is then reopened.
     */
    data class Policy(
        val allowCleartext: Boolean = false,
        val initialBackoffMs: Long = 1_000L,
        val maxBackoffMs: Long = 60_000L,
        val maxMessageBytes: Long = MAX_MESSAGE_BYTES,
        val pingIntervalMs: Long = 30_000L,
        /**
         * Connections failed in a row, none opened in between, after which the message flow fails
         * with [ConnectionsFailed] (Q-28); null retries forever.
         */
        val maxConsecutiveFailures: Int? = MAX_CONSECUTIVE_FAILURES,
    )

    /** The message flow gave up after [failures] connections failed in a row (Q-28). No token value. */
    class ConnectionsFailed(val failures: Int) : Exception("$failures failed connections in a row")

    /** Result of [open]: a refusal with a message that contains no token value, or the messages. */
    sealed interface Opening {
        data class Refused(val message: String) : Opening

        /**
         * JSON bodies received, in order. Cold: collecting connects, reconnects with backoff after a
         * failure or a close by the server, and stops (closing the socket, code 1000) when the
         * collector is cancelled. Completes if the configuration becomes refused (token removed or
         * unbound), checked before each connection and on each message (the open socket is then closed); fails with [ConnectionsFailed] after
         * [Policy.maxConsecutiveFailures] connections failed in a row without one opening. Non-JSON and binary messages are logged and skipped.
         */
        data class Ready(val messages: Flow<String>) : Opening
    }

    /** Connection checked for [config] (one handshake request) or refused. */
    internal sealed interface Endpoint {
        data class Ready(val request: Request) : Endpoint
        data class Refused(val message: String) : Endpoint
    }

    /** Handshakes do not follow redirects: OkHttp would forward token headers to another host. */
    private val socketClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        // A network lost without a close or an error would block the session forever: a missing
        // pong fails it (SocketTimeoutException) and the reconnection loop takes over.
        .pingInterval(policy.pingIntervalMs, TimeUnit.MILLISECONDS)
        .build()

    /** Checks [config] once (tokens, scheme, origin) and returns its message flow, or why it is refused. */
    suspend fun open(config: ApiWidgetConfig): Opening = withContext(Dispatchers.IO) {
        when (val endpoint = endpoint(config)) {
            is Endpoint.Refused -> Opening.Refused(endpoint.message)
            is Endpoint.Ready -> Opening.Ready(messages(config))
        }
    }

    private fun messages(config: ApiWidgetConfig): Flow<String> = flow {
        var failures = 0 // backoff step
        var unopened = 0 // connections failed in a row, none opened in between (Q-28)
        while (true) {
            // Checked again before every connection: a token removed or unbound is not sent.
            val request = when (val endpoint = endpoint(config)) {
                is Endpoint.Refused -> {
                    log("WebSocket of ${config.id} stopped: ${endpoint.message}")
                    return@flow
                }
                is Endpoint.Ready -> endpoint.request
            }
            val opened = AtomicBoolean(false)
            var revoked: String? = null
            try {
                session(request) { opened.set(true) }
                    // Checked on every message too: a token removed or unbound closes an open socket (revue #56).
                    .takeWhile { _ ->
                        when (val check = endpoint(config)) {
                            is Endpoint.Refused -> { revoked = check.message; false }
                            is Endpoint.Ready -> true
                        }
                    }
                    .collect { text ->
                        if (isJson(text)) emit(text) else log("WebSocket of ${config.id}: non-JSON message ignored")
                    }
                revoked?.let { reason ->
                    log("WebSocket of ${config.id} stopped: $reason")
                    return@flow
                }
                log("WebSocket of ${config.id} closed by the server")
            } catch (e: SessionError) {
                log("WebSocket of ${config.id}: ${e.message}")
            }
            if (opened.get()) {
                failures = 0
                unopened = 0
            } else {
                unopened++
                val max = policy.maxConsecutiveFailures
                if (max != null && unopened >= max) {
                    log("WebSocket of ${config.id} stopped: $unopened failed connections in a row")
                    throw ConnectionsFailed(unopened)
                }
            }
            delay(withJitter(backoffMs(failures++, policy.initialBackoffMs, policy.maxBackoffMs), Random.Default))
        }
    }.flowOn(Dispatchers.IO)

    /** One connection: its text messages, completing on a normal close, failing with [SessionError]. */
    private fun session(request: Request, onOpened: () -> Unit): Flow<String> = callbackFlow {
        // Set once a close frame is queued (too big, or answer to the server): cleanup must then not
        // cancel the socket, which could drop that frame (OkHttp cancels it later by itself).
        val closing = AtomicBoolean(false)
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = onOpened()

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.length > policy.maxMessageBytes || text.utf8Size() > policy.maxMessageBytes) {
                    closing.set(true)
                    webSocket.close(CLOSE_TOO_BIG, "Message too big")
                    close(SessionError("message larger than ${policy.maxMessageBytes / 1024} KiB, connection closed"))
                    return
                }
                trySend(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                log("WebSocket: binary message ignored (${bytes.size} bytes)")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                closing.set(true)
                webSocket.close(CLOSE_NORMAL, null)
                close()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                close(SessionError(response?.let { "handshake refused (HTTP ${it.code})" } ?: "network error: ${t.javaClass.simpleName}"))
            }
        }
        val socket = socketClient.newWebSocket(request, listener)
        awaitClose {
            if (!closing.get() && !socket.close(CLOSE_NORMAL, "Widget closed")) socket.cancel()
        }
    }.buffer(MESSAGE_BUFFER, BufferOverflow.DROP_OLDEST)

    /** Error of one connection, with a message that contains no token value. */
    private class SessionError(override val message: String) : Exception(message)

    internal fun endpoint(config: ApiWidgetConfig): Endpoint {
        val rawUrl = config.api.webSocketUrl ?: return Endpoint.Refused("No webSocketUrl")
        val template = httpForm(rawUrl, policy.allowCleartext) ?: return Endpoint.Refused(
            if (policy.allowCleartext) "WebSocket url must start with wss:// or ws://" else "WebSocket url must start with wss://",
        )
        val rawHeaders = config.api.headers
        // Same rule as the fetcher (Q-15): the origin comes from the url as written.
        val origin = TokenOrigins.of(template) ?: return Endpoint.Refused(
            if (TokenPlaceholders.resolve(template) { "a" }.toHttpUrlOrNull() == null) "Invalid WebSocket url"
            else "A token cannot be part of the WebSocket scheme, host or port",
        )
        val keys = (listOf(rawUrl) + rawHeaders.keys + rawHeaders.values)
            .flatMapTo(LinkedHashSet()) { TokenPlaceholders.keysIn(it) }
        val missing = keys.filter { tokenRepository.getToken(it) == null }
        if (missing.isNotEmpty()) return Endpoint.Refused("Missing token: ${missing.joinToString()}")
        val refused = keys.filter { !tokenRepository.isAllowed(it, origin) }
        if (refused.isNotEmpty()) {
            return Endpoint.Refused("Token not allowed for ${TokenOrigins.display(origin)}: ${refused.joinToString()}")
        }
        val resolve: (String) -> String = { input -> TokenPlaceholders.resolve(input, tokenRepository::getToken) }

        val resolvedUrl = resolve(template)
        val url = resolvedUrl.toHttpUrlOrNull() ?: return Endpoint.Refused("Invalid WebSocket url")
        if (TokenOrigins.ofResolved(resolvedUrl) != origin) {
            return Endpoint.Refused("Resolved WebSocket url is not at ${TokenOrigins.display(origin)}")
        }
        val headers = try {
            Headers.Builder().apply {
                rawHeaders.forEach { (name, value) -> add(resolve(name), resolve(value)) }
            }.build()
        } catch (e: IllegalArgumentException) {
            return Endpoint.Refused("Invalid header in widget configuration")
        }
        return Endpoint.Ready(Request.Builder().url(url).headers(headers).build())
    }

    companion object {
        private const val TAG = "WidgetWebSocket"
        const val MAX_MESSAGE_BYTES = WidgetDataFetcher.MAX_BODY_BYTES
        const val MAX_CONSECUTIVE_FAILURES = 3
        private const val MESSAGE_BUFFER = 64
        private const val CLOSE_NORMAL = 1000
        private const val CLOSE_TOO_BIG = 1009

        /**
         * [url] with `wss://` turned into `https://` (and `ws://` into `http://` if [allowCleartext]),
         * or null for any other scheme. Pure logic.
         */
        fun httpForm(url: String, allowCleartext: Boolean = false): String? {
            val trimmed = url.trim()
            return when {
                trimmed.startsWith("wss://", ignoreCase = true) -> "https://" + trimmed.substring(6)
                allowCleartext && trimmed.startsWith("ws://", ignoreCase = true) -> "http://" + trimmed.substring(5)
                else -> null
            }
        }

        /** Delay before reconnection number [failures] (0-based): [initialMs] doubled each time, at most [maxMs]. */
        /** [delayMs] with jitter: between half of it and all of it, so widgets do not reconnect in step. */
        fun withJitter(delayMs: Long, random: Random): Long {
            if (delayMs <= 0) return 0
            val half = delayMs / 2
            return half + random.nextLong(delayMs - half + 1)
        }

        fun backoffMs(failures: Int, initialMs: Long, maxMs: Long): Long {
            val shift = failures.coerceIn(0, 30)
            return minOf(maxMs, initialMs shl shift)
        }

        private fun isJson(text: String): Boolean = try {
            JsonPathExtractor.parseJson(text)
            true
        } catch (e: IllegalArgumentException) {
            false
        }
    }
}

/**
 * Values of one WebSocket message for `widget_data` (T-55): the same `jsonPath` fields as polling,
 * read by [JsonPathExtractor]. Pure logic.
 */
object WebSocketMessageValues {

    fun of(message: String, config: ApiWidgetConfig): FetchResult {
        val extraction = try {
            JsonPathExtractor.extract(message, config.fields)
        } catch (e: IllegalArgumentException) {
            return FetchResult.Failure("Message is not valid JSON")
        }
        val warnings = extraction.invalidPaths.map { (fieldId, reason) -> "Field $fieldId: $reason" }
        return FetchResult.Success(extraction.values, warnings)
    }
}
