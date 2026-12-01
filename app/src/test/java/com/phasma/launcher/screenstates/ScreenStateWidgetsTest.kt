package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.dao.WidgetDataDao
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.testing.unused
import com.phasma.launcher.widgets.FileWidgetConfigReader
import com.phasma.launcher.widgets.JsonWidgetParser
import com.phasma.launcher.widgets.JsonWidgetRepository
import com.phasma.launcher.widgets.JsonWidgetUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ScreenStateWidgetsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val widgets = MutableStateFlow<Map<String, WidgetEntity>>(emptyMap())
    private val data = MutableStateFlow<Map<String, WidgetDataEntity>>(emptyMap())
    private val brokenData = mutableSetOf<String>()

    private val widgetDao = object : WidgetDao by unused() {
        override suspend fun getById(id: String) = widgets.value[id]
        override fun observeById(id: String): Flow<WidgetEntity?> = widgets.map { it[id] }
    }
    private val dataDao = object : WidgetDataDao by unused() {
        override fun observe(widgetId: String): Flow<WidgetDataEntity?> =
            if (widgetId in brokenData) flow { throw IllegalStateException("database disk image is malformed") }
            else data.map { it[widgetId] }
    }
    private val source by lazy {
        ScreenStateWidgets(widgetDao, JsonWidgetRepository(widgetDao, dataDao, JsonWidgetParser(), FileWidgetConfigReader(tmp.root)))
            .also { it.warn = { _, _ -> } }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = scope.cancel()

    private fun addWidget(id: String, label: String) {
        val file = File(tmp.root, "$id.json").apply {
            writeText("""{ "id": "$id", "label": "$label", "api": { "url": "https://x" }, "fields": [ { "id": "t", "jsonPath": "$.t", "label": "T" } ] }""")
        }
        widgets.update { it + (id to WidgetEntity(id, type = WidgetType.JSON, jsonConfigPath = file.absolutePath)) }
    }

    private suspend fun MutableStateFlow<List<String>?>.awaitValue(expected: List<String>) =
        withTimeout(5_000) { first { it == expected } }

    @Test
    fun `a widget removed while its state is shown leaves the surface`(): Unit = runBlocking {
        addWidget("a", "A")
        addWidget("b", "B")
        val seen = MutableStateFlow<List<String>?>(null)
        scope.launch { source.observe(ScreenState("s", "S", widgetIds = listOf("a", "b")), compact = false).collect { seen.value = it.map(JsonWidgetUi::title) } }
        seen.awaitValue(listOf("A", "B"))

        widgets.update { it - "a" }

        seen.awaitValue(listOf("B"))
    }

    @Test
    fun `a widget whose data cannot be read is dropped, the others stay`(): Unit = runBlocking {
        addWidget("a", "A")
        addWidget("b", "B")
        brokenData += "a"
        val seen = MutableStateFlow<List<String>?>(null)
        val job = scope.launch { source.observe(ScreenState("s", "S", widgetIds = listOf("a", "b")), compact = true).collect { seen.value = it.map(JsonWidgetUi::title) } }

        seen.awaitValue(listOf("B"))
        assertEquals(true, job.isActive)
    }
}
