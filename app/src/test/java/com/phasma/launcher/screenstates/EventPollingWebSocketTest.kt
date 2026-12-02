package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.testing.tokenRepositoryOf
import com.phasma.launcher.testing.unused
import com.phasma.launcher.widgets.ApiConfig
import com.phasma.launcher.widgets.ApiWidgetConfig
import com.phasma.launcher.widgets.CountingWakeLocks
import com.phasma.launcher.widgets.EventPollingLoop
import com.phasma.launcher.widgets.EventPollingTarget
import com.phasma.launcher.widgets.FieldConfig
import com.phasma.launcher.widgets.JsonWidgetParser
import com.phasma.launcher.widgets.PollingDecision
import com.phasma.launcher.widgets.SessionConfig
import com.phasma.launcher.widgets.TokenOriginMigration
import com.phasma.launcher.widgets.WebSocketEventSession
import com.phasma.launcher.widgets.WidgetConfigReader
import com.phasma.launcher.widgets.WidgetDataFetcher
import com.phasma.launcher.widgets.WidgetDataRefresher
import com.phasma.launcher.widgets.WidgetValuesCodec
import com.phasma.launcher.widgets.WidgetWebSocketClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Active Screen State → WebSocket → `widget_data` (T-54, T-55, T-56), with a fake client and the
 * real [WidgetDataRefresher] write path; the trigger evaluator reads `widget_data` through
 * [com.phasma.launcher.core.data.dao.WidgetDataDao.observeAll].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EventPollingWebSocketTest {

    private val active = MutableStateFlow<ScreenState?>(null)
    private val wakeLocks = CountingWakeLocks()
    private val dataDao = FakeWidgetDataDao()
    private val widgets = mutableListOf(WidgetEntity("score", type = WidgetType.JSON, jsonConfigPath = "score.json"))

    private val widgetDao = object : WidgetDao by unused() {
        override suspend fun getById(id: String): WidgetEntity? = widgets.firstOrNull { it.widgetId == id }
        override suspend fun upsertData(data: WidgetDataEntity) = dataDao.upsert(data)
        override suspend fun upsertDataIfPresent(data: WidgetDataEntity): Boolean {
            if (getById(data.widgetId) == null) return false
            upsertData(data)
            return true
        }
        override suspend fun upsertDataIfConfig(data: WidgetDataEntity, configPath: String?): Boolean {
            if (getById(data.widgetId)?.jsonConfigPath != configPath) return false
            upsertData(data)
            return true
        }
    }

    private val tokens = tokenRepositoryOf()
    private val reader = WidgetConfigReader { error("not read: the session gets its configuration") }
    private val refresher = WidgetDataRefresher(
        widgetDao, dataDao, JsonWidgetParser(), WidgetDataFetcher(OkHttpClient(), tokens), reader,
        TokenOriginMigration(widgetDao, JsonWidgetParser(), reader, tokens),
    )

    private fun config(eventIntervalSec: Int?) = ApiWidgetConfig(
        id = "score",
        label = "Score",
        api = ApiConfig(url = "https://a/x", eventIntervalSec = eventIntervalSec, webSocketUrl = "wss://a/live"),
        fields = listOf(FieldConfig("home", "$.home", "Home")),
    )

    /** Fake client: one channel of messages per opening, [closed] counts the collectors cancelled. */
    private var refusal: String? = null
    private var channel = Channel<String>(Channel.UNLIMITED)
    private var opens = 0
    private var closed = 0
    private val refreshed = mutableListOf<String>()
    private var now = 1_000L

    private fun TestScope.follow(config: ApiWidgetConfig) = launch {
        val session = WebSocketEventSession(
            wakeLocks = wakeLocks,
            loadConfig = { SessionConfig("score.json", config) },
            watchWidget = { id -> flowOf(widgets.firstOrNull { it.widgetId == id }) },
            open = {
                opens++
                refusal?.let { WidgetWebSocketClient.Opening.Refused(it) }
                    ?: WidgetWebSocketClient.Opening.Ready(channel.receiveAsFlow().onCompletion { closed++ })
            },
            store = { id, c, message -> refresher.applyMessage(id, c, message, now) },
        ).apply {
            warn = { _, _ -> }
            debug = {}
        }
        val loop = EventPollingLoop(wakeLocks, refresh = { refreshed += it }, webSocket = session::run).apply {
            warn = { _, _ -> }
            debug = {}
            notice = {}
        }
        EventPollingFollower(
            activeState = active,
            resolveTargets = { state -> state.widgetIds.mapNotNull { PollingDecision.eventTarget(it, true, config.api) } },
            loop = loop,
        ).apply { warn = { _, _ -> } }.follow()
    }.also { runCurrent() }

    private val match = ScreenState(id = "match", name = "Match", widgetIds = listOf("score"))

    @Test
    fun `messages of the active state land in widget_data and the socket closes when it ends`() = runTest {
        val job = follow(config(eventIntervalSec = 5))
        active.value = match
        runCurrent()
        assertEquals(1, opens)

        channel.send("""{ "home": 2 }""")
        runCurrent()
        val row = dataDao.observeAll().first().single()
        assertEquals("2", WidgetValuesCodec.decode(row.valuesJson)["home"])
        assertEquals(1_000L, row.fetchedAt)
        assertEquals(1_000L, row.lastAttemptAt)
        assertFalse(wakeLocks.anyHeld)
        assertTrue(refreshed.isEmpty()) // no polling while the socket runs

        active.value = null // state suspended or ended (T-56)
        runCurrent()
        assertEquals(1, closed)
        now = 2_000L
        channel.send("""{ "home": 3 }""")
        advanceTimeBy(60_000)
        assertEquals("2", WidgetValuesCodec.decode(dataDao.rows.value.getValue("score").valuesJson)["home"])
        assertTrue(refreshed.isEmpty())
        job.cancel()
    }

    @Test
    fun `a refused socket polls every eventIntervalSec until the state ends`() = runTest {
        refusal = "Token not allowed for https://a: KEY"
        val job = follow(config(eventIntervalSec = 5))
        active.value = match
        runCurrent()
        advanceTimeBy(5_001)
        assertEquals(listOf("score", "score"), refreshed)
        assertTrue(wakeLocks.anyHeld)

        active.value = null
        runCurrent()
        assertFalse(wakeLocks.anyHeld)
        advanceTimeBy(60_000)
        assertEquals(2, refreshed.size)
        job.cancel()
    }

    @Test
    fun `a refused socket without eventIntervalSec stays on standby, and reopens at the next activation`() = runTest {
        refusal = "WebSocket url must start with wss://"
        val job = follow(config(eventIntervalSec = null))
        active.value = match
        advanceTimeBy(60_000)
        assertTrue(refreshed.isEmpty())
        assertTrue(dataDao.rows.value.isEmpty())

        refusal = null
        active.value = null
        runCurrent()
        active.value = match
        runCurrent()
        channel.send("""{ "home": 1 }""")
        runCurrent()
        assertEquals(2, opens)
        assertEquals("1", WidgetValuesCodec.decode(dataDao.rows.value.getValue("score").valuesJson)["home"])
        job.cancel()
    }

    @Test
    fun `an event target without websocket still uses the coroutine loop`() {
        assertEquals(
            EventPollingTarget("score", 5),
            PollingDecision.eventTarget("score", true, config(5).api.copy(webSocketUrl = null)),
        )
    }
}
