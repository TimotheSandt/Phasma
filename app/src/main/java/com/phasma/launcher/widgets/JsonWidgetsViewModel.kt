package com.phasma.launcher.widgets

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.entity.WidgetEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.File
import java.time.ZoneId
import javax.inject.Inject

/** Display and removal of imported JSON widgets on the home screen (T-37). */
@HiltViewModel
class JsonWidgetsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: JsonWidgetRepository,
) : ViewModel() {

    private val _errors = Channel<String>(Channel.BUFFERED)

    /** User-facing error messages (each delivered once), shown as a Toast. */
    val errors: Flow<String> = _errors.receiveAsFlow()

    /**
     * Config read once off the main thread, combined with the polled data as it changes, and
     * presented again at midnight so that yesterday's time gets its date. [compact]: fields of
     * `layouts.compact` (left page of a suspended Screen State, T-44). Presented off the main
     * thread: a widget DSL (T-76) is parsed and evaluated there.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun display(widget: WidgetEntity, compact: Boolean = false): Flow<JsonWidgetUi> =
        combine(
            flow { emit(repository.loadConfig(widget)) },
            repository.observeData(widget.widgetId),
            dayChanges(),
        ) { load, data, _ -> load to data }
            .mapLatest { (load, data) ->
                // mapLatest: a newer value (or the end of the collection) cancels this job, and the
                // DSL evaluation stops at its next check.
                val job = currentCoroutineContext()[Job]
                JsonWidgetDisplay.present(load, data, System.currentTimeMillis(), ZoneId.systemDefault(), compact) {
                    job?.ensureActive()
                }
            }
            .flowOn(Dispatchers.Default)

    /**
     * Emits now, then at each midnight. `delay` does not count deep sleep, but the collection
     * restarts with a fresh time each time the launcher comes back to the foreground.
     */
    private fun dayChanges(): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(JsonWidgetDisplay.millisUntilNextDay(System.currentTimeMillis(), ZoneId.systemDefault()))
        }
    }

    fun remove(widget: WidgetEntity) {
        viewModelScope.launch {
            try {
                if (!repository.remove(widget, File(context.filesDir, "widgets"))) {
                    Log.w(TAG, "Config file of ${widget.widgetId} not deleted: ${widget.jsonConfigPath}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Removing widget ${widget.widgetId} failed", e)
                _errors.trySend("Impossible de retirer le widget")
            }
        }
    }

    private companion object {
        const val TAG = "JsonWidgetsViewModel"
    }
}
