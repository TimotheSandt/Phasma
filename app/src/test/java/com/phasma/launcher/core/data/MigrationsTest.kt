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

    @Test
    fun `migration 4 to 5 keeps screen states and numbers the suspended stack in its old order`() {
        val db = createFromSchema(4)
        db.createStatement().use {
            it.execute(
                "INSERT INTO screen_states (id, name, wallpaperId, lockScreenOnSuspend, accentColor, triggerJson, pagesJson, widgetsJson) " +
                    "VALUES ('f1', 'F1', 0, 'REVERT_TO_DEFAULT', 0, '{}', '[]', '[]')",
            )
            it.execute("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive) VALUES ('c', 300, 1)")
            it.execute("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive) VALUES ('b', 100, 0)")
            it.execute("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive) VALUES ('a', 100, 1)")
        }

        db.run(Migrations.MIGRATION_4_5)

        assertEquals(listOf(listOf("f1", "FULL_REPLACE", "0")), db.query("SELECT id, displayMode, priority FROM screen_states"))
        assertEquals(
            listOf(listOf("a", "0", "1"), listOf("b", "1", "0"), listOf("c", "2", "1")),
            db.query("SELECT screenStateId, position, eventStillActive FROM suspended_states ORDER BY position"),
        )
    }

    @Test
    fun `migration 5 to 6 creates Principal and gives it every existing app with its size`() {
        val db = createFromSchema(5)
        db.createStatement().use {
            it.execute("INSERT INTO home_apps (id, page, packageName, className, cellX, cellY) VALUES (1, 0, 'maps', 'maps.Main', 0, 0)")
            it.execute(
                "INSERT INTO home_apps (id, page, packageName, className, cellX, cellY, spanX, spanY) VALUES (5, 2, 'mail', 'mail.Main', 3, 4, 2, 2)",
            )
        }

        db.run(Migrations.MIGRATION_5_6)

        assertEquals(
            listOf(listOf("principal", "Principal", "1", "0")),
            db.query("SELECT id, name, isActive, orderIndex FROM default_states"),
        )
        assertEquals(
            listOf(
                listOf("1", "0", "maps", "0", "0", "1", "1", "principal"),
                listOf("5", "2", "mail", "3", "4", "2", "2", "principal"),
            ),
            db.query("SELECT id, page, packageName, cellX, cellY, spanX, spanY, defaultStateId FROM home_apps ORDER BY id"),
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
        // A new row without a size is 1 × 1 (column default kept by the rebuild).
        assertEquals(listOf(listOf("1", "1")), db.query("SELECT spanX, spanY FROM home_apps WHERE packageName = 'b'"))
    }

    @Test
    fun `migration 5 to 6 keeps the suspended stack with no badge pending`() {
        val db = createFromSchema(5)
        db.createStatement().use {
            it.execute("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive, position) VALUES ('f1', 100, 1, 0)")
        }

        db.run(Migrations.MIGRATION_5_6)

        assertEquals(
            listOf(listOf("f1", "100", "1", "0", "0")),
            db.query("SELECT screenStateId, suspendedAt, eventStillActive, position, badgePending FROM suspended_states"),
        )
        db.createStatement().use { it.execute("UPDATE suspended_states SET badgePending = 1 WHERE screenStateId = 'f1'") }
        assertEquals(listOf(listOf("1")), db.query("SELECT badgePending FROM suspended_states"))
    }

    @Test
    fun `migration 5 to 6 keeps existing Default States and gives the apps to the active one`() {
        val db = createFromSchema(5)
        db.createStatement().use {
            it.execute("INSERT INTO default_states (id, name, wallpaperId, isActive, pageLayoutJson, dockAppsJson, globalPageIds, orderIndex) VALUES ('a', 'A', 0, 0, '[]', '[]', '[]', 0)")
            it.execute("INSERT INTO default_states (id, name, wallpaperId, isActive, pageLayoutJson, dockAppsJson, globalPageIds, orderIndex) VALUES ('b', 'B', 0, 1, '[]', '[]', '[]', 1)")
            it.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY) VALUES (1, 'maps', 'maps.Main', 2, 3)")
        }

        db.run(Migrations.MIGRATION_5_6)

        assertEquals(listOf(listOf("a", "0"), listOf("b", "1")), db.query("SELECT id, isActive FROM default_states ORDER BY id"))
        assertEquals(listOf(listOf("maps", "b")), db.query("SELECT packageName, defaultStateId FROM home_apps"))
    }

    @Test
    fun `migration 5 to 6 activates the first Default State when none is active`() {
        val db = createFromSchema(5)
        db.createStatement().use {
            it.execute("INSERT INTO default_states (id, name, wallpaperId, isActive, pageLayoutJson, dockAppsJson, globalPageIds, orderIndex) VALUES ('z', 'Z', 0, 0, '[]', '[]', '[]', 3)")
            it.execute("INSERT INTO default_states (id, name, wallpaperId, isActive, pageLayoutJson, dockAppsJson, globalPageIds, orderIndex) VALUES ('y', 'Y', 0, 0, '[]', '[]', '[]', 1)")
            it.execute("INSERT INTO home_apps (page, packageName, className, cellX, cellY) VALUES (0, 'maps', 'maps.Main', 0, 0)")
        }

        db.run(Migrations.MIGRATION_5_6)

        assertEquals(listOf(listOf("y", "1"), listOf("z", "0")), db.query("SELECT id, isActive FROM default_states ORDER BY id"))
        assertEquals(listOf(listOf("y")), db.query("SELECT defaultStateId FROM home_apps"))
    }

    @Test
    fun `chain 1 to 6 ends on the exported v6 schema`() {
        val migrated = createFromSchema(1)
        Migrations.ALL.filter { it.endVersion <= 6 }.forEach { migrated.run(it) }
        val expected = createFromSchema(6)

        assertEquals(expected.tables(), migrated.tables())
        for (table in expected.tables()) {
            assertEquals("columns of $table", expected.columns(table), migrated.columns(table))
            assertEquals("indices of $table", expected.indices(table), migrated.indices(table))
        }
    }

    @Test
    fun `chain 3 to 6 keeps the apps, their grid shift and their state stack`() {
        val db = createFromSchema(3)
        db.createStatement().use { st ->
            st.execute(
                "INSERT INTO widgets (widgetId, type, appWidgetId, jsonConfigPath, depthLayerIndex, pageId, x, y, width, height) " +
                    "VALUES ('w1', 'SYSTEM', 1, NULL, 0, 'home:0', 0.0, 0.0, 2, 2)",
            )
            st.execute("INSERT INTO home_apps (id, page, packageName, className, cellX, cellY) VALUES (1, 0, 'maps', 'maps.Main', 1, 0)")
            st.execute("INSERT INTO home_apps (id, page, packageName, className, cellX, cellY) VALUES (2, 1, 'mail', 'mail.Main', 0, 0)")
            st.execute("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive) VALUES ('b', 200, 1)")
            st.execute("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive) VALUES ('a', 100, 0)")
        }

        listOf(Migrations.MIGRATION_3_4, Migrations.MIGRATION_4_5, Migrations.MIGRATION_5_6).forEach { db.run(it) }

        assertEquals(
            listOf(listOf("1", "0", "1", "2", "1", "1", "principal"), listOf("2", "1", "0", "0", "1", "1", "principal")),
            db.query("SELECT id, page, cellX, cellY, spanX, spanY, defaultStateId FROM home_apps ORDER BY id"),
        )
        assertEquals(
            listOf(listOf("a", "0", "0"), listOf("b", "1", "0")),
            db.query("SELECT screenStateId, position, badgePending FROM suspended_states ORDER BY position"),
        )
    }

    @Test
    fun `chain 4 to 6 keeps the size of a resized app in the active Default State`() {
        val db = createFromSchema(4)
        db.createStatement().use {
            it.execute(
                "INSERT INTO home_apps (id, page, packageName, className, cellX, cellY, spanX, spanY) VALUES (3, 0, 'maps', 'maps.Main', 1, 2, 3, 3)",
            )
        }

        db.run(Migrations.MIGRATION_4_5)
        db.run(Migrations.MIGRATION_5_6)

        assertEquals(
            listOf(listOf("3", "1", "2", "3", "3", "principal")),
            db.query("SELECT id, cellX, cellY, spanX, spanY, defaultStateId FROM home_apps"),
        )
    }

    @Test
    fun `migration 6 to 7 keeps every row and adds empty favorite tables`() {
        val db = createFromSchema(6)
        db.createStatement().use { st ->
            st.execute(
                "INSERT INTO widgets (widgetId, type, appWidgetId, jsonConfigPath, depthLayerIndex, pageId, x, y, width, height) " +
                    "VALUES ('official-f1-a', 'OFFICIAL', -1, NULL, 0, 'home:1', 0.0, 0.0, 4, 3)",
            )
            st.execute(
                "INSERT INTO default_states (id, name, wallpaperId, isActive, pageLayoutJson, dockAppsJson, globalPageIds, orderIndex) " +
                    "VALUES ('principal', 'Principal', 0, 1, '[]', '[]', '[]', 0)",
            )
            st.execute(
                "INSERT INTO home_apps (id, page, packageName, className, cellX, cellY, defaultStateId, spanX, spanY) " +
                    "VALUES (1, 0, 'maps', 'maps.Main', 1, 2, 'principal', 2, 2)",
            )
        }

        db.run(Migrations.MIGRATION_6_7)

        assertEquals(listOf(listOf("official-f1-a", "OFFICIAL", "4", "3")), db.query("SELECT widgetId, type, width, height FROM widgets"))
        assertEquals(listOf(listOf("1", "2", "2", "principal")), db.query("SELECT id, spanX, spanY, defaultStateId FROM home_apps"))
        assertEquals(listOf(listOf("0")), db.query("SELECT COUNT(*) FROM favorite_groups"))
        assertEquals(listOf(listOf("0")), db.query("SELECT COUNT(*) FROM favorite_widgets"))
        db.createStatement().use { st ->
            st.execute("INSERT INTO favorite_groups (name, position) VALUES ('Course', 0)")
            st.execute(
                "INSERT INTO favorite_widgets (groupId, position, kind, ref, label, width, height, jsonText) " +
                    "VALUES (1, 0, 'OFFICIAL', 'f1', 'F1 en direct', 4, 3, NULL)",
            )
        }
        assertEquals(
            listOf(listOf("1", "Course", "f1", null)),
            db.query("SELECT g.id, g.name, w.ref, w.jsonText FROM favorite_groups g JOIN favorite_widgets w ON w.groupId = g.id"),
        )
    }

    @Test
    fun `chain 1 to 7 ends on the exported v7 schema`() {
        val migrated = createFromSchema(1)
        Migrations.ALL.filter { it.endVersion <= 7 }.forEach { migrated.run(it) }
        val expected = createFromSchema(7)

        assertEquals(expected.tables(), migrated.tables())
        for (table in expected.tables()) {
            assertEquals("columns of $table", expected.columns(table), migrated.columns(table))
            assertEquals("indices of $table", expected.indices(table), migrated.indices(table))
        }
    }

    @Test
    fun `migration 7 to 8 keeps every row and adds empty app category tables`() {
        val db = createFromSchema(7)
        db.createStatement().use { st ->
            st.execute(
                "INSERT INTO home_apps (id, page, packageName, className, cellX, cellY, defaultStateId, spanX, spanY) " +
                    "VALUES (1, 0, 'maps', 'maps.Main', 1, 2, 'principal', 1, 1)",
            )
            st.execute("INSERT INTO favorite_groups (name, position) VALUES ('Course', 0)")
        }

        db.run(Migrations.MIGRATION_7_8)

        assertEquals(listOf(listOf("1", "maps")), db.query("SELECT id, packageName FROM home_apps"))
        assertEquals(listOf(listOf("Course")), db.query("SELECT name FROM favorite_groups"))
        // Empty: the default categories are written by the launcher, not the migration.
        assertEquals(listOf(listOf("0")), db.query("SELECT COUNT(*) FROM app_categories"))
        assertEquals(listOf(listOf("0")), db.query("SELECT COUNT(*) FROM app_category_overrides"))
        db.createStatement().use { st ->
            st.execute("INSERT INTO app_categories (name, position, builtInKey) VALUES ('Jeux', 0, 'GAMES')")
            st.execute("INSERT INTO app_categories (name, position, builtInKey) VALUES ('Travail', 1, NULL)")
            st.execute(
                "INSERT INTO app_category_overrides (packageName, categoryId, label, androidCategory) " +
                    "VALUES ('com.acme.carnet', 2, 'Acme Carnet', -1)",
            )
            // One correction per package: a second one replaces it.
            st.execute(
                "INSERT OR REPLACE INTO app_category_overrides (packageName, categoryId, label, androidCategory) " +
                    "VALUES ('com.acme.carnet', 1, 'Acme Carnet', -1)",
            )
        }
        assertEquals(
            listOf(listOf("com.acme.carnet", "Jeux", "GAMES")),
            db.query("SELECT o.packageName, c.name, c.builtInKey FROM app_category_overrides o JOIN app_categories c ON c.id = o.categoryId"),
        )
    }

    @Test
    fun `chain 1 to 8 ends on the exported v8 schema`() {
        val migrated = createFromSchema(1)
        Migrations.ALL.filter { it.endVersion <= 8 }.forEach { migrated.run(it) }
        val expected = createFromSchema(8)

        assertEquals(expected.tables(), migrated.tables())
        for (table in expected.tables()) {
            assertEquals("columns of $table", expected.columns(table), migrated.columns(table))
            assertEquals("indices of $table", expected.indices(table), migrated.indices(table))
        }
    }

    @Test
    fun `migration 8 to 9 keeps every screen state with the global style`() {
        val db = createFromSchema(8)
        db.createStatement().use { st ->
            st.execute(
                "INSERT INTO screen_states (id, name, wallpaperId, lockScreenOnSuspend, accentColor, triggerJson, pagesJson, " +
                    "widgetsJson, displayMode, priority) VALUES ('sport', 'Sport', 0, 'REVERT_TO_DEFAULT', 4290479868, '{}', " +
                    "'[]', '[]', 'FULL_REPLACE', 3)",
            )
        }

        db.run(Migrations.MIGRATION_8_9)

        assertEquals(listOf(listOf("sport", "Sport", "3", null)), db.query("SELECT id, name, priority, launcherStyle FROM screen_states"))
        db.createStatement().use { st -> st.execute("UPDATE screen_states SET launcherStyle = 'STRATA' WHERE id = 'sport'") }
        assertEquals(listOf(listOf("STRATA")), db.query("SELECT launcherStyle FROM screen_states"))
    }

    @Test
    fun `chain 1 to 9 ends on the exported v9 schema`() {
        val migrated = createFromSchema(1)
        Migrations.ALL.forEach { migrated.run(it) }
        val expected = createFromSchema(9)

        assertEquals(expected.tables(), migrated.tables())
        for (table in expected.tables()) {
            assertEquals("columns of $table", expected.columns(table), migrated.columns(table))
            assertEquals("indices of $table", expected.indices(table), migrated.indices(table))
        }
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
