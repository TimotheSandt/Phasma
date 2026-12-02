package com.phasma.launcher.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-80: the edit bar keeps four actions; the 3D depth goes in the menu of "Fond d'écran". */
class HomeEditActionsTest {

    private val calls = mutableListOf<String>()

    private fun actions(screenStates: Boolean = true, depth: Boolean = false) = homeEditActions(
        onSettings = { calls += "settings" },
        onScreenStates = if (screenStates) ({ calls += "states" }) else null,
        onAddWidget = { calls += "widget" },
        onWallpaper = { calls += "wallpaper" },
        depthAction = if (depth) ("Activer la profondeur 3D" to { calls += "depth" }) else null,
    )

    @Test
    fun `four actions in order, nothing else`() {
        assertEquals(listOf("Réglages", "Screen States", "Widget", "Fond d'écran"), actions().map { it.description })
        actions().forEach { it.onClick() }
        assertEquals(listOf("settings", "states", "widget", "wallpaper"), calls)
    }

    @Test
    fun `without the Screen States editor the bar has three actions`() {
        assertEquals(listOf("Réglages", "Widget", "Fond d'écran"), actions(screenStates = false).map { it.description })
    }

    @Test
    fun `the wallpaper opens a menu only while the depth model needs an action`() {
        assertTrue(actions(depth = false).all { it.menu.isEmpty() })
        val wallpaper = actions(depth = true).last()
        assertEquals(listOf("Changer le fond d'écran", "Activer la profondeur 3D"), wallpaper.menu.map { it.first })
        wallpaper.menu.forEach { it.second() }
        assertEquals(listOf("wallpaper", "depth"), calls)
    }
}
