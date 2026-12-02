package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.testing.tokenRepositoryOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** WebSocket event mode with a fake client (T-54, T-55): messages written, fallback, stop (T-56). */
@OptIn(ExperimentalCoroutinesApi::class)
class WebSocketEventSessionTest {

    private val config = ApiWidgetConfig(
        id = "score",
        label = "Score",
        api = ApiConfig(url = "https://a/x", webSocketUrl = "wss://a/live"),
        fields = listOf(FieldConfig("home", "$.home", "Home")),
    )
    private val wakeLocks = CountingWakeLocks()
    private val stored = mutableListOf<String>()
    private val heldWhileStoring = mutableListOf<Boolean>()
    private val opened = mutableListOf<String>()
    private val notices = mutableListOf<String>()

    private val widget = MutableStateFlow<WidgetEntity?>(WidgetEntity("score", type = WidgetType.JSON, jsonConfigPath = "v1.json"))

    private fun session(
        opening: WidgetWebSocketClient.Opening,
        present: Boolean = true,
        loadConfig: ApiWidgetConfig? = config,
    ) = WebSocketEventSession(
        wakeLocks = wakeLocks,
        loadConfig = { loadConfig?.let { SessionConfig("v1.json", it) } },
        watchWidget = { widget },
        open = { opened += it.id; opening },
        store = { _, _, message ->
            heldWhileStoring += wakeLocks.anyHeld
            stored += message
            if (present) MessageWrite.STORED else MessageWrite.WIDGET_GONE
        },
    ).apply {
        warn = { _, _ -> }
        debug = {}
    }

    private fun loop(session: WebSocketEventSession, refreshed: MutableList<String>) =
        EventPollingLoop(wakeLocks, refresh = { refreshed += it }, webSocket = session::run).apply {
            warn = { _, _ -> }
            debug = {}
            notice = { notices += it }
        }

    @Test
    fun `each message is stored under a short wake lock, none held while waiting`() = runTest {
        val messages = Channel<String>(Channel.UNLIMITED)
        val session = session(WidgetWebSocketClient.Opening.Ready(messages.consumeAsFlow()))
        val job = launch { session.run("score") }
        runCurrent()
        assertFalse(wakeLocks.anyHeld)

        messages.send("""{ "home": 1 }""")
        messages.send("""{ "home": 2 }""")
        runCurrent()
        assertEquals(listOf("""{ "home": 1 }""", """{ "home": 2 }"""), stored)
        assertEquals(listOf(true, true), heldWhileStoring)
        assertFalse(wakeLocks.anyHeld)
        assertEquals(WebSocketEventSession.WRITE_TIMEOUT_MILLIS, wakeLocks.created.single().lastTimeout)
        job.cancel()
    }

    @Test
    fun `a refusal ends the session at once with its reason`() = runTest {
        val end = session(WidgetWebSocketClient.Opening.Refused("Missing token: KEY")).run("score")
        assertEquals(WebSocketEnd("refused: Missing token: KEY"), end)
        assertTrue(stored.isEmpty())
        assertTrue(wakeLocks.created.isEmpty())
    }

    @Test
    fun `a removed widget stops the socket without fallback`() = runTest {
        var closed = false
        val messages = flow {
            emit("""{ "home": 1 }""")
            awaitCancellation()
        }.onCompletion { closed = true }
        val end = session(WidgetWebSocketClient.Opening.Ready(messages), present = false).run("score")
        assertEquals(WebSocketEnd("widget removed", fallback = false), end)
        assertTrue(closed)
    }

    @Test
    fun `an ended message flow and a missing configuration give a fallback`() = runTest {
        assertEquals(
            WebSocketEnd("message stream ended"),
            session(WidgetWebSocketClient.Opening.Ready(flowOf("""{ "home": 3 }"""))).run("score"),
        )
        assertEquals(listOf("""{ "home": 3 }"""), stored)
        assertEquals(
            WebSocketEnd("configuration unavailable"),
            session(WidgetWebSocketClient.Opening.Refused("unused"), loadConfig = null).run("score"),
        )
        assertEquals(listOf("score"), opened)
    }

    @Test
    fun `the loop uses the socket and polls nothing while it runs`() = runTest {
        val refreshed = mutableListOf<String>()
        val messages = Channel<String>(Channel.UNLIMITED)
        val session = session(WidgetWebSocketClient.Opening.Ready(messages.consumeAsFlow()))
        val job = launch { loop(session, refreshed).run(listOf(WebSocketTarget("score", EventPollingTarget("score", 5)))) }
        messages.send("""{ "home": 1 }""")
        advanceTimeBy(60_000)
        assertEquals(1, stored.size)
        assertTrue(refreshed.isEmpty())
        assertFalse(wakeLocks.anyHeld)
        job.cancel()
    }

    @Test
    fun `a refused socket falls back to the coroutine loop`() = runTest {
        val refreshed = mutableListOf<String>()
        val session = session(WidgetWebSocketClient.Opening.Refused("WebSocket url must start with wss://"))
        val job = launch { loop(session, refreshed).run(listOf(WebSocketTarget("score", EventPollingTarget("score", 5)))) }
        runCurrent()
        advanceTimeBy(10_001)
        assertEquals(listOf("score", "score", "score"), refreshed)
        assertEquals(
            listOf("WebSocket of score ended (refused: WebSocket url must start with wss://), event polling every 5 s instead"),
            notices,
        )
        job.cancel()
        runCurrent()
        assertFalse(wakeLocks.anyHeld)
    }

    @Test
    fun `without event interval a refused socket leaves the widget to standby`() = runTest {
        val refreshed = mutableListOf<String>()
        val session = session(WidgetWebSocketClient.Opening.Refused("Missing token: KEY"))
        loop(session, refreshed).run(listOf(WebSocketTarget("score", fallback = null)))
        assertTrue(refreshed.isEmpty())
        assertEquals(listOf("WebSocket of score ended (refused: Missing token: KEY), standby polling only"), notices)
    }

    @Test
    fun `a failing message flow falls back, logging only the exception class`() = runTest {
        val refreshed = mutableListOf<String>()
        val failing = flow<String> { throw IllegalStateException("wss://a/live?key=secret") }
        val job = launch {
            loop(session(WidgetWebSocketClient.Opening.Ready(failing)), refreshed)
                .run(listOf(WebSocketTarget("score", EventPollingTarget("score", 5))))
        }
        runCurrent()
        assertEquals(listOf("score"), refreshed)
        assertEquals(listOf("WebSocket of score ended (error IllegalStateException), event polling every 5 s instead"), notices)
        assertFalse(notices.single().contains("secret"))
        job.cancel()
    }

    @Test
    fun `repeated failed connections end the session and fall back until the state ends`() = runTest {
        val refreshed = mutableListOf<String>()
        val failing = flow<String> { throw WidgetWebSocketClient.ConnectionsFailed(3) }
        val session = session(WidgetWebSocketClient.Opening.Ready(failing))
        assertEquals(WebSocketEnd("3 failed connections in a row"), session.run("score"))

        val job = launch { loop(session, refreshed).run(listOf(WebSocketTarget("score", EventPollingTarget("score", 5)))) }
        runCurrent()
        advanceTimeBy(10_001)
        assertEquals(listOf("score", "score", "score"), refreshed)
        assertEquals(listOf("WebSocket of score ended (3 failed connections in a row), event polling every 5 s instead"), notices)
        assertEquals(2, opened.size) // not reopened while the state lasts
        job.cancel()
    }

    /**
     * Session reading the widget row [widget] like Room does (its path gives the configuration),
     * each opening with its own channel, closings counted.
     */
    private inner class Replaceable {
        private val configs = mutableMapOf("v1.json" to config)
        val channels = mutableListOf<Channel<String>>()
        var closed = 0
        var writes: (SessionConfig) -> MessageWrite = { MessageWrite.STORED }
        val written = mutableListOf<Pair<String?, String>>()
        val session = WebSocketEventSession(
            wakeLocks = wakeLocks,
            loadConfig = { widget.value?.jsonConfigPath?.let { path -> SessionConfig(path, configs.getValue(path)) } },
            watchWidget = { widget },
            open = { c ->
                opened += c.id
                val channel = Channel<String>(Channel.UNLIMITED).also { channels += it }
                WidgetWebSocketClient.Opening.Ready(channel.consumeAsFlow().onCompletion { closed++ })
            },
            store = { _, s, message -> writes(s).also { if (it == MessageWrite.STORED) written += s.path to message } },
        ).apply {
            warn = { _, _ -> }
            debug = {}
        }

        fun replace(path: String, id: String) {
            configs[path] = config.copy(id = id)
            widget.value = WidgetEntity("score", type = WidgetType.JSON, jsonConfigPath = path)
        }
    }

    @Test
    fun `a configuration replaced by the editor reopens the socket with the new one`() = runTest {
        val r = Replaceable()
        val job = launch { r.session.run("score") }
        runCurrent()
        r.channels.last().send("""{ "home": 1 }""")
        runCurrent()

        r.replace("v2.json", "score-v2")
        runCurrent()
        assertEquals(listOf("score", "score-v2"), opened)
        assertEquals(1, r.closed)
        r.channels.last().send("""{ "home": 2 }""")
        runCurrent()
        assertEquals(listOf("v1.json" to """{ "home": 1 }""", "v2.json" to """{ "home": 2 }"""), r.written)
        job.cancel()
    }

    @Test
    fun `a write refused for a stale configuration reopens the socket`() = runTest {
        val r = Replaceable()
        // The editor's update lands between the message and its write: the watcher has not seen it yet.
        r.writes = { s ->
            if (s.path == "v1.json") MessageWrite.CONFIG_CHANGED.also { r.replace("v2.json", "score-v2") } else MessageWrite.STORED
        }
        val job = launch { r.session.run("score") }
        runCurrent()
        r.channels.last().send("""{ "home": 1 }""")
        runCurrent()
        assertEquals(listOf("score", "score-v2"), opened)
        assertEquals(1, r.closed)
        assertTrue(r.written.isEmpty())
        job.cancel()
    }

    @Test
    fun `a widget removed while the socket is silent ends the session without fallback`() = runTest {
        val r = Replaceable()
        var end: WebSocketEnd? = null
        launch { end = r.session.run("score") }
        runCurrent()
        widget.value = null
        runCurrent()
        assertEquals(WebSocketEnd("widget removed", fallback = false), end)
        assertEquals(1, r.closed)
    }

    @Test
    fun `the fallback reads the widget's current event interval when the socket ends`() = runTest {
        val refreshed = mutableListOf<Pair<String, Long>>()
        var current: EventPollingTarget? = EventPollingTarget("score", 7) // edited from 5 s after the state started
        val loop = EventPollingLoop(
            wakeLocks,
            webSocket = session(WidgetWebSocketClient.Opening.Refused("Missing token: KEY"))::run,
            fallbackOf = { current },
            refresh = { refreshed += it to testScheduler.currentTime },
        ).apply {
            warn = { _, _ -> }
            debug = {}
            notice = { notices += it }
        }
        val job = launch { loop.run(listOf(WebSocketTarget("score", EventPollingTarget("score", 5)))) }
        runCurrent()
        advanceTimeBy(14_001)
        assertEquals(listOf(0L, 7_000L, 14_000L), refreshed.map { it.second })
        assertEquals(listOf("WebSocket of score ended (refused: Missing token: KEY), event polling every 7 s instead"), notices)
        job.cancel()

        // Event polling removed by the editor: standby, although the state started with 5 s.
        notices.clear()
        current = null
        loop.run(listOf(WebSocketTarget("score", EventPollingTarget("score", 5))))
        assertEquals(listOf("WebSocket of score ended (refused: Missing token: KEY), standby polling only"), notices)
    }

    @Test
    fun `cancelling the loop closes the socket`() = runTest {
        var closed = false
        val messages = flow<String> { awaitCancellation() }.onCompletion { closed = true }
        val refreshed = mutableListOf<String>()
        val job = launch {
            loop(session(WidgetWebSocketClient.Opening.Ready(messages)), refreshed)
                .run(listOf(WebSocketTarget("score", EventPollingTarget("score", 5))))
        }
        runCurrent()
        assertFalse(closed)
        job.cancel()
        runCurrent()
        assertTrue(closed)
        assertTrue(refreshed.isEmpty())
        assertTrue(notices.isEmpty())
    }

    private fun example(name: String): ApiWidgetConfig {
        val file = File("../docs/exemples/$name").takeIf { it.exists() } ?: File("docs/exemples/$name")
        return JsonWidgetParser().parse(file.readText())
    }

    @Test
    fun `recipe R-32 examples take the expected paths`() {
        val client = WidgetWebSocketClient(okhttp3.OkHttpClient(), tokenRepositoryOf())
        val live = example("widget-exemple-websocket.json")
        assertEquals(WebSocketTarget("w", fallback = null), PollingDecision.eventTarget("w", true, live.api))
        assertTrue(client.endpoint(live) is WidgetWebSocketClient.Endpoint.Ready)
        val message = """{"e":"24hrMiniTicker","E":1796127201017,"s":"BTCUSDT","c":"61260.34000000"}"""
        assertEquals(
            mapOf("prix_ws" to "61260.34000000", "prix_http" to null, "horodatage" to "1796127201017"),
            (WebSocketMessageValues.of(message, live) as WidgetDataFetcher.FetchResult.Success).values,
        )

        val fallback = example("widget-exemple-websocket-repli.json")
        assertEquals(
            WebSocketTarget("w", fallback = EventPollingTarget("w", 30)),
            PollingDecision.eventTarget("w", true, fallback.api),
        )
        assertEquals(
            WidgetWebSocketClient.Endpoint.Refused("WebSocket url must start with wss://"),
            client.endpoint(fallback),
        )
    }
}
