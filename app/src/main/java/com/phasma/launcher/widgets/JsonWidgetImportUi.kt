package com.phasma.launcher.widgets

import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Steps of the JSON widget import (T-37). */
sealed interface JsonWidgetImportState {
    data object Idle : JsonWidgetImportState
    data object Working : JsonWidgetImportState
    /** Waiting for token values; [pageId] and [grid] are captured when the file was picked. */
    data class AskTokens(
        val ready: JsonWidgetCheck.Ready,
        val pageId: String,
        val grid: GridSize,
    ) : JsonWidgetImportState
    /** End of an import, success or failure: [message] is shown once, then [dismiss][JsonWidgetImportViewModel.dismiss]. */
    data class Finished(val message: String) : JsonWidgetImportState
}

@HiltViewModel
class JsonWidgetImportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importer: JsonWidgetImporter,
    private val pollingManager: ApiPollingManager,
) : ViewModel() {

    private val _state = MutableStateFlow<JsonWidgetImportState>(JsonWidgetImportState.Idle)
    val state: StateFlow<JsonWidgetImportState> = _state.asStateFlow()

    /**
     * Page visible when the picker was opened. Read only once, at the start of [onFilePicked]:
     * each import then carries its own page id.
     */
    private var pickerPageId = JsonWidgetImporter.homePageId(0)
    private var pickerGrid = GridSize(WidgetGrid.COLUMNS, 1)

    fun prepare(pageIndex: Int, grid: GridSize) {
        pickerPageId = JsonWidgetImporter.homePageId(pageIndex)
        pickerGrid = grid
    }

    /** Called with the document picked by the user (null if the picker was cancelled). */
    fun onFilePicked(uri: Uri?) {
        if (uri == null) return
        val pageId = pickerPageId
        val grid = pickerGrid
        _state.value = JsonWidgetImportState.Working
        viewModelScope.launch {
            val text = try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { readLimitedUtf8(it) }
                        ?: throw IOException("fichier introuvable")
                }
            } catch (e: IOException) {
                _state.value = JsonWidgetImportState.Finished("Lecture impossible : ${e.message}")
                return@launch
            } catch (e: SecurityException) {
                _state.value = JsonWidgetImportState.Finished("Accès au fichier refusé : ${e.message}")
                return@launch
            }
            val check = try {
                withContext(Dispatchers.Default) { importer.check(text) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                // check() maps known schema errors to Invalid; anything else must not crash the launcher.
                JsonWidgetCheck.Invalid("Fichier de widget invalide : ${e.message}")
            }
            when (check) {
                is JsonWidgetCheck.Invalid -> _state.value = JsonWidgetImportState.Finished(check.message)
                is JsonWidgetCheck.Ready ->
                    if (check.missingTokens.isEmpty()) commit(check, emptyMap(), pageId, grid)
                    else _state.value = JsonWidgetImportState.AskTokens(check, pageId, grid)
            }
        }
    }

    fun onTokensEntered(request: JsonWidgetImportState.AskTokens, tokens: Map<String, String>) {
        _state.value = JsonWidgetImportState.Working
        viewModelScope.launch { commit(request.ready, tokens, request.pageId, request.grid) }
    }

    /** Token dialog cancelled: nothing is stored. */
    fun cancel() {
        _state.value = JsonWidgetImportState.Finished("Import annulé")
    }

    fun dismiss() {
        _state.value = JsonWidgetImportState.Idle
    }

    private suspend fun commit(
        ready: JsonWidgetCheck.Ready,
        tokens: Map<String, String>,
        pageId: String,
        grid: GridSize,
    ) {
        _state.value = try {
            importer.commit(ready, tokens, File(context.filesDir, "widgets"), pageId, grid)
            requestFirstData()
            JsonWidgetImportState.Finished("Widget « ${ready.config.label} » importé")
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoRoomForWidgetException) {
            JsonWidgetImportState.Finished(e.message.orEmpty())
        } catch (e: Exception) {
            JsonWidgetImportState.Finished("Import impossible : ${e.message}")
        }
    }

    /** First data within a minute instead of up to 15; the periodic job still runs if this fails. */
    private fun requestFirstData() {
        try {
            pollingManager.refreshNow()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Immediate refresh not scheduled", e)
        }
    }

    private companion object {
        const val TAG = "JsonWidgetImport"
    }
}

/**
 * Wires the JSON widget import: document picker, token dialog and result Toast.
 * Returns the action to start an import for home page `pageIndex`.
 */
@Composable
fun rememberJsonWidgetImport(
    viewModel: JsonWidgetImportViewModel = hiltViewModel(),
): (pageIndex: Int) -> Unit {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onFilePicked(uri)
    }

    when (val current = state) {
        is JsonWidgetImportState.AskTokens -> TokenDialog(
            ready = current.ready,
            onConfirm = { viewModel.onTokensEntered(current, it) },
            onDismiss = viewModel::cancel,
        )
        is JsonWidgetImportState.Finished -> LaunchedEffect(current) {
            Toast.makeText(context, current.message, Toast.LENGTH_LONG).show()
            viewModel.dismiss()
        }
        else -> Unit
    }

    return remember(viewModel, picker, context) {
        { pageIndex ->
            viewModel.prepare(pageIndex, widgetGridSize(context))
            picker.launch(arrayOf("application/json", "*/*"))
        }
    }
}

/** Asks the value of each missing token; values are masked and never shown again. */
@Composable
private fun TokenDialog(
    ready: JsonWidgetCheck.Ready,
    onConfirm: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val values = remember(ready) { mutableStateMapOf<String, String>() }
    val complete = ready.missingTokens.all { !values[it].isNullOrBlank() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tokens pour « ${ready.config.label} »") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Ce widget a besoin de ces valeurs. Elles sont stockées chiffrées sur le téléphone.")
                ready.missingTokens.forEach { key ->
                    OutlinedTextField(
                        value = values[key].orEmpty(),
                        onValueChange = { values[key] = it },
                        label = { Text(key) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(values.toMap()) }, enabled = complete) { Text("Importer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
