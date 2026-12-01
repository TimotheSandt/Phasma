package com.phasma.launcher.core.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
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

    private companion object {
        const val DB_NAME = "migration-test"
    }
}
