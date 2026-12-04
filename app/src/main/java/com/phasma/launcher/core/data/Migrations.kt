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

    /**
     * v4 → v5 (T-51 / T-52): `screen_states` gets `displayMode` and `priority`; `suspended_states`
     * gets `position`, numbered from the old order (`suspendedAt`, then `screenStateId`) so an
     * existing left stack keeps its order.
     */
    val SQL_4_5: List<String> = listOf(
        "ALTER TABLE `screen_states` ADD COLUMN `displayMode` TEXT NOT NULL DEFAULT 'FULL_REPLACE'",
        "ALTER TABLE `screen_states` ADD COLUMN `priority` INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE `suspended_states` ADD COLUMN `position` INTEGER NOT NULL DEFAULT 0",
        "UPDATE `suspended_states` SET `position` = (SELECT COUNT(*) FROM `suspended_states` AS `s` " +
            "WHERE `s`.`suspendedAt` < `suspended_states`.`suspendedAt` OR (`s`.`suspendedAt` = `suspended_states`.`suspendedAt` " +
            "AND `s`.`screenStateId` < `suspended_states`.`screenStateId`))",
    )

    val MIGRATION_4_5: Migration = sqlMigration(4, 5, SQL_4_5)

    /** Id of the Default State created by [MIGRATION_5_6] when there was none. */
    const val PRINCIPAL_DEFAULT_STATE_ID = "principal"

    /**
     * v5 → v6 (T-50, QUESTIONS.md Q-20): home apps belong to a Default State.
     * 1. If there is no Default State, « Principal » is created, active (`id` [PRINCIPAL_DEFAULT_STATE_ID]).
     *    If there are some but none is active, the first one (`orderIndex`) becomes active.
     * 2. `home_apps` is rebuilt with `defaultStateId` (SQLite cannot change a unique index in place):
     *    every existing app goes to the active Default State, same page, cell and span (`spanX`,
     *    `spanY`, added by [MIGRATION_3_4]). No app is lost.
     * 3. `suspended_states` gets `badgePending` (0: no badge pending), for the badge of T-48 (Q-19).
     */
    val SQL_5_6: List<String> = listOf(
        "ALTER TABLE `suspended_states` ADD COLUMN `badgePending` INTEGER NOT NULL DEFAULT 0",
        "INSERT INTO `default_states` (`id`, `name`, `wallpaperId`, `isActive`, `pageLayoutJson`, `dockAppsJson`, " +
            "`globalPageIds`, `orderIndex`) SELECT '$PRINCIPAL_DEFAULT_STATE_ID', 'Principal', 0, 1, '[]', '[]', '[]', 0 " +
            "WHERE NOT EXISTS (SELECT 1 FROM `default_states`)",
        "UPDATE `default_states` SET `isActive` = 1 WHERE `id` = (SELECT `id` FROM `default_states` " +
            "ORDER BY `orderIndex`, `id` LIMIT 1) AND NOT EXISTS (SELECT 1 FROM `default_states` WHERE `isActive` = 1)",
        "CREATE TABLE IF NOT EXISTS `home_apps_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`page` INTEGER NOT NULL, `packageName` TEXT NOT NULL, `className` TEXT NOT NULL, " +
            "`cellX` INTEGER NOT NULL, `cellY` INTEGER NOT NULL, `defaultStateId` TEXT NOT NULL, " +
            "`spanX` INTEGER NOT NULL DEFAULT 1, `spanY` INTEGER NOT NULL DEFAULT 1)",
        "INSERT INTO `home_apps_new` (`id`, `page`, `packageName`, `className`, `cellX`, `cellY`, `defaultStateId`, " +
            "`spanX`, `spanY`) SELECT `id`, `page`, `packageName`, `className`, `cellX`, `cellY`, (SELECT `id` " +
            "FROM `default_states` WHERE `isActive` = 1 ORDER BY `orderIndex`, `id` LIMIT 1), `spanX`, `spanY` " +
            "FROM `home_apps`",
        "DROP TABLE `home_apps`",
        "ALTER TABLE `home_apps_new` RENAME TO `home_apps`",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_home_apps_defaultStateId_page_cellX_cellY` " +
            "ON `home_apps` (`defaultStateId`, `page`, `cellX`, `cellY`)",
    )

    val MIGRATION_5_6: Migration = sqlMigration(5, 6, SQL_5_6)

    /**
     * v6 → v7 (T-73, QUESTIONS.md Q-34): favorite widget groups. Two new empty tables,
     * `favorite_groups` and `favorite_widgets` (index on `groupId`); nothing existing changes.
     */
    val SQL_6_7: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS `favorite_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`name` TEXT NOT NULL, `position` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `favorite_widgets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`groupId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `kind` TEXT NOT NULL, `ref` TEXT NOT NULL, " +
            "`label` TEXT NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `jsonText` TEXT)",
        "CREATE INDEX IF NOT EXISTS `index_favorite_widgets_groupId` ON `favorite_widgets` (`groupId`)",
    )

    val MIGRATION_6_7: Migration = sqlMigration(6, 7, SQL_6_7)

    /**
     * v7 → v8 (T-70, QUESTIONS.md Q-14 / Q-36): categories of the app drawer. Two new empty
     * tables, `app_categories` and `app_category_overrides` (index on `categoryId`); nothing
     * existing changes. The default categories are written by the launcher on first use
     * (`AppCategoryRepository`), the same way for a fresh install and an update.
     */
    val SQL_7_8: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS `app_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`name` TEXT NOT NULL, `position` INTEGER NOT NULL, `builtInKey` TEXT)",
        "CREATE TABLE IF NOT EXISTS `app_category_overrides` (`packageName` TEXT NOT NULL, " +
            "`categoryId` INTEGER NOT NULL, `label` TEXT NOT NULL, `androidCategory` INTEGER NOT NULL, " +
            "PRIMARY KEY(`packageName`))",
        "CREATE INDEX IF NOT EXISTS `index_app_category_overrides_categoryId` ON `app_category_overrides` (`categoryId`)",
    )

    val MIGRATION_7_8: Migration = sqlMigration(7, 8, SQL_7_8)

    /**
     * v8 → v9 (T-110, QUESTIONS.md Q-52): a Screen State may impose the launcher's style. One
     * nullable column, `screen_states.launcherStyle` (a `LauncherStyle` name); NULL, the value of
     * every existing state, keeps the global style.
     */
    val SQL_8_9: List<String> = listOf(
        "ALTER TABLE `screen_states` ADD COLUMN `launcherStyle` TEXT",
    )

    val MIGRATION_8_9: Migration = sqlMigration(8, 9, SQL_8_9)

    /** Every migration, in order. Register them all in `DatabaseModule`. */
    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
        MIGRATION_8_9,
    )

    private fun sqlMigration(from: Int, to: Int, statements: List<String>) = object : Migration(from, to) {
        override fun migrate(db: SupportSQLiteDatabase) {
            statements.forEach(db::execSQL)
        }
    }
}
