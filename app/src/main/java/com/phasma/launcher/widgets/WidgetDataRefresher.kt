package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.dao.WidgetDataDao
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One polling round for every JSON widget (T-38 / T-40): config file → API → `widget_data`.
 *
 * A failing widget (missing file, invalid config, network or HTTP error) gets its error stored in
 * `WidgetDataEntity.lastError`, keeps its previous values, and does not stop the others.
 *
 * Rounds are serialized ([mutex]): the immediate round after an import and the periodic one may
 * run at the same time, and each writes a copy of the row it read before its network call.
 * Rows are written through [WidgetDao.upsertDataIfPresent]: a widget removed during its fetch
 * gets no row back.
 *
 * [refreshDue] is the periodic (standby) round: it skips the widgets whose `pollingIntervalSec`
 * (15 min minimum, [PollingDecision.isStandbyDue]) has not elapsed since their last attempt.
 */
@Singleton
class WidgetDataRefresher @Inject constructor(
    private val widgetDao: WidgetDao,
    private val widgetDataDao: WidgetDataDao,
    private val parser: JsonWidgetParser,
    private val fetcher: WidgetDataFetcher,
    private val configReader: WidgetConfigReader,
    private val originMigration: TokenOriginMigration,
) {

    data class Summary(val succeeded: Int, val failed: Int, val skipped: Int = 0)

    private val mutex = Mutex()

    /** Every JSON widget, whatever its interval (refresh right after an import). */
    suspend fun refreshAll(now: Long = System.currentTimeMillis()): Summary = round(now, onlyDue = false)

    /** Only the JSON widgets whose standby interval has elapsed (periodic job). */
    suspend fun refreshDue(now: Long = System.currentTimeMillis()): Summary = round(now, onlyDue = true)

    private suspend fun round(now: Long, onlyDue: Boolean): Summary = mutex.withLock {
        originMigration.ensureMigrated() // tokens saved before origin binding (Q-15)
        var ok = 0
        var failed = 0
        var skipped = 0
        for (widget in widgetDao.getJsonWidgets()) {
            when (refreshLocked(widget, now, onlyDue)) {
                Outcome.UPDATED -> ok++
                Outcome.FAILED -> failed++
                Outcome.SKIPPED -> skipped++
            }
        }
        Summary(ok, failed, skipped)
    }

    /** @return true if the widget's data was updated. */
    suspend fun refresh(widget: WidgetEntity, now: Long): Boolean = mutex.withLock {
        originMigration.ensureMigrated()
        refreshLocked(widget, now, onlyDue = false) == Outcome.UPDATED
    }

    private enum class Outcome { UPDATED, FAILED, SKIPPED }

    private suspend fun refreshLocked(widget: WidgetEntity, now: Long, onlyDue: Boolean): Outcome {
        val previous = widgetDataDao.get(widget.widgetId) ?: WidgetDataEntity(widgetId = widget.widgetId)
        val error: String? = try {
            val config = readConfig(widget)
            if (onlyDue && !PollingDecision.isStandbyDue(previous.lastAttemptAt, config.api.pollingIntervalSec, now)) {
                return Outcome.SKIPPED
            }
            val result = fetcher.fetch(config)
            store(previous, result, now)
            return if (result is WidgetDataFetcher.FetchResult.Success) Outcome.UPDATED else Outcome.FAILED
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoConfigFile) {
            e.message
        } catch (e: Exception) {
            "${e.javaClass.simpleName}: ${e.message}"
        }
        widgetDao.upsertDataIfPresent(previous.copy(lastAttemptAt = now, lastError = error))
        return Outcome.FAILED
    }

    /**
     * Writes one WebSocket message of [widgetId] (T-54, T-55) through the same path as a polling
     * round: values read by [WebSocketMessageValues.of] with the `jsonPath` of [config], `fetchedAt`
     * and `lastAttemptAt` set to [now], warnings or error in `lastError` (previous values kept on
     * error), same lock. Nothing is written if the widget was removed, or if its configuration file
     * is no longer [SessionConfig.path] (replaced by the editor while the socket was open).
     */
    suspend fun applyMessage(widgetId: String, session: SessionConfig, message: String, now: Long): MessageWrite =
        mutex.withLock {
            val previous = widgetDataDao.get(widgetId) ?: WidgetDataEntity(widgetId = widgetId)
            val row = rowFor(previous, WebSocketMessageValues.of(message, session.config), now)
            when {
                widgetDao.upsertDataIfConfig(row, session.path) -> MessageWrite.STORED
                widgetDao.getById(widgetId) == null -> MessageWrite.WIDGET_GONE
                else -> MessageWrite.CONFIG_CHANGED
            }
        }

    /** One `widget_data` write for [result]; false if the widget is gone. */
    private suspend fun store(previous: WidgetDataEntity, result: WidgetDataFetcher.FetchResult, now: Long): Boolean =
        widgetDao.upsertDataIfPresent(rowFor(previous, result, now))

    private fun rowFor(previous: WidgetDataEntity, result: WidgetDataFetcher.FetchResult, now: Long): WidgetDataEntity =
        when (result) {
            is WidgetDataFetcher.FetchResult.Success -> previous.copy(
                valuesJson = WidgetValuesCodec.encode(result.values),
                fetchedAt = now,
                lastAttemptAt = now,
                lastError = result.warnings.takeIf { it.isNotEmpty() }?.joinToString("; "),
            )
            is WidgetDataFetcher.FetchResult.Failure -> previous.copy(lastAttemptAt = now, lastError = result.message)
        }

    /** @throws Exception (stored as the widget's error) if the file is missing or invalid. */
    private fun readConfig(widget: WidgetEntity): ApiWidgetConfig {
        val path = widget.jsonConfigPath?.takeIf { it.isNotBlank() } ?: throw NoConfigFile()
        return parser.parse(configReader.read(path))
    }

    private class NoConfigFile : Exception() {
        override val message: String get() = "No configuration file"
    }
}
