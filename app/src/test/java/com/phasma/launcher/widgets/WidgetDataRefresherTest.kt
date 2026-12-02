package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.dao.WidgetDataDao
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.testing.tokenRepositoryOf
import com.phasma.launcher.testing.unused
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class WidgetDataRefresherTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val widgets: MutableList<WidgetEntity> = java.util.Collections.synchronizedList(mutableListOf())
    private val dataDao = FakeWidgetDataDao()

    private val widgetDao = object : WidgetDao by unused() {
        override suspend fun getJsonWidgets(): List<WidgetEntity> = widgets.filter { it.type == WidgetType.JSON }
        override suspend fun getById(id: String): WidgetEntity? = widgets.firstOrNull { it.widgetId == id }
        override suspend fun upsertData(data: WidgetDataEntity) = dataDao.upsert(data)
        // Same body as the Room default method (the delegate would not run it).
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

    private lateinit var refresher: WidgetDataRefresher
    private val tokens = tokenRepositoryOf()

    @Before
    fun setUp() {
        server.start()
        val fetcher = WidgetDataFetcher(OkHttpClient(), tokens)
        val reader = FileWidgetConfigReader(tmp.root)
        val migration = TokenOriginMigration(widgetDao, JsonWidgetParser(), reader, tokens)
        refresher = WidgetDataRefresher(widgetDao, dataDao, JsonWidgetParser(), fetcher, reader, migration)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun writeConfig(name: String, path: String): String {
        File(tmp.root, name).writeText(
            """
            { "id": "$name", "label": "L", "api": { "url": "${server.url(path)}" },
              "fields": [ { "id": "status", "jsonPath": "${'$'}.status", "label": "S" } ] }
            """.trimIndent(),
        )
        return name
    }

    @Test
    fun `stores values for each json widget and ignores other types`() = runBlocking {
        widgets += WidgetEntity("w1", type = WidgetType.JSON, jsonConfigPath = writeConfig("w1.json", "/a"))
        widgets += WidgetEntity("sys", type = WidgetType.SYSTEM)
        server.enqueue(MockResponse().setBody("""{ "status": "active" }"""))

        val summary = refresher.refreshAll(now = 1_000L)

        assertEquals(WidgetDataRefresher.Summary(succeeded = 1, failed = 0), summary)
        val stored = dataDao.rows.getValue("w1")
        assertEquals(mapOf("status" to "active"), WidgetValuesCodec.decode(stored.valuesJson))
        assertEquals(1_000L, stored.fetchedAt)
        assertEquals(1_000L, stored.lastAttemptAt)
        assertNull(stored.lastError)
        assertEquals(setOf("w1"), dataDao.rows.keys)
    }

    @Test
    fun `a token saved before origin binding keeps working for the widget that uses it`() = runBlocking {
        tokens.setToken("OLD_KEY", "old-secret") // stored by v0.3, no bound origin
        File(tmp.root, "w1.json").writeText(
            """
            { "id": "w1", "label": "L", "api": { "url": "${server.url("/a")}", "headers": { "X-Key": "{{OLD_KEY}}" } },
              "fields": [ { "id": "status", "jsonPath": "${'$'}.status", "label": "S" } ] }
            """.trimIndent(),
        )
        widgets += WidgetEntity("w1", type = WidgetType.JSON, jsonConfigPath = "w1.json")
        server.enqueue(MockResponse().setBody("""{ "status": "ok" }"""))

        assertEquals(WidgetDataRefresher.Summary(succeeded = 1, failed = 0), refresher.refreshAll(now = 1L))
        assertEquals("old-secret", server.takeRequest().getHeader("X-Key"))
        assertEquals(setOf(TokenOrigins.of(server.url("/"))), tokens.allowedOrigins("OLD_KEY"))
    }

    @Test
    fun `a widget removed during its fetch leaves no widget_data row`() = runBlocking {
        val widget = WidgetEntity("w1", type = WidgetType.JSON, jsonConfigPath = writeConfig("w1.json", "/a"))
        widgets += widget
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                // JsonWidgetRepository.remove runs while the request is in flight.
                widgets.remove(widget)
                dataDao.rows.keys.forEach { runBlocking { dataDao.delete(it) } }
                return MockResponse().setBody("""{ "status": "late" }""")
            }
        }

        refresher.refreshAll(now = 1_000L)

        assertEquals(emptySet<String>(), dataDao.rows.keys)
    }

    @Test
    fun `periodic round skips widgets refreshed less than 15 min ago and keeps a missing file error`() = runBlocking {
        val minute = 60_000L
        widgets += WidgetEntity("recent", type = WidgetType.JSON, jsonConfigPath = writeConfig("recent.json", "/a"))
        widgets += WidgetEntity("old", type = WidgetType.JSON, jsonConfigPath = writeConfig("old.json", "/b"))
        widgets += WidgetEntity("nofile", type = WidgetType.JSON)
        dataDao.upsert(WidgetDataEntity("recent", lastAttemptAt = 100 * minute))
        dataDao.upsert(WidgetDataEntity("old", lastAttemptAt = 80 * minute))
        server.enqueue(MockResponse().setBody("""{ "status": "fresh" }"""))

        val summary = refresher.refreshDue(now = 105 * minute)

        assertEquals(WidgetDataRefresher.Summary(succeeded = 1, failed = 1, skipped = 1), summary)
        assertEquals(1, server.requestCount)
        assertEquals("/b", server.takeRequest(1, TimeUnit.SECONDS)?.path)
        assertEquals(100 * minute, dataDao.rows.getValue("recent").lastAttemptAt)
        assertEquals(105 * minute, dataDao.rows.getValue("old").fetchedAt)
        assertEquals("No configuration file", dataDao.rows.getValue("nofile").lastError)
    }

    @Test
    fun `immediate round refreshes every widget, due or not`() = runBlocking {
        widgets += WidgetEntity("recent", type = WidgetType.JSON, jsonConfigPath = writeConfig("recent.json", "/a"))
        dataDao.upsert(WidgetDataEntity("recent", lastAttemptAt = 1_000L))
        server.enqueue(MockResponse().setBody("""{ "status": "fresh" }"""))

        val summary = refresher.refreshAll(now = 2_000L)

        assertEquals(WidgetDataRefresher.Summary(succeeded = 1, failed = 0), summary)
        assertEquals(2_000L, dataDao.rows.getValue("recent").fetchedAt)
    }

    @Test
    fun `failure keeps previous values and records the error`() = runBlocking {
        widgets += WidgetEntity("w1", type = WidgetType.JSON, jsonConfigPath = writeConfig("w1.json", "/a"))
        server.enqueue(MockResponse().setBody("""{ "status": "active" }"""))
        server.enqueue(MockResponse().setResponseCode(503))

        refresher.refreshAll(now = 1_000L)
        refresher.refreshAll(now = 2_000L)

        val stored = dataDao.rows.getValue("w1")
        assertEquals(mapOf("status" to "active"), WidgetValuesCodec.decode(stored.valuesJson))
        assertEquals(1_000L, stored.fetchedAt)
        assertEquals(2_000L, stored.lastAttemptAt)
        assertEquals("HTTP 503", stored.lastError)
    }

    @Test
    fun `a slow failing round cannot overwrite the values of a concurrent successful one`() = runBlocking {
        widgets += WidgetEntity("w1", type = WidgetType.JSON, jsonConfigPath = writeConfig("w1.json", "/a"))
        // First request (periodic round): slow, then fails. Second (immediate round): succeeds at once.
        server.enqueue(MockResponse().setResponseCode(503).setHeadersDelay(500, TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setBody("""{ "status": "active" }"""))

        val slow = launch(Dispatchers.Default) { refresher.refreshAll(now = 1_000L) }
        server.takeRequest(5, TimeUnit.SECONDS) // the slow round has read the row and is waiting
        val fast = launch(Dispatchers.Default) { refresher.refreshAll(now = 2_000L) }
        slow.join()
        fast.join()

        val stored = dataDao.rows.getValue("w1")
        assertEquals(mapOf("status" to "active"), WidgetValuesCodec.decode(stored.valuesJson))
        assertEquals(2_000L, stored.fetchedAt)
    }

    @Test
    fun `broken widgets do not stop the others`() = runBlocking {
        File(tmp.root, "broken.json").writeText("{ not json")
        widgets += WidgetEntity("noPath", type = WidgetType.JSON, jsonConfigPath = null)
        widgets += WidgetEntity("missingFile", type = WidgetType.JSON, jsonConfigPath = "absent.json")
        widgets += WidgetEntity("broken", type = WidgetType.JSON, jsonConfigPath = "broken.json")
        widgets += WidgetEntity("ok", type = WidgetType.JSON, jsonConfigPath = writeConfig("ok.json", "/ok"))
        server.enqueue(MockResponse().setBody("""{ "status": "fine" }"""))

        val summary = refresher.refreshAll(now = 5L)

        assertEquals(WidgetDataRefresher.Summary(succeeded = 1, failed = 3), summary)
        assertEquals("No configuration file", dataDao.rows.getValue("noPath").lastError)
        assertEquals(true, dataDao.rows.getValue("missingFile").lastError?.startsWith("FileNotFoundException"))
        assertEquals(true, dataDao.rows.getValue("broken").lastError?.startsWith("IllegalArgumentException"))
        assertNull(dataDao.rows.getValue("broken").fetchedAt)
        assertEquals(mapOf("status" to "fine"), WidgetValuesCodec.decode(dataDao.rows.getValue("ok").valuesJson))
    }

    private val socketConfig = ApiWidgetConfig(
        id = "w1",
        label = "L",
        api = ApiConfig(url = "https://a/x", webSocketUrl = "wss://a/live"),
        fields = listOf(FieldConfig("status", "$.status", "S"), FieldConfig("score", "$.score[", "Score")),
    )

    @Test
    fun `a websocket message is stored like a polling round`() = runBlocking {
        widgets += WidgetEntity("w1", type = WidgetType.JSON, jsonConfigPath = "w1.json")

        assertEquals(MessageWrite.STORED, refresher.applyMessage("w1", SessionConfig("w1.json", socketConfig), """{ "status": "live" }""", now = 7_000L))

        val stored = dataDao.rows.getValue("w1")
        assertEquals(mapOf("status" to "live"), WidgetValuesCodec.decode(stored.valuesJson).filterValues { it != null })
        assertEquals(7_000L, stored.fetchedAt)
        assertEquals(7_000L, stored.lastAttemptAt)
        assertEquals(true, stored.lastError?.startsWith("Field score:")) // same warnings as polling
    }

    @Test
    fun `an invalid websocket message keeps the previous values with its error`() = runBlocking {
        widgets += WidgetEntity("w1", type = WidgetType.JSON, jsonConfigPath = "w1.json")
        refresher.applyMessage("w1", SessionConfig("w1.json", socketConfig), """{ "status": "live" }""", now = 1L)

        assertEquals(MessageWrite.STORED, refresher.applyMessage("w1", SessionConfig("w1.json", socketConfig), "not json", now = 2L))

        val stored = dataDao.rows.getValue("w1")
        assertEquals("live", WidgetValuesCodec.decode(stored.valuesJson)["status"])
        assertEquals(1L, stored.fetchedAt)
        assertEquals(2L, stored.lastAttemptAt)
        assertEquals("Message is not valid JSON", stored.lastError)
    }

    @Test
    fun `a websocket message read with a replaced configuration writes nothing`() = runBlocking {
        widgets += WidgetEntity("w1", type = WidgetType.JSON, jsonConfigPath = "w1-new.json") // saved by the editor

        assertEquals(
            MessageWrite.CONFIG_CHANGED,
            refresher.applyMessage("w1", SessionConfig("w1.json", socketConfig), """{ "status": "old" }""", now = 1L),
        )
        assertEquals(emptySet<String>(), dataDao.rows.keys)
    }

    @Test
    fun `a websocket message of a removed widget writes nothing`() = runBlocking {
        assertEquals(MessageWrite.WIDGET_GONE, refresher.applyMessage("gone", SessionConfig("w1.json", socketConfig), """{ "status": "late" }""", now = 1L))
        assertEquals(emptySet<String>(), dataDao.rows.keys)
    }

    @Test
    fun `absolute config paths are read as is`() {
        val file = File(tmp.newFolder("elsewhere"), "w.json").apply { writeText("abc") }
        assertEquals("abc", FileWidgetConfigReader(File("/nonexistent")).read(file.absolutePath))
    }

    private class FakeWidgetDataDao : WidgetDataDao {
        private val state = MutableStateFlow<Map<String, WidgetDataEntity>>(emptyMap())
        val rows: Map<String, WidgetDataEntity> get() = state.value

        override fun observe(widgetId: String): Flow<WidgetDataEntity?> = state.map { it[widgetId] }
        override fun observeAll(): Flow<List<WidgetDataEntity>> = state.map { it.values.toList() }
        override suspend fun get(widgetId: String): WidgetDataEntity? = state.value[widgetId]
        override suspend fun upsert(data: WidgetDataEntity) {
            state.value = state.value + (data.widgetId to data)
        }
        override suspend fun delete(widgetId: String) {
            state.value = state.value - widgetId
        }
    }
}
