package com.phasma.launcher.wallpaper

import com.phasma.launcher.core.data.entity.WallpaperEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** T-128: the lock screen's own wallpaper, or the home's. */
class LockWallpaperTest {

    private val home = WallpaperEntity(id = 1, originalImagePath = "/w/home.jpg")
    private val lock = WallpaperEntity(id = 2, originalImagePath = "/w/lock.jpg")
    private val all = listOf(home, lock)

    @Test
    fun `shared by default, the lock screen shows the home's wallpaper`() {
        assertEquals(home, LockWallpaper.resolve(shared = true, lockId = 2, activeId = 1, wallpapers = all))
        assertEquals(home, LockWallpaper.resolve(shared = false, lockId = null, activeId = 1, wallpapers = all))
    }

    @Test
    fun `its own wallpaper when not shared`() {
        assertEquals(lock, LockWallpaper.resolve(shared = false, lockId = 2, activeId = 1, wallpapers = all))
    }

    @Test
    fun `back to the home's when its own one is gone, nothing without any`() {
        assertEquals(home, LockWallpaper.resolve(shared = false, lockId = 9, activeId = 1, wallpapers = all))
        assertNull(LockWallpaper.resolve(shared = false, lockId = 9, activeId = null, wallpapers = all))
    }
}
