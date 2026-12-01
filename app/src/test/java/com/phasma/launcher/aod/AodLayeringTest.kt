package com.phasma.launcher.aod

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * `aod` sits below `widgets` and `screenstates` (docs/ARCHITECTURE.md, Layering rule: they may import
 * `aod`, never the reverse): it gets its
 * widgets through [AodWidgetSource], implemented in `screenstates`, and never imports them.
 */
class AodLayeringTest {

    private val forbidden = Regex("^import\\s+com\\.phasma\\.launcher\\.(widgets|screenstates|launcher|settings)\\b")

    @Test
    fun `aod imports neither widgets, screenstates, launcher nor settings`() {
        val dir = File("src/main/java/com/phasma/launcher/aod")
        val violations = dir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().filter { forbidden.containsMatchIn(it.trim()) }.map { "${file.name}: ${it.trim()}" }
            }
            .toList()
        assertEquals(emptyList<String>(), violations)
    }
}
