package com.phasma.launcher.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** `launcher` is the top layer (docs/ARCHITECTURE.md, "Layering rule"): no other package may import it. */
class LauncherLayeringTest {

    private val forbidden = Regex("^import\\s+com\\.phasma\\.launcher\\.launcher\\b")

    @Test
    fun `no package imports launcher`() {
        val root = File("src/main/java/com/phasma/launcher")
        val launcherDir = File(root, "launcher")
        val violations = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && !it.startsWith(launcherDir) }
            .flatMap { file ->
                file.readLines().filter { forbidden.containsMatchIn(it.trim()) }
                    .map { "${file.relativeTo(root)}: ${it.trim()}" }
            }
            .toList()
        assertEquals("packages importing launcher", emptyList<String>(), violations)
    }

    @Test
    fun `the check actually scans sources`() {
        // Guard against a wrong working directory making the test above vacuously green.
        assertTrue(File("src/main/java/com/phasma/launcher/launcher/HomeScreen.kt").isFile)
    }
}
