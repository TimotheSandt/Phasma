package com.phasma.launcher.wallpaper

import com.phasma.launcher.core.data.entity.WallpaperEntity

/**
 * Which wallpaper the lock screen shows (T-128): the home's while it is shared (the default), else
 * its own; the home's again when its own one no longer exists. Pure, unit-tested.
 */
object LockWallpaper {
    fun resolve(shared: Boolean, lockId: Int?, activeId: Int?, wallpapers: List<WallpaperEntity>): WallpaperEntity? {
        val home = activeId?.let { id -> wallpapers.firstOrNull { it.id == id } }
        if (shared || lockId == null) return home
        return wallpapers.firstOrNull { it.id == lockId } ?: home
    }

    /**
     * The lock screen's previous own wallpaper to delete once [newId] replaces it (review #148):
     * none when there was none, when it is the new one, or when the home uses it ([activeId]).
     */
    fun replaced(previousId: Int?, newId: Int, activeId: Int?): Int? =
        previousId?.takeIf { it != newId && it != activeId }
}
