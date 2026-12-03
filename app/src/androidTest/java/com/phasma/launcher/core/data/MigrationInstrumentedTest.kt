package com.phasma.launcher.core.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Room's own validation of the hand-written migrations (T-40), on a device or emulator:
 * `runMigrationsAndValidate` fails if the migrated schema differs from the exported one.
 */
@RunWith(AndroidJUnit4::class)
class MigrationInstrumentedTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun migrate1To2() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            db.execSQL(
                "INSERT INTO widgets (widgetId, type, appWidgetId, jsonConfigPath, depthLayerIndex, pageId, x, y, width, height) " +
                    "VALUES ('w1', 'JSON', -1, 'f1.json', 0, 'p0', 0.0, 0.0, 2, 2)",
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 2, true, Migrations.MIGRATION_1_2).use { db ->
            db.query("SELECT widgetId FROM widgets").use { cursor ->
                assertEquals(1, cursor.count)
            }
        }
    }

    @Test
    fun migrate2To3() {
        helper.createDatabase(DB_NAME, 2).use { db ->
            db.execSQL(
                "INSERT INTO widgets (widgetId, type, appWidgetId, jsonConfigPath, depthLayerIndex, pageId, x, y, width, height) " +
                    "VALUES ('w1', 'SYSTEM', 7, NULL, 0, 'home:0', 0.0, 0.0, 2, 2)",
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 3, true, Migrations.MIGRATION_2_3).use { db ->
            db.query("SELECT widgetId FROM widgets").use { cursor -> assertEquals(1, cursor.count) }
            db.query("SELECT id FROM home_apps").use { cursor -> assertEquals(0, cursor.count) }
        }
    }

    @Test
    fun migrate3To4() {
        helper.createDatabase(DB_NAME, 3).use { db ->
            db.execSQL(
                "INSERT INTO widgets (widgetId, type, appWidgetId, jsonConfigPath, depthLayerIndex, pageId, x, y, width, height) " +
                    "VALUES ('w1', 'SYSTEM', 7, NULL, 0, 'home:0', 0.0, 0.0, 2, 2)",
            )
            db.execSQL("INSERT INTO home_apps (id, page, packageName, className, cellX, cellY) VALUES (1, 0, 'a', 'a.Main', 0, 0)")
            db.execSQL("INSERT INTO home_apps (id, page, packageName, className, cellX, cellY) VALUES (2, 0, 'b', 'b.Main', 0, 2)")
        }

        helper.runMigrationsAndValidate(DB_NAME, 4, true, Migrations.MIGRATION_3_4).use { db ->
            db.query("SELECT cellY, spanX, spanY FROM home_apps ORDER BY id").use { cursor ->
                assertEquals(2, cursor.count)
                cursor.moveToFirst()
                assertEquals(listOf(2, 1, 1), listOf(cursor.getInt(0), cursor.getInt(1), cursor.getInt(2)))
                cursor.moveToNext()
                assertEquals(4, cursor.getInt(0))
            }
        }
    }

    @Test
    fun migrate4To5() {
        helper.createDatabase(DB_NAME, 4).use { db ->
            db.execSQL(
                "INSERT INTO screen_states (id, name, wallpaperId, lockScreenOnSuspend, accentColor, triggerJson, pagesJson, widgetsJson) " +
                    "VALUES ('f1', 'F1', 0, 'REVERT_TO_DEFAULT', 0, '{}', '[]', '[]')",
            )
            db.execSQL("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive) VALUES ('f1', 100, 1)")
        }

        helper.runMigrationsAndValidate(DB_NAME, 5, true, Migrations.MIGRATION_4_5).use { db ->
            db.query("SELECT displayMode, priority FROM screen_states").use { cursor ->
                cursor.moveToFirst()
                assertEquals("FULL_REPLACE", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
            }
            db.query("SELECT position FROM suspended_states").use { cursor -> assertEquals(1, cursor.count) }
        }
    }

    @Test
    fun migrate5To6() {
        helper.createDatabase(DB_NAME, 5).use { db ->
            db.execSQL(
                "INSERT INTO home_apps (page, packageName, className, cellX, cellY, spanX, spanY) VALUES (0, 'maps', 'maps.Main', 0, 0, 2, 2)",
            )
            db.execSQL("INSERT INTO suspended_states (screenStateId, suspendedAt, eventStillActive, position) VALUES ('f1', 100, 1, 0)")
        }

        helper.runMigrationsAndValidate(DB_NAME, 6, true, Migrations.MIGRATION_5_6).use { db ->
            db.query("SELECT defaultStateId, spanX, spanY FROM home_apps").use { cursor ->
                cursor.moveToFirst()
                assertEquals(Migrations.PRINCIPAL_DEFAULT_STATE_ID, cursor.getString(0))
                assertEquals(listOf(2, 2), listOf(cursor.getInt(1), cursor.getInt(2)))
            }
            db.query("SELECT badgePending FROM suspended_states").use { cursor ->
                cursor.moveToFirst()
                assertEquals(0, cursor.getInt(0))
            }
            db.query("SELECT name FROM default_states WHERE isActive = 1").use { cursor ->
                cursor.moveToFirst()
                assertEquals("Principal", cursor.getString(0))
            }
        }
    }

    @Test
    fun migrate6To7() {
        helper.createDatabase(DB_NAME, 6).use { db ->
            db.execSQL(
                "INSERT INTO widgets (widgetId, type, appWidgetId, jsonConfigPath, depthLayerIndex, pageId, x, y, width, height) " +
                    "VALUES ('official-f1-a', 'OFFICIAL', -1, NULL, 0, 'home:1', 0.0, 0.0, 4, 3)",
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 7, true, Migrations.MIGRATION_6_7).use { db ->
            db.query("SELECT widgetId FROM widgets").use { cursor -> assertEquals(1, cursor.count) }
            db.query("SELECT id FROM favorite_groups").use { cursor -> assertEquals(0, cursor.count) }
            db.execSQL("INSERT INTO favorite_groups (name, position) VALUES ('Course', 0)")
            db.execSQL(
                "INSERT INTO favorite_widgets (groupId, position, kind, ref, label, width, height) " +
                    "VALUES (1, 0, 'OFFICIAL', 'f1', 'F1 en direct', 4, 3)",
            )
            db.query("SELECT ref FROM favorite_widgets WHERE groupId = 1").use { cursor -> assertEquals(1, cursor.count) }
        }
    }

    @Test
    fun migrate7To8() {
        helper.createDatabase(DB_NAME, 7).use { db ->
            db.execSQL("INSERT INTO favorite_groups (name, position) VALUES ('Course', 0)")
        }

        helper.runMigrationsAndValidate(DB_NAME, 8, true, Migrations.MIGRATION_7_8).use { db ->
            db.query("SELECT id FROM favorite_groups").use { cursor -> assertEquals(1, cursor.count) }
            db.query("SELECT id FROM app_categories").use { cursor -> assertEquals(0, cursor.count) }
            db.execSQL("INSERT INTO app_categories (name, position, builtInKey) VALUES ('Jeux', 0, 'GAMES')")
            db.execSQL(
                "INSERT INTO app_category_overrides (packageName, categoryId, label, androidCategory) " +
                    "VALUES ('com.acme.carnet', 1, 'Acme Carnet', -1)",
            )
            db.query("SELECT packageName FROM app_category_overrides WHERE categoryId = 1").use { cursor ->
                assertEquals(1, cursor.count)
            }
        }
    }

    @Test
    fun migrate8To9() {
        helper.createDatabase(DB_NAME, 8).use { db ->
            db.execSQL(
                "INSERT INTO screen_states (id, name, wallpaperId, lockScreenOnSuspend, accentColor, triggerJson, pagesJson, " +
                    "widgetsJson, displayMode, priority) VALUES ('sport', 'Sport', 0, 'REVERT_TO_DEFAULT', 4290479868, '{}', " +
                    "'[]', '[]', 'FULL_REPLACE', 3)",
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 9, true, Migrations.MIGRATION_8_9).use { db ->
            db.query("SELECT launcherStyle FROM screen_states WHERE id = 'sport'").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToFirst()
                assertTrue(cursor.isNull(0))
            }
        }
    }

    @Test
    fun migrate1To6() {
        helper.createDatabase(DB_NAME, 1).close()

        helper.runMigrationsAndValidate(DB_NAME, 6, true, *Migrations.ALL).close()
    }

    /** Every older version reaches the current one through the chain of [Migrations.ALL] (T-66). */
    @Test
    fun migrateEveryVersionToLatest() {
        for (from in 1 until LATEST) {
            val name = "$DB_NAME-from-$from"
            helper.createDatabase(name, from).close()
            helper.runMigrationsAndValidate(name, LATEST, true, *Migrations.ALL).close()
        }
    }

    /**
     * Room itself opens a database migrated from version 1, as the app does (`DatabaseModule`):
     * the identity hash matches and the rows written before the upgrade are still there.
     */
    @Test
    fun roomOpensDatabaseMigratedFromVersion1() {
        val name = "$DB_NAME-room"
        helper.createDatabase(name, 1).use { db ->
            db.execSQL(
                "INSERT INTO widgets (widgetId, type, appWidgetId, jsonConfigPath, depthLayerIndex, pageId, x, y, width, height) " +
                    "VALUES ('w1', 'JSON', -1, 'f1.json', 0, 'p0', 0.0, 0.0, 2, 2)",
            )
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(*Migrations.ALL)
            .build()
        try {
            runBlocking {
                // LATEST is copied by hand: fails when AppDatabase.version moves without it.
                assertEquals(LATEST, database.openHelper.readableDatabase.version)
                assertNotNull(database.widgetDao().getById("w1"))
                assertEquals(Migrations.PRINCIPAL_DEFAULT_STATE_ID, database.defaultStateDao().getActiveOnce()?.id)
            }
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    private companion object {
        const val DB_NAME = "migration-test"

        /** `AppDatabase.version` (checked by [roomOpensDatabaseMigratedFromVersion1]). */
        const val LATEST = 9
    }
}
