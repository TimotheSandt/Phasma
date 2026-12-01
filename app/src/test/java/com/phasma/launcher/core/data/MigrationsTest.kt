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
    fun `migration 3 to 4 keeps screen states and numbers the suspended stack in its old order`() {
        val db = createFromSchema(3)
        db.createStatement().use {
            it.execute(
                "INSERT INTO screen_states (id, name, wallpaperId, lockScreenOnSuspend, accentColor, triggerJson, pagesJson, widgetsJson) " +
                    "VALUES ('f1', 'F1', 0, 'REVERT_TO_DEFAULT', 0, '{}', '[]', '[]')",
            )
            it.execute("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive) VALUES ('c', 300, 1)")
            it.execute("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive) VALUES ('b', 100, 0)")
            it.execute("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive) VALUES ('a', 100, 1)")
        }

        db.run(Migrations.MIGRATION_3_4)

        assertEquals(listOf(listOf("f1", "FULL_REPLACE", "0")), db.query("SELECT id, displayMode, priority FROM screen_states"))
        assertEquals(
            listOf(listOf("a", "0", "1"), listOf("b", "1", "0"), listOf("c", "2", "1")),
            db.query("SELECT screenStateId, position, eventStillActive FROM suspended_states ORDER BY position"),
        )
    }

    @Test
    fun `migration 4 to 5 creates Principal and gives it every existing app`() {
        val db = createFromSchema(4)
        db.createStatement().use {
            it.execute("INSERT INTO home_apps (id, page, packageName, className, cellX, cellY) VALUES (1, 0, 'maps', 'maps.Main', 0, 0)")
            it.execute("INSERT INTO home_apps (id, page, packageName, className, cellX, cellY) VALUES (5, 2, 'mail', 'mail.Main', 3, 4)")
        }

        db.run(Migrations.MIGRATION_4_5)

        assertEquals(
            listOf(listOf("principal", "Principal", "1", "0")),
            db.query("SELECT id, name, isActive, orderIndex FROM default_states"),
        )
        assertEquals(
            listOf(listOf("1", "0", "maps", "0", "0", "principal"), listOf("5", "2", "mail", "3", "4", "principal")),
            db.query("SELECT id, page, packageName, cellX, cellY, defaultStateId FROM home_apps ORDER BY id"),
        )
        db.createStatement().use { st ->
            // Same cell in another Default State is allowed, twice in the same one is not.
            st.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY, defaultStateId) VALUES (0, 'b', 'b.Main', 0, 0, 'other')")
            val duplicate = runCatching {
                st.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY, defaultStateId) VALUES (0, 'c', 'c.Main', 0, 0, 'principal')")
            }
            assertTrue("two apps in one cell of one Default State must be refused", duplicate.isFailure)
            // New ids keep going after the old ones (AUTOINCREMENT kept).
            assertEquals(listOf(listOf("6")), db.query("SELECT MAX(id) FROM home_apps"))
        }
    }

    @Test
    fun `migration 4 to 5 keeps the suspended stack with no badge pending`() {
        val db = createFromSchema(4)
        db.createStatement().use {
            it.execute("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive, position) VALUES ('f1', 100, 1, 0)")
        }

        db.run(Migrations.MIGRATION_4_5)

        assertEquals(
            listOf(listOf("f1", "100", "1", "0", "0")),
            db.query("SELECT screenStateId, suspendedAt, eventStillActive, position, badgePending FROM suspended_states"),
        )
        db.createStatement().use { it.execute("UPDATE suspended_states SET badgePending = 1 WHERE screenStateId = 'f1'") }
        assertEquals(listOf(listOf("1")), db.query("SELECT badgePending FROM suspended_states"))
    }

    @Test
    fun `migration 4 to 5 keeps existing Default States and gives the apps to the active one`() {
        val db = createFromSchema(4)
        db.createStatement().use {
            it.execute("INSERT INTO default_states (id, name, wallpaperId, isActive, pageLayoutJson, dockAppsJson, globalPageIds, orderIndex) VALUES ('a', 'A', 0, 0, '[]', '[]', '[]', 0)")
            it.execute("INSERT INTO default_states (id, name, wallpaperId, isActive, pageLayoutJson, dockAppsJson, globalPageIds, orderIndex) VALUES ('b', 'B', 0, 1, '[]', '[]', '[]', 1)")
            it.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY) VALUES (1, 'maps', 'maps.Main', 2, 3)")
        }

        db.run(Migrations.MIGRATION_4_5)

        assertEquals(listOf(listOf("a", "0"), listOf("b", "1")), db.query("SELECT id, isActive FROM default_states ORDER BY id"))
        assertEquals(listOf(listOf("maps", "b")), db.query("SELECT packageName, defaultStateId FROM home_apps"))
    }

    @Test
    fun `migration 4 to 5 activates the first Default State when none is active`() {
        val db = createFromSchema(4)
        db.createStatement().use {
            it.execute("INSERT INTO default_states (id, name, wallpaperId, isActive, pageLayoutJson, dockAppsJson, globalPageIds, orderIndex) VALUES ('z', 'Z', 0, 0, '[]', '[]', '[]', 3)")
            it.execute("INSERT INTO default_states (id, name, wallpaperId, isActive, pageLayoutJson, dockAppsJson, globalPageIds, orderIndex) VALUES ('y', 'Y', 0, 0, '[]', '[]', '[]', 1)")
            it.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY) VALUES (0, 'maps', 'maps.Main', 0, 0)")
        }

        db.run(Migrations.MIGRATION_4_5)

        assertEquals(listOf(listOf("y", "1"), listOf("z", "0")), db.query("SELECT id, isActive FROM default_states ORDER BY id"))
        assertEquals(listOf(listOf("y")), db.query("SELECT defaultStateId FROM home_apps"))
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
