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
import com.phasma.launcher.widgets.SystemWidgetPlacement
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
        override fun getWidgetsForPage(pageId: String): Flow<List<WidgetEntity>> =
            widgets.map { all -> all.values.filter { it.pageId == pageId } }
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

    private fun addWidget(id: String, label: String, pageId: String = "", y: Float = 0f) {
        val file = File(tmp.root, "$id.json").apply {
            writeText("""{ "id": "$id", "label": "$label", "api": { "url": "https://x" }, "fields": [ { "id": "t", "jsonPath": "$.t", "label": "T" } ] }""")
        }
        widgets.update { it + (id to WidgetEntity(id, type = WidgetType.JSON, jsonConfigPath = file.absolutePath, pageId = pageId, y = y)) }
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

    private val statePage = StatePages.FIRST_PAGE
    private val statePageId = SystemWidgetPlacement.pageIdFor(statePage)
    private val stateWithPage = ScreenState("s", "S", widgetIds = listOf("old"), pagesJson = StatePages.encode(StatePageLayout(page = statePage)))

    @Test
    fun `a state without a page keeps the widgets chosen before T-82`(): Unit = runBlocking {
        addWidget("p", "P", pageId = statePageId)

        assertEquals(listOf("old"), source.effectiveIds(ScreenState("s", "S", widgetIds = listOf("old"))).first())
    }

    @Test
    fun `the widgets of the state page follow its changes and fall back to the old choice when it empties`(): Unit = runBlocking {
        addWidget("old", "Old")
        addWidget("b", "B", pageId = statePageId, y = 0.5f)
        widgets.update { it + ("sys" to WidgetEntity("sys", type = WidgetType.SYSTEM, pageId = statePageId, y = 0.1f)) }
        val ids = MutableStateFlow<List<String>?>(null)
        scope.launch { source.effectiveIds(stateWithPage).collect { ids.value = it } }
        ids.awaitValue(listOf("sys", "b"))

        addWidget("a", "A", pageId = statePageId, y = 0.9f)
        ids.awaitValue(listOf("sys", "b", "a"))

        widgets.update { it - "sys" - "b" - "a" }
        ids.awaitValue(listOf("old"))
    }

    @Test
    fun `only the JSON widgets of the state page are presented`(): Unit = runBlocking {
        addWidget("b", "B", pageId = statePageId, y = 0.5f)
        widgets.update { it + ("sys" to WidgetEntity("sys", type = WidgetType.SYSTEM, pageId = statePageId, y = 0.1f)) }
        val seen = MutableStateFlow<List<String>?>(null)
        scope.launch { source.observe(stateWithPage, compact = false).collect { seen.value = it.map(JsonWidgetUi::title) } }

        seen.awaitValue(listOf("B"))
    }
}
