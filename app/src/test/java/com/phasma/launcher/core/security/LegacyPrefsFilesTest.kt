package com.phasma.launcher.core.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LegacyPrefsFilesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `old file, its backup alone, or neither`() {
        val dir = tmp.newFolder("shared_prefs")
        assertFalse(legacyPrefsExist(dir, "phasma_secure_tokens"))

        File(dir, "phasma_secure_tokens.xml.bak").writeText("<map/>")
        assertTrue("only the .bak left by an interrupted write", legacyPrefsExist(dir, "phasma_secure_tokens"))

        File(dir, "phasma_secure_tokens.xml.bak").delete()
        File(dir, "phasma_secure_tokens.xml").writeText("<map/>")
        assertTrue(legacyPrefsExist(dir, "phasma_secure_tokens"))
        assertFalse(legacyPrefsExist(dir, "other"))
    }
}
