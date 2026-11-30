package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.dao.WidgetDataDao
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Home-screen side of imported JSON widgets (T-37): config, polled data, removal. */
@Singleton
class JsonWidgetRepository @Inject constructor(
    private val widgetDao: WidgetDao,
    private val widgetDataDao: WidgetDataDao,
    private val parser: JsonWidgetParser,
    private val configReader: WidgetConfigReader,
) {

    /** Reads and parses the widget's `.json` copy on the IO dispatcher. Never throws (except cancellation). */
    suspend fun loadConfig(widget: WidgetEntity): JsonWidgetConfigLoad = withContext(Dispatchers.IO) {
        val path = widget.jsonConfigPath?.takeIf { it.isNotBlank() }
            ?: return@withContext JsonWidgetConfigLoad.Failed("aucun fichier")
        try {
            JsonWidgetConfigLoad.Loaded(parser.parse(configReader.read(path)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            JsonWidgetConfigLoad.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    fun observeData(widgetId: String): Flow<WidgetDataEntity?> = widgetDataDao.observe(widgetId)

    /**
     * Deletes the entity, then its `widget_data` row, then its copied file (only if it lies in
     * [widgetsDir], so a path edited by hand cannot delete another file).
     * @return false if the file could not be deleted (the widget is gone anyway).
     * @throws Exception if a database delete fails.
     */
    suspend fun remove(widget: WidgetEntity, widgetsDir: File): Boolean {
        widgetDao.delete(widget)
        widgetDataDao.delete(widget.widgetId)
        val path = widget.jsonConfigPath ?: return true
        return withContext(Dispatchers.IO) { deleteConfigCopy(File(path), widgetsDir) }
    }

    companion object {
        /** Deletes [file] if it is directly inside [widgetsDir]; true if it is gone (or was never there). */
        fun deleteConfigCopy(file: File, widgetsDir: File): Boolean = try {
            val target = file.canonicalFile
            when {
                target.parentFile != widgetsDir.canonicalFile -> false
                !target.exists() -> true
                else -> target.delete()
            }
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }
}
