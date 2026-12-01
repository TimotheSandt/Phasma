package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.dao.WidgetDataDao
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.testing.unused
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JsonWidgetRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val widgets = mutableListOf<WidgetEntity>()
    private val dataRows = mutableMapOf<String, WidgetDataEntity>()
    private var failDelete = false
    private var failDataDelete = false

    private val widgetDao = object : WidgetDao by unused() {
        override suspend fun delete(widget: WidgetEntity) {
            if (failDelete) throw IllegalStateException("db down")
            widgets.removeAll { it.widgetId == widget.widgetId }
        }
        override suspend fun deleteDataOf(widgetId: String) {
            if (failDataDelete) throw IllegalStateException("db down")
            dataRows.remove(widgetId)
        }
        /** Stands in for Room's @Transaction: on failure, both tables are restored. */
        override suspend fun deleteWithData(widget: WidgetEntity) {
            val widgetsBefore = widgets.toList()
            val dataBefore = dataRows.toMap()
            try {
                delete(widget)
                deleteDataOf(widget.widgetId)
            } catch (e: Exception) {
                widgets.clear(); widgets += widgetsBefore
                dataRows.clear(); dataRows += dataBefore
                throw e
            }
        }
    }
    private val dataDao: WidgetDataDao = unused()

    private fun repository() =
        JsonWidgetRepository(widgetDao, dataDao, JsonWidgetParser(), FileWidgetConfigReader(tmp.root))

    private val validJson = """
        { "id": "w", "label": "Météo", "api": { "url": "https://x" },
          "fields": [ { "id": "t", "jsonPath": "$.t", "label": "T" } ] }
    """.trimIndent()

    @Test
    fun `remove deletes the entity, its data row and its copied file`() = runBlocking {
        val dir = tmp.newFolder("widgets")
        val file = File(dir, "json-w.json").apply { writeText(validJson) }
        val widget = WidgetEntity("json-w", type = WidgetType.JSON, jsonConfigPath = file.absolutePath)
        widgets += widget
        dataRows["json-w"] = WidgetDataEntity("json-w")
        dataRows["other"] = WidgetDataEntity("other")

        assertTrue(repository().remove(widget, dir))

        assertTrue(widgets.isEmpty())
        assertEquals(setOf("other"), dataRows.keys)
        assertFalse(file.exists())
    }

    @Test
    fun `database failure keeps the file and propagates`() {
        val dir = tmp.newFolder("widgets")
        val file = File(dir, "json-w.json").apply { writeText(validJson) }
        val widget = WidgetEntity("json-w", type = WidgetType.JSON, jsonConfigPath = file.absolutePath)
        widgets += widget
        failDelete = true

        assertThrows(IllegalStateException::class.java) { runBlocking { repository().remove(widget, dir) } }
        assertTrue(file.exists())
        assertEquals(1, widgets.size)
    }

    @Test
    fun `failing data delete keeps the entity, its data and its file`() {
        val dir = tmp.newFolder("widgets")
        val file = File(dir, "json-w.json").apply { writeText(validJson) }
        val widget = WidgetEntity("json-w", type = WidgetType.JSON, jsonConfigPath = file.absolutePath)
        widgets += widget
        dataRows["json-w"] = WidgetDataEntity("json-w")
        failDataDelete = true

        assertThrows(IllegalStateException::class.java) { runBlocking { repository().remove(widget, dir) } }
        assertEquals(1, widgets.size)
        assertEquals(setOf("json-w"), dataRows.keys)
        assertTrue(file.exists())
    }

    @Test
    fun `a file outside the widgets directory is never deleted`() {
        val dir = tmp.newFolder("widgets")
        val outside = tmp.newFile("precious.json")
        assertFalse(JsonWidgetRepository.deleteConfigCopy(outside, dir))
        assertFalse(JsonWidgetRepository.deleteConfigCopy(File(dir, "../precious.json"), dir))
        assertTrue(outside.exists())
        // Already gone: nothing left to do.
        assertTrue(JsonWidgetRepository.deleteConfigCopy(File(dir, "missing.json"), dir))
    }

    @Test
    fun `config is loaded from the copy, failures become messages`() = runBlocking {
        File(tmp.root, "ok.json").writeText(validJson)
        File(tmp.root, "bad.json").writeText("{ not json")
        val repo = repository()

        val loaded = repo.loadConfig(WidgetEntity("a", type = WidgetType.JSON, jsonConfigPath = "ok.json"))
        assertEquals("Météo", (loaded as JsonWidgetConfigLoad.Loaded).config.label)

        assertTrue(repo.loadConfig(WidgetEntity("b", jsonConfigPath = "bad.json")) is JsonWidgetConfigLoad.Failed)
        assertTrue(repo.loadConfig(WidgetEntity("c", jsonConfigPath = "missing.json")) is JsonWidgetConfigLoad.Failed)
        assertEquals(
            JsonWidgetConfigLoad.Failed("aucun fichier"),
            repo.loadConfig(WidgetEntity("d", jsonConfigPath = null)),
        )
    }
}
