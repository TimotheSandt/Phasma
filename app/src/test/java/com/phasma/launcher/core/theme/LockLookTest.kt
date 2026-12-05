package com.phasma.launcher.core.theme

import org.junit.Assert.assertEquals
import org.junit.Test

/** T-128: the lock screen's look, read back safely. */
class LockLookTest {

    @Test
    fun `defaults keep the lock screen as it was`() {
        assertEquals(0.4f, LockLook.DEFAULT.veil, 0.0001f)
        assertEquals(LockClockSize.MEDIUM, LockLook.DEFAULT.clockSize)
        assertEquals(1f, LockLook.DEFAULT.clockSize.scale, 0f)
    }

    @Test
    fun `veil is kept between 0 and 80 percent`() {
        assertEquals(40, LockLook.veilOf(null))
        assertEquals(0, LockLook.veilOf(-5))
        assertEquals(80, LockLook.veilOf(95))
        assertEquals(0.8f, LockLook(veilPercent = 200).veil, 0.0001f)
    }

    @Test
    fun `unknown clock size reads as the default`() {
        assertEquals(LockClockSize.DEFAULT, LockClockSize.fromStored("HUGE"))
        assertEquals(LockClockSize.LARGE, LockClockSize.fromStored("LARGE"))
    }
}
