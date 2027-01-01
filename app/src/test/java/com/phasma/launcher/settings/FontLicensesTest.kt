package com.phasma.launcher.settings

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** T-106: every shipped typeface has its OFL text in the APK's assets, and the font file is there. */
class FontLicensesTest {

    private fun main(path: String): File =
        listOf(File("../polices/src/main/$path"), File("polices/src/main/$path")).firstOrNull { it.exists() } ?: File("../polices/src/main/$path")

    @Test
    fun `each listed licence exists and is the Open Font License`() {
        FontLicenses.entries.forEach { (name, path) ->
            val file = main("assets/$path")
            assertTrue("$name: $file", file.isFile)
            assertTrue(name, file.readText().contains("SIL OPEN FONT LICENSE Version 1.1"))
        }
    }

    @Test
    fun `font files are shipped`() {
        listOf("doto.ttf", "space_mono_regular.ttf", "space_mono_bold.ttf").forEach {
            assertTrue(it, main("res/font/$it").isFile)
        }
    }
}
