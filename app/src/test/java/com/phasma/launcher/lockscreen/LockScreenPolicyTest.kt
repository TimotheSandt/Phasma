package com.phasma.launcher.lockscreen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-62: the PHASMA lock screen never dismisses a locked keyguard itself. */
class LockScreenPolicyTest {

    @Test
    fun `activity mode is the default, also for an unknown stored value`() {
        assertEquals(LockScreenMode.ACTIVITY, LockScreenMode.of(null))
        assertEquals(LockScreenMode.ACTIVITY, LockScreenMode.of("DEVICE_ADMIN"))
        assertEquals(LockScreenMode.OVERLAY, LockScreenMode.of("OVERLAY"))
    }

    @Test
    fun `screen off starts the activity when enabled and no call is going on`() {
        assertEquals(ScreenEventAction.SHOW_ACTIVITY, LockScreenPolicy.onScreenOff(true, LockScreenMode.ACTIVITY, inCall = false))
        assertEquals(ScreenEventAction.NOTHING, LockScreenPolicy.onScreenOff(true, LockScreenMode.ACTIVITY, inCall = true))
        assertEquals(ScreenEventAction.NOTHING, LockScreenPolicy.onScreenOff(false, LockScreenMode.ACTIVITY, inCall = false))
    }

    @Test
    fun `overlay mode keeps its former behaviour`() {
        assertEquals(ScreenEventAction.HIDE_OVERLAY, LockScreenPolicy.onScreenOff(true, LockScreenMode.OVERLAY, inCall = false))
        assertEquals(ScreenEventAction.SHOW_OVERLAY, LockScreenPolicy.onScreenOn(true, LockScreenMode.OVERLAY))
        assertEquals(ScreenEventAction.NOTHING, LockScreenPolicy.onScreenOn(false, LockScreenMode.OVERLAY))
        assertEquals(ScreenEventAction.NOTHING, LockScreenPolicy.onScreenOn(true, LockScreenMode.ACTIVITY))
    }

    @Test
    fun `swipe up over a locked keyguard asks the system, otherwise just closes`() {
        assertEquals(UnlockAction.REQUEST_DISMISS_KEYGUARD, LockScreenPolicy.onUnlock(keyguardLocked = true))
        assertEquals(UnlockAction.FINISH, LockScreenPolicy.onUnlock(keyguardLocked = false))
    }

    @Test
    fun `user present closes the screen only after a secure keyguard was passed`() {
        assertTrue(LockScreenPolicy.closeOnUserPresent(shownOverSecureKeyguard = true))
        assertFalse(LockScreenPolicy.closeOnUserPresent(shownOverSecureKeyguard = false))
    }
}
