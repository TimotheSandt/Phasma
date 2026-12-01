package com.phasma.launcher.core.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Hand-written Room migrations (T-40). Never use fallbackToDestructiveMigration.
 *
 * Each migration's SQL must produce exactly the table described by the exported schema
 * (`app/schemas/.../N.json`): `MigrationsTest` checks it on the JVM.
 */
object Migrations {

    /** v1 → v2: adds `widget_data` (last values fetched for JSON widgets). */
    val SQL_1_2: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS `widget_data` (`widgetId` TEXT NOT NULL, `valuesJson` TEXT NOT NULL, " +
            "`fetchedAt` INTEGER, `lastAttemptAt` INTEGER NOT NULL, `lastError` TEXT, PRIMARY KEY(`widgetId`))",
    )

    val MIGRATION_1_2: Migration = sqlMigration(1, 2, SQL_1_2)

    /**
     * v2 → v3: adds `home_apps` (apps pinned on the home pages, T-69), empty: nothing is pinned
     * on its own, the empty pages show how to add apps (QUESTIONS.md Q-13).
     */
    val SQL_2_3: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS `home_apps` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`page` INTEGER NOT NULL, `packageName` TEXT NOT NULL, `className` TEXT NOT NULL, " +
            "`cellX` INTEGER NOT NULL, `cellY` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_home_apps_page_cellX_cellY` ON `home_apps` (`page`, `cellX`, `cellY`)",
    )

    val MIGRATION_2_3: Migration = sqlMigration(2, 3, SQL_2_3)

    /**
     * v3 → v4: one grid per home page for widgets and apps (QUESTIONS.md Q-10, Q-22).
     * Adds the span of a pinned app (`spanX`, `spanY`, 1 × 1), and moves every pinned app down
     * by the rows its page's widgets used: the apps were drawn under the widget zone, which was
     * as high as its lowest widget (system and JSON widgets; SDK widgets were not drawn). Cells
     * keep their column and their order, nothing is deleted. The unique cell index is dropped
     * during the shift (SQLite checks it row by row) and created again.
     */
    val SQL_3_4: List<String> = listOf(
        "ALTER TABLE `home_apps` ADD COLUMN `spanX` INTEGER NOT NULL DEFAULT 1",
        "ALTER TABLE `home_apps` ADD COLUMN `spanY` INTEGER NOT NULL DEFAULT 1",
        "DROP INDEX IF EXISTS `index_home_apps_page_cellX_cellY`",
        "UPDATE `home_apps` SET `cellY` = `cellY` + COALESCE((SELECT MAX(CAST(ROUND(w.`y`) AS INTEGER) + w.`height`) " +
            "FROM `widgets` w WHERE w.`pageId` = 'home:' || `home_apps`.`page` AND w.`type` IN ('SYSTEM', 'JSON')), 0)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_home_apps_page_cellX_cellY` ON `home_apps` (`page`, `cellX`, `cellY`)",
    )

    val MIGRATION_3_4: Migration = sqlMigration(3, 4, SQL_3_4)

    /** Every migration, in order. Register them all in `DatabaseModule`. */
    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)

    private fun sqlMigration(from: Int, to: Int, statements: List<String>) = object : Migration(from, to) {
        override fun migrate(db: SupportSQLiteDatabase) {
            statements.forEach(db::execSQL)
        }
    }
}
