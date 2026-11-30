package com.phasma.launcher.widgets

import java.io.File

/** Reads the text of a widget `.json` configuration from `WidgetEntity.jsonConfigPath`. */
fun interface WidgetConfigReader {
    /** @throws java.io.IOException if the file cannot be read. */
    fun read(path: String): String
}

/**
 * Absolute paths are read as-is, relative ones from [baseDir] (the app's `filesDir`).
 * The import screen (T-37) decides where files are copied; see QUESTIONS Q-08.
 */
class FileWidgetConfigReader(private val baseDir: File) : WidgetConfigReader {
    override fun read(path: String): String {
        val file = File(path).let { if (it.isAbsolute) it else File(baseDir, path) }
        return file.readText()
    }
}
