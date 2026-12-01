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
import kotlinx.coroutines.flow.flowOf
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
    ) : WidgetDao {
        val inserted = mutableListOf<WidgetEntity>()
        val insertStarted = CompletableDeferred<Unit>()
        override fun getWidgetsForPage(pageId: String): Flow<List<WidgetEntity>> =
            flowOf(inserted.filter { it.pageId == pageId })
        override suspend fun getById(id: String) = inserted.firstOrNull { it.widgetId == id }
        override suspend fun getJsonWidgets() = inserted.filter { it.type == WidgetType.JSON }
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
        override suspend fun update(widget: WidgetEntity) = Unit
        override suspend fun delete(widget: WidgetEntity) = Unit
        override suspend fun deleteAllForPage(pageId: String) = Unit
        override suspend fun deleteDataOf(widgetId: String) = Unit
    }

    private val tokens = tokenRepositoryOf()
    private val dao = FakeWidgetDao()
    private val importer = JsonWidgetImporter(JsonWidgetParser(), tokens, dao)

    private val withToken = """
        {
          "id": "météo/1", "label": "Météo",
          "api": { "url": "https://a/x", "headers": { "Authorization": "Bearer {{API_KEY}}" } },
          "fields": [ { "id": "t", "jsonPath": "$.t", "label": "T" } ]
        }
    """.trimIndent()

    private val noToken = withToken.replace("Bearer {{API_KEY}}", "none")

    private fun widgetsDir() = File(tmp.root, "widgets")

    private val aesKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun `invalid json gives a message and no file nor entity`() {
        for (json in listOf("pas du json", "[]", "{}", """{ "id": "x" }""")) {
            val check = importer.check(json)
            assertTrue(json, check is JsonWidgetCheck.Invalid)
            assertTrue((check as JsonWidgetCheck.Invalid).message.startsWith("Fichier de widget invalide"))
        }
        assertTrue(dao.inserted.isEmpty())
        assertTrue(!widgetsDir().exists())
    }

    @Test
    fun `null header value is invalid instead of crashing`() {
        val nullValue = withToken.replace("\"Bearer {{API_KEY}}\"", "null")
        val check = importer.check(nullValue)
        assertTrue(check.toString(), check is JsonWidgetCheck.Invalid)
        val nullHeaders = withToken.replace("{ \"Authorization\": \"Bearer {{API_KEY}}\" }", "null")
        assertTrue(importer.check(nullHeaders) is JsonWidgetCheck.Ready)
    }

    @Test
    fun `missing tokens are listed, stored ones are not`() {
        val first = importer.check(withToken) as JsonWidgetCheck.Ready
        assertEquals(listOf("API_KEY"), first.missingTokens)
        tokens.setToken("API_KEY", "secret")
        assertEquals(emptyList<String>(), (importer.check(withToken) as JsonWidgetCheck.Ready).missingTokens)
    }

    @Test
    fun `a token whose disk write failed is asked again at the next import`() = runBlocking {
        val disk = DiskFailingSharedPreferences()
        val store = PreferencesSecretStore(disk, AesGcmSecretCipher { aesKey })
        val importer = JsonWidgetImporter(JsonWidgetParser(), TokenRepository(store, noLegacyMigration(store)), dao)
        val ready = importer.check(withToken) as JsonWidgetCheck.Ready

        assertThrows(IllegalStateException::class.java) {
            runBlocking { importer.commit(ready, mapOf("API_KEY" to "secret"), widgetsDir(), "home:0") }
        }

        assertEquals(listOf("API_KEY"), (importer.check(withToken) as JsonWidgetCheck.Ready).missingTokens)
        assertTrue(dao.inserted.isEmpty())
    }

    @Test
    fun `failed token write removes the copied file`() = runBlocking {
        val store = PreferencesSecretStore(DiskFailingSharedPreferences(), AesGcmSecretCipher { aesKey })
        val importer = JsonWidgetImporter(JsonWidgetParser(), TokenRepository(store, noLegacyMigration(store)), dao)
        val ready = importer.check(withToken) as JsonWidgetCheck.Ready

        assertThrows(IllegalStateException::class.java) {
            runBlocking { importer.commit(ready, mapOf("API_KEY" to "secret"), widgetsDir(), "home:0") }
        }

        assertEquals(emptyList<String>(), widgetsDir().list().orEmpty().toList())
        assertTrue(dao.inserted.isEmpty())
    }

    @Test
    fun `commit stores tokens, copies the file and inserts a JSON entity`() = runBlocking {
        val ready = importer.check(withToken) as JsonWidgetCheck.Ready
        val entity = importer.commit(ready, mapOf("API_KEY" to "secret"), widgetsDir(), JsonWidgetImporter.homePageId(1))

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
    fun `imported widget is full width and stacked below the page's widgets`() = runBlocking {
        dao.inserted += WidgetEntity("system:1", pageId = "home:0", y = 0f, height = 3)
        dao.inserted += WidgetEntity("system:2", pageId = "home:1", y = 0f, height = 5)
        val ready = importer.check(noToken) as JsonWidgetCheck.Ready

        val entity = importer.commit(ready, emptyMap(), widgetsDir(), "home:0")

        assertEquals(3f, entity.y)
        assertEquals(SystemWidgetPlacement.GRID_COLUMNS, entity.width)
    }

    @Test
    fun `commit without required token is refused and writes nothing`() {
        val ready = importer.check(withToken) as JsonWidgetCheck.Ready
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { importer.commit(ready, mapOf("API_KEY" to "  "), widgetsDir(), "home-0") }
        }
        assertNull(tokens.getToken("API_KEY"))
        assertTrue(dao.inserted.isEmpty())
        assertTrue(!widgetsDir().exists())
    }

    @Test
    fun `failed insert removes the copied file`() {
        val failing = JsonWidgetImporter(JsonWidgetParser(), tokens, FakeWidgetDao(failInsert = true))
        val ready = failing.check(noToken) as JsonWidgetCheck.Ready
        assertThrows(IllegalStateException::class.java) {
            runBlocking { failing.commit(ready, emptyMap(), widgetsDir(), "home-0") }
        }
        assertEquals(0, widgetsDir().listFiles()!!.size)
    }

    @Test
    fun `cancelled insert removes the copied file`() = runBlocking {
        val hangingDao = FakeWidgetDao(hangInsert = true)
        val importer = JsonWidgetImporter(JsonWidgetParser(), tokens, hangingDao)
        val ready = importer.check(noToken) as JsonWidgetCheck.Ready
        val job = launch(Dispatchers.Default) { importer.commit(ready, emptyMap(), widgetsDir(), "home-0") }
        hangingDao.insertStarted.await()
        assertEquals(1, widgetsDir().listFiles()!!.size)
        job.cancelAndJoin()
        assertEquals(0, widgetsDir().listFiles()!!.size)
    }

    @Test
    fun `cancellation after a committed insert keeps the copied file`() {
        val committingDao = FakeWidgetDao(cancelAfterCommit = true)
        val importer = JsonWidgetImporter(JsonWidgetParser(), tokens, committingDao)
        val ready = importer.check(noToken) as JsonWidgetCheck.Ready
        runCatching { runBlocking { importer.commit(ready, emptyMap(), widgetsDir(), "home-0") } }
        assertEquals(1, committingDao.inserted.size)
        assertEquals(1, widgetsDir().listFiles()!!.size) // the row points to an existing file
    }

    @Test
    fun `two imports of the same file get distinct ids`() = runBlocking {
        val ready = importer.check(noToken) as JsonWidgetCheck.Ready
        val a = importer.commit(ready, emptyMap(), widgetsDir(), "home-0")
        val b = importer.commit(ready, emptyMap(), widgetsDir(), "home-0")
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
        val ready = importer.check(demo.readText())
        assertTrue(ready.toString(), ready is JsonWidgetCheck.Ready)
        assertEquals(emptyList<String>(), (ready as JsonWidgetCheck.Ready).missingTokens)
    }
}
