package com.phasma.launcher.wallpaper

import java.io.File

/**
 * LaMa runs in a row that did not end well (T-127), kept in [file] so that a process killed in the
 * middle of a run counts too. Pure but for the file, unit-tested.
 */
internal class LamaStrikes(private val file: File) {

    /** Failures in a row so far; 0 when the file is missing or unreadable. */
    fun count(): Int = file.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0

    /**
     * Counts the run about to start as a failure until [clear]; returns the new count, or null when
     * it cannot be written (full disk): a crash would then go uncounted, so LaMa must not run (review #159).
     */
    fun begin(): Int? = runCatching { (count() + 1).also { file.writeText(it.toString()) } }.getOrNull()

    /** A run ended well, or LaMa gets a clean slate (retry, removal, new download). */
    fun clear() {
        file.delete()
    }

    /** True when LaMa is set aside ([LamaModel.STRIKES] failures in a row). */
    fun setAside(): Boolean = LamaModel.setAside(count())
}
