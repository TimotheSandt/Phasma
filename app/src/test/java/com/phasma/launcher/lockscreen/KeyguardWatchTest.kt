package com.phasma.launcher.lockscreen

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Revue #61 : l'état « keyguard sécurisé verrouillé » est relu à chaque affichage, pas figé à l'extinction. */
class KeyguardWatchTest {

    @Test
    fun `lock delay - not locked at screen off, locked when shown again - closes on user present`() {
        val watch = KeyguardWatch()
        watch.onShown(keyguardLocked = false, keyguardSecure = true) // SCREEN_OFF, délai de verrouillage
        watch.onShown(keyguardLocked = true, keyguardSecure = true) // onStart à l'allumage, 1 min après
        assertTrue(watch.closeOnUserPresent())
    }

    @Test
    fun `shown again before the lock delay ends - stays until the swipe`() {
        val watch = KeyguardWatch()
        watch.onShown(keyguardLocked = true, keyguardSecure = true)
        watch.onShown(keyguardLocked = false, keyguardSecure = true)
        assertFalse(watch.closeOnUserPresent())
    }

    @Test
    fun `no secure keyguard - never closes on user present`() {
        val watch = KeyguardWatch()
        watch.onShown(keyguardLocked = true, keyguardSecure = false)
        assertFalse(watch.closeOnUserPresent())
    }
}
