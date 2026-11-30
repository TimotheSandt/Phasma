package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.dao.WidgetDataDao
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One polling round for every JSON widget (T-38 / T-40): config file → API → `widget_data`.
 *
 * A failing widget (missing file, invalid config, network or HTTP error) gets its error stored in
 * `WidgetDataEntity.lastError`, keeps its previous values, and does not stop the others.
 */
@Singleton
class WidgetDataRefresher @Inject constructor(
    private val widgetDao: WidgetDao,
    private val widgetDataDao: WidgetDataDao,
    private val parser: JsonWidgetParser,
    private val fetcher: WidgetDataFetcher,
    private val configReader: WidgetConfigReader,
) {

    data class Summary(val succeeded: Int, val failed: Int)

    suspend fun refreshAll(now: Long = System.currentTimeMillis()): Summary {
        var ok = 0
        var failed = 0
        for (widget in widgetDao.getJsonWidgets()) {
            if (refresh(widget, now)) ok++ else failed++
        }
        return Summary(ok, failed)
    }

    /** @return true if the widget's data was updated. */
    suspend fun refresh(widget: WidgetEntity, now: Long): Boolean {
        val previous = widgetDataDao.get(widget.widgetId) ?: WidgetDataEntity(widgetId = widget.widgetId)
        val error: String? = try {
            when (val result = fetch(widget)) {
                is WidgetDataFetcher.FetchResult.Success -> {
                    widgetDataDao.upsert(
                        previous.copy(
                            valuesJson = WidgetValuesCodec.encode(result.values),
                            fetchedAt = now,
                            lastAttemptAt = now,
                            lastError = result.warnings.takeIf { it.isNotEmpty() }?.joinToString("; "),
                        ),
                    )
                    return true
                }
                is WidgetDataFetcher.FetchResult.Failure -> result.message
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "${e.javaClass.simpleName}: ${e.message}"
        }
        widgetDataDao.upsert(previous.copy(lastAttemptAt = now, lastError = error))
        return false
    }

    private suspend fun fetch(widget: WidgetEntity): WidgetDataFetcher.FetchResult {
        val path = widget.jsonConfigPath?.takeIf { it.isNotBlank() }
            ?: return WidgetDataFetcher.FetchResult.Failure("No configuration file")
        val config = parser.parse(configReader.read(path))
        return fetcher.fetch(config)
    }
}
