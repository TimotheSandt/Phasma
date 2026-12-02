package com.phasma.launcher.widgets

/**
 * Number of home pages that currently exist, owned by the launcher layer (`HomePageSettings`,
 * bound in `launcher/di/LauncherModule.kt`): `widgets` cannot import `launcher`.
 * Every widget add checks its page against it under [WidgetPlacementLock], which a reduction of
 * the page count also holds until the new count is saved: a widget is never stored on a page
 * that is no longer shown.
 */
fun interface WidgetPageBounds {
    suspend fun homePageCount(): Int

    /**
     * True when widgets can go on page [pageIndex]: a home page, or a page the launcher adds
     * (the page of a Screen State, T-81, overridden by the launcher).
     */
    suspend fun exists(pageIndex: Int): Boolean = pageIndex in 0 until homePageCount()
}
