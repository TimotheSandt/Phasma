package com.phasma.launcher.lockscreen

/**
 * What the lock screen shows of a Screen State (T-49), already resolved by
 * `StateTransitionEngine`: the lock screen package knows nothing of Screen States or widgets.
 */
data class LockScreenStateDisplay(
    val name: String,
    /** 0xAARRGGBB. */
    val accentColor: Long,
    val widgets: List<LockScreenCompactWidget>,
)

/** One compact widget: its title and a few « label : value » lines. */
data class LockScreenCompactWidget(
    val title: String,
    val lines: List<Pair<String, String>>,
)
