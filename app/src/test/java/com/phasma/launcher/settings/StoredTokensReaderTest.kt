package com.phasma.launcher.settings

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.testing.tokenRepositoryOf
import com.phasma.launcher.testing.unused
import com.phasma.launcher.widgets.FileWidgetConfigReader
import com.phasma.launcher.widgets.JsonWidgetParser
import com.phasma.launcher.widgets.TokenOriginMigration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Review #62 point 2: the settings list shows the origins a token will really be sent to. */
class StoredTokensReaderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `a token saved before origin binding is listed with the origin of the widget that uses it`() = runBlocking {
        File(tmp.root, "w1.json").writeText(
            """
            { "id": "w1", "label": "L", "api": { "url": "https://api.example.com/a", "headers": { "X-Key": "{{OLD_KEY}}" } },
              "fields": [ { "id": "status", "jsonPath": "${'$'}.status", "label": "S" } ] }
            """.trimIndent(),
        )
        val widgets = listOf(WidgetEntity("w1", type = WidgetType.JSON, jsonConfigPath = "w1.json"))
        val widgetDao = object : WidgetDao by unused() {
            override suspend fun getJsonWidgets(): List<WidgetEntity> = widgets
        }
        val tokens = tokenRepositoryOf(mapOf("OLD_KEY" to "old-secret", "UNUSED" to "x")) // stored by v0.3, unbound
        val migration = TokenOriginMigration(widgetDao, JsonWidgetParser(), FileWidgetConfigReader(tmp.root), tokens)

        val listed = StoredTokensReader(migration, tokens).read()

        assertEquals(
            listOf(StoredToken("OLD_KEY", setOf("https://api.example.com:443")), StoredToken("UNUSED", emptySet())),
            listed,
        )
    }
}
