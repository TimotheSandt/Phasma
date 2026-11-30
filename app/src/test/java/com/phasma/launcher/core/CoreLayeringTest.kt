package com.phasma.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** `core` is the bottom layer (CLAUDE.md, module graph): it must not import any feature package. */
class CoreLayeringTest {

    private val featurePackages = listOf("aod", "launcher", "lockscreen", "screenstates", "settings", "wallpaper", "widgets")
    private val forbidden = Regex("^import\\s+com\\.phasma\\.launcher\\.(${featurePackages.joinToString("|")})\\b")

    @Test
    fun `core does not depend on feature packages`() {
        val coreDir = File("src/main/java/com/phasma/launcher/core")
        val violations = coreDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().filter { forbidden.containsMatchIn(it.trim()) }
                    .map { "${file.relativeTo(coreDir)}: ${it.trim()}" }
            }
            .toList()
        assertEquals("core imports feature packages", emptyList<String>(), violations)
    }
}
