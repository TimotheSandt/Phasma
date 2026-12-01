package com.phasma.launcher.widgets

import com.phasma.launcher.testing.tokenRepositoryOf
import com.phasma.launcher.widgets.WidgetDataFetcher.FetchResult
import com.phasma.launcher.widgets.WidgetWebSocketClient.Endpoint
import com.phasma.launcher.widgets.WidgetWebSocketClient.Opening
import com.phasma.launcher.widgets.WidgetWebSocketClient.Policy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random

class WidgetWebSocketClientTest {

    private val server = MockWebServer()
    private val client = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build()
    private val tokens = tokenRepositoryOf(mapOf("WS_TOKEN" to "secret-ws"))
    private val logs: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** MockWebServer has no TLS here: the tests that connect allow `ws://` explicitly. */
    private fun socketClient(policy: Policy = Policy(allowCleartext = true, initialBackoffMs = 10, maxBackoffMs = 50)) =
        WidgetWebSocketClient(client, tokens, policy) { logs.add(it) }

    @Before
    fun setUp() {
        server.start()
        tokens.setAllowedOrigins("WS_TOKEN", setOf(TokenOrigins.of(server.url("/"))))
    }

    @After
    fun tearDown() = server.shutdown()

    private fun wsUrl(path: String) = "ws://${server.hostName}:${server.port}$path"

    private fun config(
        webSocketUrl: String? = wsUrl("/live?key={{WS_TOKEN}}"),
        headers: Map<String, String> = mapOf("Authorization" to "Bearer {{WS_TOKEN}}"),
    ) = ApiWidgetConfig(
        id = "widget_live",
        label = "Live",
        api = ApiConfig(url = server.url("/poll").toString(), headers = headers, webSocketUrl = webSocketUrl),
        fields = listOf(FieldConfig(id = "lap", jsonPath = "$.lap", label = "Lap")),
    )

    /** Server side of one connection: sends [messages] on open, then closes normally if [closeAfter]. */
    private fun upgrade(
        vararg messages: String,
        closeAfter: Boolean = false,
        closing: CompletableFuture<Int>? = null,
    ) = MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            messages.forEach { webSocket.send(it) }
            if (closeAfter) webSocket.close(1000, "bye")
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            closing?.complete(code)
            webSocket.close(1000, null)
        }
    })

    private suspend fun ready(socket: WidgetWebSocketClient, config: ApiWidgetConfig = config()) =
        socket.open(config) as? Opening.Ready ?: error("refused: ${socket.open(config)}")

    @Test
    fun `receives JSON messages with tokens resolved in the url and headers`() = runBlocking {
        server.enqueue(upgrade("""{"lap":1}""", """{"lap":2}"""))

        val received = withTimeout(5_000) { ready(socketClient()).messages.take(2).toList() }

        assertEquals(listOf("""{"lap":1}""", """{"lap":2}"""), received)
        val handshake = server.takeRequest()
        assertEquals("/live?key=secret-ws", handshake.path)
        assertEquals("Bearer secret-ws", handshake.getHeader("Authorization"))
    }

    @Test
    fun `reconnects after the server closes the connection`() = runBlocking {
        server.enqueue(upgrade("""{"lap":1}""", closeAfter = true))
        server.enqueue(upgrade("""{"lap":2}"""))

        val received = withTimeout(5_000) { ready(socketClient()).messages.take(2).toList() }

        assertEquals(listOf("""{"lap":1}""", """{"lap":2}"""), received)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `reconnects after a refused handshake`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(upgrade("""{"lap":3}"""))

        val first = withTimeout(5_000) { ready(socketClient()).messages.first() }

        assertEquals("""{"lap":3}""", first)
        assertTrue(logs.toString(), logs.any { it.contains("handshake refused (HTTP 503)") })
    }

    @Test
    fun `an open socket closes when its token is unbound`() = runBlocking {
        val unbound = CountDownLatch(1)
        val closing = CompletableFuture<Int>()
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"lap":1}""")
                // Keeps sending on the same connection once the token is unbound.
                thread {
                    unbound.await(5, TimeUnit.SECONDS)
                    webSocket.send("""{"lap":2}""")
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                closing.complete(code)
                webSocket.close(1000, null)
            }
        }))
        val messages = ready(socketClient()).messages

        val received = withTimeoutOrNull(3_000) {
            messages.onEach {
                tokens.setAllowedOrigins("WS_TOKEN", emptySet())
                unbound.countDown()
            }.toList()
        }

        assertEquals(listOf("""{"lap":1}"""), received)
        assertEquals(1000, closing.get(5, TimeUnit.SECONDS))
        assertEquals(1, server.requestCount)
        assertTrue(logs.toString(), logs.any { it.contains("stopped: Token not allowed") })
    }

    @Test
    fun `gives up after 3 failed connections in a row`() = runBlocking {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(503)) }
        server.enqueue(upgrade("""{"lap":9}"""))

        val error = withTimeout(5_000) { runCatching { ready(socketClient()).messages.toList() }.exceptionOrNull() }

        assertTrue(error.toString(), error is WidgetWebSocketClient.ConnectionsFailed)
        assertEquals(3, (error as WidgetWebSocketClient.ConnectionsFailed).failures)
        assertEquals(3, server.requestCount)
        assertFalse(error.message.orEmpty().contains("secret-ws"))
    }

    @Test
    fun `an opened connection resets the failure count`() = runBlocking {
        repeat(2) { server.enqueue(MockResponse().setResponseCode(503)) }
        server.enqueue(upgrade("""{"lap":1}""", closeAfter = true))
        repeat(2) { server.enqueue(MockResponse().setResponseCode(503)) }
        server.enqueue(upgrade("""{"lap":2}"""))

        val received = withTimeout(5_000) { ready(socketClient()).messages.take(2).toList() }

        assertEquals(listOf("""{"lap":1}""", """{"lap":2}"""), received)
        assertEquals(6, server.requestCount)
    }

    @Test
    fun `closes the socket when the collector stops`() = runBlocking {
        val closing = CompletableFuture<Int>()
        server.enqueue(upgrade("""{"lap":1}""", closing = closing))

        withTimeout(5_000) { ready(socketClient()).messages.first() }

        assertEquals(1000, closing.get(5, TimeUnit.SECONDS))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `non JSON and binary messages are ignored and logged`() = runBlocking {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("not json")
                webSocket.send(okio.ByteString.of(1, 2, 3))
                webSocket.send("""{"lap":4}""")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }
        }))

        val first = withTimeout(5_000) { ready(socketClient()).messages.first() }

        assertEquals("""{"lap":4}""", first)
        assertTrue(logs.toString(), logs.any { it.contains("non-JSON message ignored") })
        assertTrue(logs.toString(), logs.any { it.contains("binary message ignored") })
    }

    @Test
    fun `a message too large closes the connection and is dropped`() = runBlocking {
        val closing = CompletableFuture<Int>()
        val big = """{"lap":"${"x".repeat(200)}"}"""
        server.enqueue(upgrade(big, closing = closing))
        server.enqueue(upgrade("""{"lap":5}"""))
        val socket = socketClient(Policy(allowCleartext = true, initialBackoffMs = 10, maxBackoffMs = 50, maxMessageBytes = 100))

        val first = withTimeout(5_000) { ready(socket).messages.first() }

        assertEquals("""{"lap":5}""", first)
        assertEquals(1009, closing.get(5, TimeUnit.SECONDS))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `stops when the token is unbound before a reconnection`() = runBlocking {
        val unbound = CountDownLatch(1)
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"lap":1}""")
                // Close only once the token is unbound: no reconnection can start before.
                thread {
                    unbound.await(5, TimeUnit.SECONDS)
                    webSocket.close(1000, "bye")
                }
            }
        }))
        val messages = ready(socketClient()).messages

        // The flow ends by itself only through the refusal checked before reconnecting.
        val received = withTimeout(5_000) {
            messages.onEach {
                tokens.setAllowedOrigins("WS_TOKEN", emptySet())
                unbound.countDown()
            }.toList()
        }

        assertEquals(listOf("""{"lap":1}"""), received)
        assertEquals(1, server.requestCount)
        assertTrue(logs.toString(), logs.any { it.contains("stopped: Token not allowed") })
    }

    @Test
    fun `a silent connection is detected by ping and reconnected`() = runBlocking {
        // Raw server: completes the handshake, then never answers (no pong, no close), like a lost network.
        val silent = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val sockets = Collections.synchronizedList(mutableListOf<Socket>())
        val accepted = CountDownLatch(2)
        thread(isDaemon = true) {
            while (!silent.isClosed) {
                val socket = try { silent.accept() } catch (e: IOException) { break }
                sockets.add(socket)
                val reader = socket.getInputStream().bufferedReader()
                val key = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }
                    .first { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }.substringAfter(':').trim()
                val accept = (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encodeUtf8().sha1().base64()
                socket.getOutputStream().write(
                    ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                        "Sec-WebSocket-Accept: $accept\r\n\r\n").toByteArray(),
                )
                accepted.countDown()
            }
        }
        try {
            tokens.setAllowedOrigins("WS_TOKEN", setOf("http://${silent.inetAddress.hostAddress}:${silent.localPort}"))
            val socket = socketClient(Policy(allowCleartext = true, initialBackoffMs = 10, maxBackoffMs = 50, pingIntervalMs = 200))
            val url = "ws://${silent.inetAddress.hostAddress}:${silent.localPort}/live?key={{WS_TOKEN}}"

            val received = withTimeoutOrNull(3_000) { ready(socket, config(webSocketUrl = url)).messages.first() }

            assertNull(received)
            assertTrue("no reconnection after a silent connection", accepted.await(0, TimeUnit.SECONDS))
            assertTrue(logs.toString(), logs.any { it.contains("network error: SocketTimeoutException") })
        } finally {
            silent.close()
            sockets.forEach { it.close() }
        }
    }

    @Test
    fun `a token bound to another origin is refused before any connection`() = runBlocking {
        tokens.setAllowedOrigins("WS_TOKEN", setOf("https://api.example.com:443"))

        val opening = socketClient().open(config())

        assertTrue(opening is Opening.Refused)
        val message = (opening as Opening.Refused).message
        assertTrue(message, message.startsWith("Token not allowed for"))
        assertFalse(message.contains("secret-ws"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `redirects are not followed so token headers never leave the origin`() = runBlocking {
        val other = MockWebServer().apply { start() }
        try {
            other.enqueue(upgrade("""{"lap":"stolen"}"""))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/steal").toString()))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/steal").toString()))

            val received = withTimeoutOrNull(500) {
                // Gives up after 3 failed handshakes (Q-28): no message either way.
                runCatching { ready(socketClient(), config(headers = mapOf("X-Api-Key" to "{{WS_TOKEN}}"))).messages.first() }
                    .getOrNull()
            }

            assertNull(received)
            assertEquals(0, other.requestCount)
            assertTrue(logs.toString(), logs.any { it.contains("handshake refused (HTTP 302)") })
        } finally {
            other.shutdown()
        }
    }

    // Checks without network: the app policy (no cleartext).

    private val appClient = WidgetWebSocketClient(client, tokens, Policy()) { logs.add(it) }

    private fun refusal(url: String): String =
        (appClient.endpoint(config(webSocketUrl = url)) as? Endpoint.Refused)?.message ?: error("not refused: $url")

    @Test
    fun `tokens are bound to the wss origin taken as https`() {
        tokens.setAllowedOrigins("WS_TOKEN", setOf("https://api.example.com:443"))

        val endpoint = appClient.endpoint(config(webSocketUrl = "wss://api.example.com/live?key={{WS_TOKEN}}"))

        assertTrue(endpoint.toString(), endpoint is Endpoint.Ready)
        val request = (endpoint as Endpoint.Ready).request
        assertEquals("https://api.example.com/live?key=secret-ws", request.url.toString())
        assertEquals("Bearer secret-ws", request.header("Authorization"))
    }

    @Test
    fun `ws scheme is refused by the app policy`() {
        tokens.setAllowedOrigins("WS_TOKEN", setOf("http://api.example.com:80"))

        assertEquals("WebSocket url must start with wss://", refusal("ws://api.example.com/live?key={{WS_TOKEN}}"))
        assertEquals("WebSocket url must start with wss://", refusal("https://api.example.com/live"))
    }

    @Test
    fun `userinfo and placeholders in the origin are refused`() {
        // refusal() fails the test if the endpoint is not refused.
        tokens.setAllowedOrigins("WS_TOKEN", setOf("https://api.example.com:443"))

        refusal("wss://user@api.example.com/live")
        refusal("wss://{{WS_TOKEN}}@api.example.com/live")
        refusal("wss://api.example.com%40evil.example/live")
        assertEquals("A token cannot be part of the WebSocket scheme, host or port", refusal("wss://{{WS_TOKEN}}.example.com/live"))
        assertEquals("No webSocketUrl", (appClient.endpoint(config(webSocketUrl = null)) as Endpoint.Refused).message)
    }

    @Test
    fun `missing token is refused`() {
        val message = refusal("wss://api.example.com/live?key={{OTHER}}")

        assertEquals("Missing token: OTHER", message)
    }

    @Test
    fun `backoff doubles and is capped`() {
        val delays = (0..8).map { WidgetWebSocketClient.backoffMs(it, 1_000, 60_000) }

        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L, 60_000L), delays)
        assertEquals(60_000L, WidgetWebSocketClient.backoffMs(Int.MAX_VALUE, 1_000, 60_000))
    }

    @Test
    fun `jitter keeps between half and all of the delay`() {
        val random = Random(42)
        val delays = (1..1_000).map { WidgetWebSocketClient.withJitter(8_000, random) }

        assertTrue(delays.all { it in 4_000L..8_000L })
        assertTrue("jitter spreads the delays", delays.toSet().size > 100)
        assertEquals(0L, WidgetWebSocketClient.withJitter(0, random))
    }

    @Test
    fun `message values use the polling json paths`() {
        val config = config().copy(
            fields = listOf(
                FieldConfig(id = "lap", jsonPath = "$.session.lap", label = "Lap"),
                FieldConfig(id = "bad", jsonPath = "session", label = "Bad"),
            ),
        )

        val result = WebSocketMessageValues.of("""{"session":{"lap":12}}""", config)

        assertTrue(result is FetchResult.Success)
        result as FetchResult.Success
        assertEquals(mapOf("lap" to "12", "bad" to null), result.values)
        assertEquals(1, result.warnings.size)
        assertEquals(FetchResult.Failure("Message is not valid JSON"), WebSocketMessageValues.of("nope", config))
    }
}
