package com.phasma.launcher.lockscreen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Revue #61 : l'activité est lancée à SCREEN_OFF, elle ne doit jamais rallumer l'écran
 * (sinon l'écran ne reste jamais éteint, voire boucle). showWhenLocked seul.
 */
class LockScreenScreenOnTest {

    private val manifest = File("src/main/AndroidManifest.xml")
    private val activity = File("src/main/java/com/phasma/launcher/lockscreen/LockScreenActivity.kt")

    @Test
    fun `the lock screen activity never turns the screen on`() {
        assertTrue(manifest.isFile && activity.isFile)
        val declaration = Regex("<activity[^>]*LockScreenActivity[^>]*>").find(manifest.readText())!!.value
        assertTrue("showWhenLocked kept", "android:showWhenLocked=\"true\"" in declaration)
        val offenders = listOf("turnScreenOn" to declaration) +
            listOf("setTurnScreenOn", "FLAG_TURN_SCREEN_ON").map { it to activity.readText() }
        assertEquals(emptyList<String>(), offenders.filter { (word, text) -> word in text }.map { it.first })
    }
}
