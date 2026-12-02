package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.core.security.AesGcmSecretCipher
import com.phasma.launcher.core.security.PreferencesSecretStore
import com.phasma.launcher.testing.DiskFailingSharedPreferences
import com.phasma.launcher.testing.noLegacyMigration
import com.phasma.launcher.testing.tokenRepositoryOf
import javax.crypto.KeyGenerator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.yield
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

class JsonWidgetImporterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private class FakeWidgetDao(
        private val failInsert: Boolean = false,
        private val hangInsert: Boolean = false,
        private val cancelAfterCommit: Boolean = false,
        private val yieldOnRead: Boolean = false,
        private val failGetById: Boolean = false,
        private val failUpdate: Boolean = false,
    ) : WidgetDao {
        val inserted = mutableListOf<WidgetEntity>()
        val insertStarted = CompletableDeferred<Unit>()
        override fun getWidgetsForPage(pageId: String): Flow<List<WidgetEntity>> = flow {
            val snapshot = inserted.filter { it.pageId == pageId }
            if (yieldOnRead) yield() // lets a concurrent import read the same state
            emit(snapshot)
        }
        override fun observeById(id: String): Flow<WidgetEntity?> = error("unused")
        override suspend fun getById(id: String): WidgetEntity? {
            if (failGetById) throw IllegalStateException("db unreadable")
            return inserted.firstOrNull { it.widgetId == id }
        }
        override suspend fun getJsonWidgets() = inserted.filter { it.type == WidgetType.JSON }
        override fun observeJsonWidgets(): Flow<List<WidgetEntity>> = error("unused")

        override suspend fun getOfficialWidgets() = inserted.filter { it.type == WidgetType.OFFICIAL }
        override suspend fun insert(widget: WidgetEntity) {
            if (failInsert) throw IllegalStateException("db down")
            if (hangInsert) {
                insertStarted.complete(Unit)
                awaitCancellation()
            }
            inserted += widget
            // Room commits, then the caller's cancellation surfaces when resuming.
            if (cancelAfterCommit) throw kotlinx.coroutines.CancellationException("cancelled after commit")
        }
        override suspend fun update(widget: WidgetEntity) {
            if (failUpdate) throw IllegalStateException("db down")
            inserted.replaceAll { if (it.widgetId == widget.widgetId) widget else it }
        }
        override suspend fun delete(widget: WidgetEntity) = Unit
        override suspend fun deleteAllForPage(pageId: String) = Unit
        override suspend fun deleteDataOf(widgetId: String) = Unit
        override suspend fun upsertData(data: com.phasma.launcher.core.data.entity.WidgetDataEntity) = Unit
    }

    private val tokens = tokenRepositoryOf()
    private val dao = FakeWidgetDao()

    private fun importerFor(
        dao: WidgetDao = this.dao,
        tokens: TokenRepository = this.tokens,
    ) = JsonWidgetImporter(
        JsonWidgetParser(), tokens, dao, WidgetPlacementLock(),
        TokenOriginMigration(dao, JsonWidgetParser(), FileWidgetConfigReader(tmp.root), tokens),
        WidgetPageBounds { 3 },
        PageApps { emptyList() },
    )

    private val importer by lazy { importerFor() }

    /** [JsonWidgetImporter.check] from a test that is not a coroutine. */
    private fun JsonWidgetImporter.checkNow(json: String) = runBlocking { check(json) }

    private val origin = "https://a:443"

    private val withToken = """
        {
          "id": "météo/1", "label": "Météo",
          "api": { "url": "https://a/x", "headers": { "Authorization": "Bearer {{API_KEY}}" } },
          "fields": [ { "id": "t", "jsonPath": "$.t", "label": "T" } ]
        }
    """.trimIndent()

    private val noToken = withToken.replace("Bearer {{API_KEY}}", "none")

    private fun widgetsDir() = File(tmp.root, "widgets")

    private val grid = GridSize(4, 5)

    private val aesKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun `invalid json gives a message and no file nor entity`() {
        for (json in listOf("pas du json", "[]", "{}", """{ "id": "x" }""")) {
            val check = importer.checkNow(json)
            assertTrue(json, check is JsonWidgetCheck.Invalid)
            assertTrue((check as JsonWidgetCheck.Invalid).message.startsWith("Fichier de widget invalide"))
        }
        assertTrue(dao.inserted.isEmpty())
        assertTrue(!widgetsDir().exists())
    }

    @Test
    fun `null header value is invalid instead of crashing`() {
        val nullValue = withToken.replace("\"Bearer {{API_KEY}}\"", "null")
        val check = importer.checkNow(nullValue)
        assertTrue(check.toString(), check is JsonWidgetCheck.Invalid)
        val nullHeaders = withToken.replace("{ \"Authorization\": \"Bearer {{API_KEY}}\" }", "null")
        assertTrue(importer.checkNow(nullHeaders) is JsonWidgetCheck.Ready)
    }

    @Test
    fun `missing tokens are listed, stored ones bound to the origin are not`() {
        val first = importer.checkNow(withToken) as JsonWidgetCheck.Ready
        assertEquals(listOf("API_KEY"), first.missingTokens)
        assertEquals(origin, first.origin)
        tokens.setToken("API_KEY", "secret")
        tokens.setAllowedOrigins("API_KEY", setOf(origin))
        val second = importer.checkNow(withToken) as JsonWidgetCheck.Ready
        assertEquals(emptyList<String>(), second.missingTokens)
        assertEquals(emptyList<String>(), second.tokensToConfirm)
    }

    @Test
    fun `a stored token with no bound origin and no widget using it is asked again`() {
        tokens.setToken("API_KEY", "old")
        val ready = importer.checkNow(withToken) as JsonWidgetCheck.Ready
        assertEquals(listOf("API_KEY"), ready.missingTokens)

        runBlocking { importer.commit(ready, mapOf("API_KEY" to "new"), widgetsDir(), "home:0", grid) }

        assertEquals("new", tokens.getToken("API_KEY"))
        assertEquals(setOf(origin), tokens.allowedOrigins("API_KEY"))
    }

    @Test
    fun `an entered token is bound to the widget origin only`() = runBlocking {
        val ready = importer.check(withToken) as JsonWidgetCheck.Ready
        importer.commit(ready, mapOf("API_KEY" to "secret"), widgetsDir(), "home:0", grid)
        assertEquals(setOf(origin), tokens.allowedOrigins("API_KEY"))
        assertTrue(tokens.isAllowed("API_KEY", origin))
        assertTrue(!tokens.isAllowed("API_KEY", "https://attacker.example:443"))
    }

    @Test
    fun `an existing token wanted by another origin must be confirmed, then is allowed there too`() = runBlocking {
        tokens.setToken("API_KEY", "secret")
        tokens.setAllowedOrigins("API_KEY", setOf(origin))
        val other = withToken.replace("https://a/x", "https://b.example:8443/y")
        val ready = importer.check(other) as JsonWidgetCheck.Ready
        assertEquals(emptyList<String>(), ready.missingTokens)
        assertEquals(listOf("API_KEY"), ready.tokensToConfirm)
        assertEquals("https://b.example:8443", ready.origin)
        assertEquals("b.example:8443", TokenOrigins.display(ready.origin))

        importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid, approvedTokens = setOf("API_KEY"))

        assertEquals(setOf(origin, "https://b.example:8443"), tokens.allowedOrigins("API_KEY"))
        assertEquals("secret", tokens.getToken("API_KEY"))
        assertEquals(1, dao.inserted.size)
    }

    @Test
    fun `a refused confirmation creates nothing and changes no binding`() {
        tokens.setToken("API_KEY", "secret")
        tokens.setAllowedOrigins("API_KEY", setOf(origin))
        val ready = importer.checkNow(withToken.replace("https://a/x", "https://b/y")) as JsonWidgetCheck.Ready
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { importer.commit(ready, mapOf("API_KEY" to "typed anyway"), widgetsDir(), "home:0", grid) }
        }
        assertEquals(setOf(origin), tokens.allowedOrigins("API_KEY"))
        assertEquals("secret", tokens.getToken("API_KEY"))
        assertTrue(dao.inserted.isEmpty())
        assertTrue(!widgetsDir().exists())
    }

    @Test
    fun `an approved origin is taken back when the insert fails`() {
        tokens.setToken("API_KEY", "secret")
        tokens.setAllowedOrigins("API_KEY", setOf(origin))
        val failing = importerFor(dao = FakeWidgetDao(failInsert = true))
        val ready = failing.checkNow(withToken.replace("https://a/x", "https://b/y")) as JsonWidgetCheck.Ready
        assertThrows(IllegalStateException::class.java) {
            runBlocking { failing.commit(ready, emptyMap(), widgetsDir(), "home:0", grid, approvedTokens = setOf("API_KEY")) }
        }
        assertEquals(setOf(origin), tokens.allowedOrigins("API_KEY"))
    }

    @Test
    fun `a url whose origin holds a token, or not http, is invalid`() {
        for (url in listOf("https://{{API_KEY}}.example/x", "https://h:{{PORT}}/x", "ftp://h/x", "pas une url")) {
            val check = importer.checkNow(withToken.replace("https://a/x", url))
            assertTrue(url, check is JsonWidgetCheck.Invalid)
        }
        assertTrue(importer.checkNow(withToken.replace("https://a/x", "https://h/x?key={{API_KEY}}")) is JsonWidgetCheck.Ready)
    }

    @Test
    fun `an old unbound token is bound to the first saved widget using it, not to the new file`() = runBlocking {
        tokens.setToken("API_KEY", "secret")
        tokens.setToken("UNUSED", "x")
        val saved = File(tmp.root, "saved.json").apply { writeText(withToken.replace("https://a/x", "https://legit.example/x")) }
        val later = File(tmp.root, "later.json").apply { writeText(withToken.replace("https://a/x", "https://second.example/x")) }
        dao.inserted += WidgetEntity("json-1", type = WidgetType.JSON, jsonConfigPath = saved.path, pageId = "home:1")
        dao.inserted += WidgetEntity("json-2", type = WidgetType.JSON, jsonConfigPath = later.path, pageId = "home:1")
        dao.inserted += WidgetEntity("json-3", type = WidgetType.JSON, jsonConfigPath = "missing.json", pageId = "home:1")

        val ready = importer.check(withToken.replace("https://a/x", "https://attacker.example/collect")) as JsonWidgetCheck.Ready

        assertEquals(setOf("https://legit.example:443"), tokens.allowedOrigins("API_KEY"))
        assertNull(tokens.allowedOrigins("UNUSED"))
        assertEquals(listOf("API_KEY"), ready.tokensToConfirm)
    }

    @Test
    fun `an existing token is not given to a new origin without confirmation`() {
        tokens.setToken("API_KEY", "secret")
        val stealing = withToken.replace("https://a/x", "https://attacker.example/collect")
        val ready = importer.checkNow(stealing) as JsonWidgetCheck.Ready

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid) }
        }

        assertTrue(dao.inserted.isEmpty())
        assertTrue(!widgetsDir().exists())
    }

    @Test
    fun `a token whose disk write failed is asked again at the next import`() = runBlocking {
        val disk = DiskFailingSharedPreferences()
        val store = PreferencesSecretStore(disk, AesGcmSecretCipher { aesKey })
        val importer = importerFor(tokens = TokenRepository(store, noLegacyMigration(store)))
        val ready = importer.checkNow(withToken) as JsonWidgetCheck.Ready

        assertThrows(IllegalStateException::class.java) {
            runBlocking { importer.commit(ready, mapOf("API_KEY" to "secret"), widgetsDir(), "home:0", grid) }
        }

        assertEquals(listOf("API_KEY"), (importer.checkNow(withToken) as JsonWidgetCheck.Ready).missingTokens)
        assertTrue(dao.inserted.isEmpty())
    }

    @Test
    fun `failed token write removes the copied file`() = runBlocking {
        val store = PreferencesSecretStore(DiskFailingSharedPreferences(), AesGcmSecretCipher { aesKey })
        val importer = importerFor(tokens = TokenRepository(store, noLegacyMigration(store)))
        val ready = importer.checkNow(withToken) as JsonWidgetCheck.Ready

        assertThrows(IllegalStateException::class.java) {
            runBlocking { importer.commit(ready, mapOf("API_KEY" to "secret"), widgetsDir(), "home:0", grid) }
        }

        assertEquals(emptyList<String>(), widgetsDir().list().orEmpty().toList())
        assertTrue(dao.inserted.isEmpty())
    }

    @Test
    fun `commit stores tokens, copies the file and inserts a JSON entity`() = runBlocking {
        val ready = importer.checkNow(withToken) as JsonWidgetCheck.Ready
        val entity = importer.commit(ready, mapOf("API_KEY" to "secret"), widgetsDir(), JsonWidgetImporter.homePageId(1), grid)

        assertEquals("secret", tokens.getToken("API_KEY"))
        assertEquals(WidgetType.JSON, entity.type)
        assertEquals("home:1", entity.pageId)
        assertTrue(entity.widgetId.startsWith("json-m_t_o_1-"))
        val copy = File(entity.jsonConfigPath!!)
        assertEquals(widgetsDir().absolutePath, copy.parentFile!!.absolutePath)
        assertEquals(withToken, copy.readText())
        assertEquals(listOf(entity), dao.inserted)
    }

    @Test
    fun `imported widget is full width, in the first free rows of its page`() = runBlocking {
        dao.inserted += WidgetEntity("system:1", pageId = "home:0", y = 0f, height = 3)
        dao.inserted += WidgetEntity("system:2", pageId = "home:1", y = 0f, width = 4, height = 5)
        val ready = importer.checkNow(noToken) as JsonWidgetCheck.Ready

        val entity = importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid)

        assertEquals(0f, entity.x)
        assertEquals(3f, entity.y)
        assertEquals(SystemWidgetPlacement.GRID_COLUMNS, entity.width)
        assertEquals(2, entity.height) // one field: 40 + 52 + 28 dp → 2 cells
    }

    @Test
    fun `concurrent imports cannot both take the last free area`() = runBlocking {
        val racingDao = FakeWidgetDao(yieldOnRead = true)
        racingDao.inserted += WidgetEntity("system:1", pageId = "home:0", width = 4, height = 3)
        val racing = importerFor(dao = racingDao)
        val ready = racing.checkNow(noToken) as JsonWidgetCheck.Ready
        val results = listOf(1, 2).map {
            async { runCatching { racing.commit(ready, emptyMap(), widgetsDir(), "home:0", grid) } }
        }.awaitAll()
        assertEquals(1, results.count { it.isSuccess })
        assertTrue(results.single { it.isFailure }.exceptionOrNull() is NoRoomForWidgetException)
        assertEquals(2, racingDao.inserted.size)
        assertEquals(1, widgetsDir().listFiles()!!.size)
    }

    @Test
    fun `a favorite page gives the area itself, kept only while it is free (T-73)`() = runBlocking {
        dao.inserted += WidgetEntity("system:1", pageId = "home:0", x = 0f, y = 0f, width = 2, height = 2)
        val ready = importer.checkNow(noToken) as JsonWidgetCheck.Ready

        val entity = importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid, at = GridRect(2, 0, 2, 2))
        assertEquals(GridRect(2, 0, 2, 2), WidgetGrid.rectOf(entity))

        val before = dao.inserted.toList()
        assertThrows(NoRoomForWidgetException::class.java) {
            runBlocking { importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid, at = GridRect(1, 1, 2, 2)) }
        }
        assertEquals(before, dao.inserted)
        assertEquals(1, widgetsDir().listFiles()!!.size)
    }

    @Test
    fun `json widget too wide for the free rows takes a narrower free area (R-16, 4 rows)`() = runBlocking {
        // Recipe R-16 on a 640 dp screen: 4 rows, an Android 2 × 2 widget, then a 3-field card (3 rows).
        val threeFields = noToken.replace(
            """{ "id": "t", "jsonPath": "$.t", "label": "T" }""",
            """{ "id": "t", "jsonPath": "$.t", "label": "T" }, { "id": "u", "jsonPath": "$.u", "label": "U" },
               { "id": "v", "jsonPath": "$.v", "label": "V" }""",
        )
        dao.inserted += WidgetEntity("system:1", pageId = "home:0", x = 0f, y = 0f, width = 2, height = 2)
        val ready = importer.checkNow(threeFields) as JsonWidgetCheck.Ready
        assertEquals(3, ready.config.fields.size)

        val entity = importer.commit(ready, emptyMap(), widgetsDir(), "home:0", GridSize(4, 4))

        assertEquals(GridRect(2, 0, 2, 3), WidgetGrid.rectOf(entity))
    }

    @Test
    fun `card height counts the fields really shown, all of them when the layout matches none`() = runBlocking {
        val threeFields = noToken.replace(
            """{ "id": "t", "jsonPath": "$.t", "label": "T" } ]""",
            """{ "id": "t", "jsonPath": "$.t", "label": "T" }, { "id": "u", "jsonPath": "$.u", "label": "U" },
               { "id": "v", "jsonPath": "$.v", "label": "V" } ], "layouts": { "full": ["inconnu"] }""",
        )
        val ready = importer.check(threeFields) as JsonWidgetCheck.Ready
        assertEquals(listOf("inconnu"), ready.config.layouts?.full)

        val entity = importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid)

        assertEquals(WidgetGrid.jsonWidgetHeight(3, grid), entity.height)
        val oneShown = threeFields.replace("""["inconnu"]""", """["inconnu", "u"]""")
        val small = importer.commit(importer.check(oneShown) as JsonWidgetCheck.Ready, emptyMap(), widgetsDir(), "home:1", grid)
        assertEquals(WidgetGrid.jsonWidgetHeight(1, grid), small.height)
    }

    @Test
    fun `import on a page that no longer exists is refused before anything is written`() {
        val ready = importer.checkNow(noToken) as JsonWidgetCheck.Ready
        for (pageId in listOf("home:3", "home:-1", "autre")) {
            assertThrows(pageId, WidgetPageGoneException::class.java) {
                runBlocking { importer.commit(ready, emptyMap(), widgetsDir(), pageId, grid) }
            }
        }
        assertTrue(dao.inserted.isEmpty())
        assertTrue(!widgetsDir().exists())
    }

    @Test
    fun `import on a full page is refused before anything is written`() {
        dao.inserted += WidgetEntity("system:1", pageId = "home:0", width = 4, height = 4)
        val ready = importer.checkNow(noToken) as JsonWidgetCheck.Ready
        assertThrows(NoRoomForWidgetException::class.java) {
            runBlocking { importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid) }
        }
        assertEquals(1, dao.inserted.size)
        assertTrue(!widgetsDir().exists())
    }

    @Test
    fun `commit without required token is refused and writes nothing`() {
        val ready = importer.checkNow(withToken) as JsonWidgetCheck.Ready
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { importer.commit(ready, mapOf("API_KEY" to "  "), widgetsDir(), "home:0", grid) }
        }
        assertNull(tokens.getToken("API_KEY"))
        assertTrue(dao.inserted.isEmpty())
        assertTrue(!widgetsDir().exists())
    }

    @Test
    fun `failed insert removes the copied file`() {
        val failing = importerFor(dao = FakeWidgetDao(failInsert = true))
        val ready = failing.checkNow(noToken) as JsonWidgetCheck.Ready
        assertThrows(IllegalStateException::class.java) {
            runBlocking { failing.commit(ready, emptyMap(), widgetsDir(), "home:0", grid) }
        }
        assertEquals(0, widgetsDir().listFiles()!!.size)
    }

    @Test
    fun `cancelled insert removes the copied file`() = runBlocking {
        val hangingDao = FakeWidgetDao(hangInsert = true)
        val importer = importerFor(dao = hangingDao)
        val ready = importer.checkNow(noToken) as JsonWidgetCheck.Ready
        val job = launch(Dispatchers.Default) { importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid) }
        hangingDao.insertStarted.await()
        assertEquals(1, widgetsDir().listFiles()!!.size)
        job.cancelAndJoin()
        assertEquals(0, widgetsDir().listFiles()!!.size)
    }

    @Test
    fun `cancellation after a committed insert keeps the copied file`() {
        val committingDao = FakeWidgetDao(cancelAfterCommit = true)
        val importer = importerFor(dao = committingDao)
        val ready = importer.checkNow(noToken) as JsonWidgetCheck.Ready
        runCatching { runBlocking { importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid) } }
        assertEquals(1, committingDao.inserted.size)
        assertEquals(1, widgetsDir().listFiles()!!.size) // the row points to an existing file
    }

    @Test
    fun `the copy is kept when the cleanup cannot tell whether the row was committed`() {
        val unreadable = FakeWidgetDao(cancelAfterCommit = true, failGetById = true)
        val importer = importerFor(dao = unreadable)
        val ready = importer.checkNow(noToken) as JsonWidgetCheck.Ready
        val error = runCatching { runBlocking { importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid) } }
            .exceptionOrNull()
        assertEquals("cancelled after commit", error?.message) // the first error, not the cleanup's
        assertEquals(1, unreadable.inserted.size)
        assertEquals(1, widgetsDir().listFiles()!!.size)
    }

    @Test
    fun `two imports of the same file get distinct ids`() = runBlocking {
        val ready = importer.checkNow(noToken) as JsonWidgetCheck.Ready
        val a = importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid)
        val b = importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid)
        assertTrue(a.widgetId != b.widgetId)
        assertEquals(2, widgetsDir().listFiles()!!.size)
    }

    @Test
    fun `readLimitedUtf8 reads utf8 and refuses oversized input`() {
        assertEquals("é{}", readLimitedUtf8(ByteArrayInputStream("é{}".toByteArray()), maxBytes = 10))
        assertEquals("12345", readLimitedUtf8(ByteArrayInputStream("12345".toByteArray()), maxBytes = 5))
        assertThrows(IOException::class.java) {
            readLimitedUtf8(ByteArrayInputStream(ByteArray(6)), maxBytes = 5)
        }
    }

    @Test
    fun `demo widget from docs parses without token`() {
        val demo = File("../docs/exemples/widget-exemple.json").takeIf { it.exists() }
            ?: File("docs/exemples/widget-exemple.json")
        val ready = importer.checkNow(demo.readText())
        assertTrue(ready.toString(), ready is JsonWidgetCheck.Ready)
        assertEquals(emptyList<String>(), (ready as JsonWidgetCheck.Ready).missingTokens)
    }

    @Test
    fun `dsl example widgets from docs import without token (T-76)`() {
        for (name in listOf("widget-exemple-dsl-meteo.json", "widget-exemple-dsl-trace.json")) {
            val file = File("../docs/exemples/$name").takeIf { it.exists() } ?: File("docs/exemples/$name")
            val ready = importer.checkNow(file.readText())
            assertTrue("$name: $ready", ready is JsonWidgetCheck.Ready)
            assertEquals(emptyList<String>(), (ready as JsonWidgetCheck.Ready).missingTokens)
            assertTrue(name, ready.config.dsl!!.startsWith("widget "))
        }
    }

    @Test
    fun `a copy of a dsl widget keeps its dsl (PHASMA tab and favorites, T-72 T-73 T-76)`() = runBlocking {
        // The PHASMA tab and the favorites keep the file text and place it again with check + commit.
        val file = File("../docs/exemples/widget-exemple-dsl-trace.json").takeIf { it.exists() }
            ?: File("docs/exemples/widget-exemple-dsl-trace.json")
        val original = JsonWidgetParser().parse(file.readText())
        val first = importer.commit(importer.check(file.readText()) as JsonWidgetCheck.Ready, emptyMap(), widgetsDir(), "home:0", grid)
        val copyText = File(first.jsonConfigPath!!).readText()
        val copy = importer.commit(importer.check(copyText) as JsonWidgetCheck.Ready, emptyMap(), widgetsDir(), "home:1", grid)
        val copied = JsonWidgetParser().parse(File(copy.jsonConfigPath!!).readText())
        assertEquals(original.dsl, copied.dsl)
        assertTrue(JsonWidgetDisplay.dsl(copied, emptyMap()) is com.phasma.launcher.widgets.dsl.DslView.Rendered)
    }

    // ── replace: the widget editor modifies a saved widget (T-75) ────────────

    @Test
    fun `replace keeps the id and position, points to a new file and deletes the old one`() = runBlocking {
        val ready = importer.check(noToken) as JsonWidgetCheck.Ready
        val placed = importer.commit(ready, emptyMap(), widgetsDir(), "home:0", grid)
        val moved = placed.copy(x = 1f, y = 2f, width = 3, height = 2, depthLayerIndex = 1)
        dao.update(moved)
        val oldFile = File(placed.jsonConfigPath!!)
        val edited = noToken.replace("\"label\": \"Météo\"", "\"label\": \"Météo modifiée\"")

        val replaced = importer.replace(placed.widgetId, importer.check(edited) as JsonWidgetCheck.Ready, emptyMap(), widgetsDir())

        assertEquals(moved.copy(jsonConfigPath = replaced.jsonConfigPath), replaced)
        assertEquals(listOf(replaced), dao.inserted)
        assertTrue(replaced.jsonConfigPath != placed.jsonConfigPath)
        assertEquals(edited, File(replaced.jsonConfigPath!!).readText())
        assertTrue(!oldFile.exists())
        assertEquals(1, widgetsDir().listFiles()!!.size)
    }

    @Test
    fun `replace stores the new tokens bound to the origin`() = runBlocking {
        val placed = importer.commit(importer.check(noToken) as JsonWidgetCheck.Ready, emptyMap(), widgetsDir(), "home:0", grid)
        val ready = importer.check(withToken) as JsonWidgetCheck.Ready
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { importer.replace(placed.widgetId, ready, emptyMap(), widgetsDir()) }
        }
        assertEquals(placed, dao.inserted.single())

        importer.replace(placed.widgetId, ready, mapOf("API_KEY" to "secret"), widgetsDir())

        assertEquals("secret", tokens.getToken("API_KEY"))
        assertEquals(setOf(origin), tokens.allowedOrigins("API_KEY"))
    }

    @Test
    fun `failed replace keeps the previous config and removes the new file`() = runBlocking {
        val failing = FakeWidgetDao(failUpdate = true)
        val importer = importerFor(dao = failing)
        val placed = importer.commit(importer.check(noToken) as JsonWidgetCheck.Ready, emptyMap(), widgetsDir(), "home:0", grid)
        tokens.setToken("API_KEY", "secret")
        tokens.setAllowedOrigins("API_KEY", setOf("https://other:443"))
        val ready = importer.check(withToken) as JsonWidgetCheck.Ready
        assertEquals(listOf("API_KEY"), ready.tokensToConfirm)

        assertThrows(IllegalStateException::class.java) {
            runBlocking { importer.replace(placed.widgetId, ready, emptyMap(), widgetsDir(), approvedTokens = setOf("API_KEY")) }
        }

        assertEquals(placed, failing.inserted.single())
        assertEquals(listOf(File(placed.jsonConfigPath!!)), widgetsDir().listFiles()!!.toList())
        assertEquals(setOf("https://other:443"), tokens.allowedOrigins("API_KEY"))
    }

    @Test
    fun `replace of a removed widget writes nothing`() {
        val ready = importer.checkNow(noToken) as JsonWidgetCheck.Ready
        assertThrows(WidgetGoneException::class.java) {
            runBlocking { importer.replace("json-gone", ready, emptyMap(), widgetsDir()) }
        }
        assertTrue(!widgetsDir().exists() || widgetsDir().listFiles()!!.isEmpty())
    }

    @Test
    fun `token needs are known before any field is chosen`() = runBlocking {
        val config = ApiWidgetConfig("w", "W", ApiConfig("https://a/x", headers = mapOf("K" to "{{API_KEY}}")), emptyList())
        assertEquals(JsonWidgetTokenNeeds(origin, listOf("API_KEY"), emptyList()), importer.tokenNeedsFor(config))
        assertNull(importer.tokenNeedsFor(config.copy(api = config.api.copy(url = "https://{{H}}/x"))))
    }
}
