package com.phasma.launcher.core.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

/**
 * JVM check of the hand-written migrations (T-40) against the schemas Room exports in
 * `app/schemas/`: a v(N) database built from N.json, migrated with [Migrations], must have exactly
 * the tables, columns and indices of a fresh v(N+1) database built from (N+1).json, and keep its rows.
 *
 * Uses SQLite through JDBC instead of Android: Room's own open-time validation is covered by the
 * instrumented `MigrationInstrumentedTest` (device required).
 */
class MigrationsTest {

    private val schemaDir = File("schemas/com.phasma.launcher.core.data.AppDatabase")
    private val connections = mutableListOf<Connection>()

    @After
    fun tearDown() = connections.forEach(Connection::close)

    @Test
    fun `migrations cover every exported schema version`() {
        val versions = schemaDir.listFiles().orEmpty().mapNotNull { it.nameWithoutExtension.toIntOrNull() }.sorted()
        assertTrue("schemas found: $versions", versions.size >= 2 && versions.first() == 1)
        val steps = Migrations.ALL.map { it.startVersion to it.endVersion }
        assertEquals(versions.zipWithNext(), steps)
    }

    @Test
    fun `every migration produces the exported schema`() {
        for (migration in Migrations.ALL) {
            val migrated = createFromSchema(migration.startVersion)
            migrated.run(migration)
            val expected = createFromSchema(migration.endVersion)

            assertEquals("tables after ${migration.startVersion}→${migration.endVersion}", migrated.tables(), expected.tables())
            for (table in expected.tables()) {
                assertEquals("columns of $table", expected.columns(table), migrated.columns(table))
                assertEquals("indices of $table", expected.indices(table), migrated.indices(table))
            }
        }
    }

    @Test
    fun `migration 1 to 2 keeps existing widgets and adds an empty widget_data table`() {
        val db = createFromSchema(1)
        db.createStatement().use {
            it.execute(
                "INSERT INTO widgets (widgetId, type, appWidgetId, jsonConfigPath, depthLayerIndex, pageId, x, y, width, height) " +
                    "VALUES ('w1', 'JSON', -1, 'widgets/f1.json', 0, 'p0', 0.0, 0.0, 2, 2)",
            )
        }

        db.run(Migrations.MIGRATION_1_2)

        db.createStatement().use { st ->
            st.executeQuery("SELECT widgetId, jsonConfigPath FROM widgets").use { rs ->
                assertTrue(rs.next())
                assertEquals("w1", rs.getString(1))
                assertEquals("widgets/f1.json", rs.getString(2))
            }
            st.executeQuery("SELECT COUNT(*) FROM widget_data").use { rs ->
                rs.next()
                assertEquals(0, rs.getInt(1))
            }
            st.execute("INSERT INTO widget_data (widgetId, valuesJson, fetchedAt, lastAttemptAt, lastError) VALUES ('w1', '{}', NULL, 0, NULL)")
        }
    }

    @Test
    fun `migration 2 to 3 keeps widgets and adds an empty home_apps table with one app per cell`() {
        val db = createFromSchema(2)
        db.createStatement().use {
            it.execute(
                "INSERT INTO widgets (widgetId, type, appWidgetId, jsonConfigPath, depthLayerIndex, pageId, x, y, width, height) " +
                    "VALUES ('w1', 'SYSTEM', 7, NULL, 0, 'home:0', 0.0, 0.0, 2, 2)",
            )
            it.execute("INSERT INTO widget_data (widgetId, valuesJson, fetchedAt, lastAttemptAt, lastError) VALUES ('w1', '{}', NULL, 0, NULL)")
        }

        db.run(Migrations.MIGRATION_2_3)

        db.createStatement().use { st ->
            st.executeQuery("SELECT COUNT(*) FROM widgets").use { rs -> rs.next(); assertEquals(1, rs.getInt(1)) }
            st.executeQuery("SELECT COUNT(*) FROM widget_data").use { rs -> rs.next(); assertEquals(1, rs.getInt(1)) }
            st.executeQuery("SELECT COUNT(*) FROM home_apps").use { rs -> rs.next(); assertEquals(0, rs.getInt(1)) }
            st.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY) VALUES (0, 'a', 'a.Main', 1, 2)")
            st.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY) VALUES (1, 'a', 'a.Main', 1, 2)")
            val duplicate = runCatching {
                st.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY) VALUES (0, 'b', 'b.Main', 1, 2)")
            }
            assertTrue("two apps in one cell must be refused", duplicate.isFailure)
        }
    }

    @Test
    fun `migration 3 to 4 adds 1 x 1 spans and moves apps under the rows their page's widgets used`() {
        val db = createFromSchema(3)
        db.createStatement().use { st ->
            fun widget(id: String, type: String, page: String, y: Double, height: Int) = st.execute(
                "INSERT INTO widgets (widgetId, type, appWidgetId, jsonConfigPath, depthLayerIndex, pageId, x, y, width, height) " +
                    "VALUES ('$id', '$type', 1, NULL, 0, '$page', 0.0, $y, 2, $height)",
            )
            widget("w1", "SYSTEM", "home:0", 0.0, 2)
            widget("w2", "JSON", "home:0", 2.0, 1) // lowest widget of page 0: rows 0 to 2 used
            widget("w3", "JSON", "home:1", 0.0, 3)
            widget("sdk", "SDK", "home:2", 0.0, 4) // SDK widgets were not drawn: no shift
            fun app(id: Int, page: Int, x: Int, y: Int) = st.execute(
                "INSERT INTO home_apps (id, page, packageName, className, cellX, cellY) VALUES ($id, $page, 'p$id', 'p$id.Main', $x, $y)",
            )
            // Rows 0 to 3 on page 0: a shift by 3 passes over occupied cells (index dropped meanwhile).
            app(1, 0, 0, 0); app(2, 0, 1, 0); app(3, 0, 0, 3); app(4, 0, 3, 4)
            app(5, 1, 2, 1)
            app(6, 2, 0, 0)
            app(7, 5, 1, 1) // page without widgets
        }

        db.run(Migrations.MIGRATION_3_4)

        val rows = db.query("SELECT id, page, cellX, cellY, spanX, spanY FROM home_apps ORDER BY id")
        assertEquals(
            listOf(
                listOf("1", "0", "0", "3", "1", "1"),
                listOf("2", "0", "1", "3", "1", "1"),
                listOf("3", "0", "0", "6", "1", "1"),
                listOf("4", "0", "3", "7", "1", "1"),
                listOf("5", "1", "2", "4", "1", "1"),
                listOf("6", "2", "0", "0", "1", "1"),
                listOf("7", "5", "1", "1", "1", "1"),
            ),
            rows,
        )
        db.createStatement().use { st ->
            st.executeQuery("SELECT COUNT(*) FROM widgets").use { rs -> rs.next(); assertEquals(4, rs.getInt(1)) }
            val duplicate = runCatching {
                st.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY) VALUES (0, 'b', 'b.Main', 0, 3)")
            }
            assertTrue("the unique cell index is back", duplicate.isFailure)
            st.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY) VALUES (0, 'b', 'b.Main', 2, 0)")
        }
        assertEquals(listOf(listOf("1", "1")), db.query("SELECT spanX, spanY FROM home_apps WHERE packageName = 'b'"))
    }

    private fun schema(version: Int): JsonObject =
        JsonParser.parseString(File(schemaDir, "$version.json").readText()).asJsonObject.getAsJsonObject("database")

    /** Builds a database exactly as Room would for [version], from its exported schema. */
    private fun createFromSchema(version: Int): Connection {
        val connection = DriverManager.getConnection("jdbc:sqlite::memory:").also(connections::add)
        val db = schema(version)
        connection.createStatement().use { st ->
            for (entity in db.getAsJsonArray("entities").map { it.asJsonObject }) {
                val table = entity.get("tableName").asString
                st.execute(entity.get("createSql").asString.replace("\${TABLE_NAME}", table))
                entity.getAsJsonArray("indices")?.forEach { index ->
                    st.execute(index.asJsonObject.get("createSql").asString.replace("\${TABLE_NAME}", table))
                }
            }
            db.getAsJsonArray("setupQueries")?.forEach { st.execute(it.asString) }
        }
        return connection
    }

    /** Runs a Room [Migration] on a JDBC connection: only `execSQL` is supported. */
    private fun Connection.run(migration: Migration) {
        val connection = this
        val db = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            require(method.name == "execSQL" && args?.size == 1) { "Unsupported in JVM migration test: ${method.name}" }
            connection.createStatement().use { it.execute(args!![0] as String) }
            null
        } as SupportSQLiteDatabase
        migration.migrate(db)
    }

    private fun Connection.tables(): Set<String> = query(
        "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'",
    ).mapNotNull { it.single() }.toSet()

    private fun Connection.columns(table: String): List<List<String?>> = query("PRAGMA table_info(`$table`)")

    private fun Connection.indices(table: String): List<List<String?>> =
        query("PRAGMA index_list(`$table`)").map { index ->
            val name = index[1]!!
            index.drop(1) + query("PRAGMA index_info(`$name`)").map { it.joinToString(":") }
        }.sortedBy { it.first() }

    private fun Connection.query(sql: String): List<List<String?>> = createStatement().use { st ->
        st.executeQuery(sql).use { rs ->
            val columns = rs.metaData.columnCount
            buildList {
                while (rs.next()) add((1..columns).map { rs.getString(it) })
            }
        }
    }
}
