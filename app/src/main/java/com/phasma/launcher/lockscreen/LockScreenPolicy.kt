package com.phasma.launcher.lockscreen

/**
 * How the PHASMA lock screen is drawn (T-62, docs/QUESTIONS.md Q-32).
 *  - [ACTIVITY] (default): [LockScreenActivity], `showWhenLocked` (never `turnScreenOn`), started
 *    when the screen goes off, ready for the next screen on. It is shown over the system keyguard, which stays in place: unlocking goes
 *    through it (`KeyguardManager.requestDismissKeyguard`). No Device Admin needed.
 *  - [OVERLAY]: the former `TYPE_APPLICATION_OVERLAY` window of [LockScreenOverlayService]. Android
 *    hides app overlays while the keyguard is shown, so it is not the default; kept until the
 *    settings lot offers the choice.
 */
enum class LockScreenMode { ACTIVITY, OVERLAY;

    companion object {
        /** Stored name, or [ACTIVITY] when absent or unknown. */
        fun of(stored: String?): LockScreenMode = entries.firstOrNull { it.name == stored } ?: ACTIVITY
    }
}

/** What to do on a screen event. */
enum class ScreenEventAction { SHOW_ACTIVITY, SHOW_OVERLAY, HIDE_OVERLAY, NOTHING }

/** What the swipe up of the lock screen does. */
enum class UnlockAction {
    /** The keyguard is locked: ask the system to dismiss it (code, fingerprint…), close on success only. */
    REQUEST_DISMISS_KEYGUARD,

    /** No keyguard (none set, or already passed): just close the PHASMA screen. */
    FINISH,
}

/**
 * Pure rules of the lock screen (T-62). The PHASMA screen never unlocks anything itself: with a
 * locked keyguard it only asks the system, which shows its own code / fingerprint prompt.
 */
object LockScreenPolicy {

    /**
     * Screen just went off. [inCall]: a call is going on (the proximity sensor turns the screen off
     * during calls: the PHASMA screen must not cover the call when it comes back).
     */
    fun onScreenOff(enabled: Boolean, mode: LockScreenMode, inCall: Boolean): ScreenEventAction = when {
        !enabled -> ScreenEventAction.NOTHING
        mode == LockScreenMode.OVERLAY -> ScreenEventAction.HIDE_OVERLAY
        inCall -> ScreenEventAction.NOTHING
        else -> ScreenEventAction.SHOW_ACTIVITY
    }

    /** Screen just went on: only the overlay mode acts (the activity was started at screen off). */
    fun onScreenOn(enabled: Boolean, mode: LockScreenMode): ScreenEventAction =
        if (enabled && mode == LockScreenMode.OVERLAY) ScreenEventAction.SHOW_OVERLAY else ScreenEventAction.NOTHING

    /** Swipe up on the PHASMA screen. */
    fun onUnlock(keyguardLocked: Boolean): UnlockAction =
        if (keyguardLocked) UnlockAction.REQUEST_DISMISS_KEYGUARD else UnlockAction.FINISH

    /**
     * USER_PRESENT (the keyguard was passed). If the PHASMA screen was shown over a secure keyguard,
     * the user unlocked through the system (fingerprint, face…) and expects their app: close.
     * Without a secure keyguard, USER_PRESENT comes as soon as the screen is on: stay, the swipe
     * closes it.
     */
    fun closeOnUserPresent(shownOverSecureKeyguard: Boolean): Boolean = shownOverSecureKeyguard
}

/**
 * Whether a secure keyguard was locked when the PHASMA screen was last shown ([onShown] at every
 * start, not only at screen off: with a lock delay the keyguard locks after the screen went off).
 */
class KeyguardWatch {
    private var shownOverSecureKeyguard = false

    fun onShown(keyguardLocked: Boolean, keyguardSecure: Boolean) {
        shownOverSecureKeyguard = keyguardLocked && keyguardSecure
    }

    /** See [LockScreenPolicy.closeOnUserPresent]. */
    fun closeOnUserPresent(): Boolean = LockScreenPolicy.closeOnUserPresent(shownOverSecureKeyguard)
}
