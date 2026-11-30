package com.phasma.launcher.core

/**
 * Work started once from [PhasmaApp.onCreate], on the main thread: keep it short (schedule work,
 * do not run it). Feature packages contribute tasks with `@Provides @IntoSet` / `@Binds @IntoSet`,
 * so `core` never depends on them.
 */
fun interface AppStartupTask {
    fun start()
}
