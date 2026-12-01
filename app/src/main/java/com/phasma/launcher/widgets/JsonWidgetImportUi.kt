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
    /** Waiting for token values; [pageId] is captured when the file was picked. */
    data class AskTokens(
        val ready: JsonWidgetCheck.Ready,
        val pageId: String,
    ) : JsonWidgetImportState
    /**
     * End of an import, success or failure: [message] is shown once, then [dismiss][JsonWidgetImportViewModel.dismiss].
     * [hasScreenStateTrigger]: the imported file has a `screenStateTrigger` (the caller may propose the state).
     */
    data class Finished(val message: String, val hasScreenStateTrigger: Boolean = false) : JsonWidgetImportState
}

@HiltViewModel
class JsonWidgetImportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importer: JsonWidgetImporter,
    private val pollingManager: ApiPollingManager,
    private val gridSize: HomeGridSize,
) : ViewModel() {

    private val _state = MutableStateFlow<JsonWidgetImportState>(JsonWidgetImportState.Idle)
    val state: StateFlow<JsonWidgetImportState> = _state.asStateFlow()

    /**
     * Page visible when the picker was opened. Read only once, at the start of [onFilePicked]:
     * each import then carries its own page id.
     */
    private var pickerPageId = JsonWidgetImporter.homePageId(0)

    fun prepare(pageIndex: Int) {
        pickerPageId = JsonWidgetImporter.homePageId(pageIndex)
    }

    /** Called with the document picked by the user (null if the picker was cancelled). */
    fun onFilePicked(uri: Uri?) {
        if (uri == null) return
        val pageId = pickerPageId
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
                    if (check.missingTokens.isEmpty() && check.tokensToConfirm.isEmpty()) {
                        commit(check, emptyMap(), emptySet(), pageId)
                    } else {
                        _state.value = JsonWidgetImportState.AskTokens(check, pageId)
                    }
            }
        }
    }

    /**
     * Token dialog confirmed: [tokens] are the values typed for the missing tokens; the tokens
     * to confirm were shown with their origin and the user allowed them all.
     */
    fun onTokensEntered(request: JsonWidgetImportState.AskTokens, tokens: Map<String, String>) {
        _state.value = JsonWidgetImportState.Working
        val approved = request.ready.tokensToConfirm.toSet()
        viewModelScope.launch { commit(request.ready, tokens, approved, request.pageId) }
    }

    /** Token dialog cancelled: nothing is stored, no origin is allowed. */
    fun cancel() {
        _state.value = JsonWidgetImportState.Finished("Import annulé")
    }

    fun dismiss() {
        _state.value = JsonWidgetImportState.Idle
    }

    private suspend fun commit(
        ready: JsonWidgetCheck.Ready,
        tokens: Map<String, String>,
        approvedTokens: Set<String>,
        pageId: String,
    ) {
        _state.value = try {
            // Grid read now, not when the file was picked: the screen may have turned meanwhile
            // (the activity is recreated, this ViewModel is not), and the card must fit the grid shown.
            val grid = gridSize.current()
            importer.commit(ready, tokens, File(context.filesDir, "widgets"), pageId, grid, approvedTokens)
            requestFirstData()
            JsonWidgetImportState.Finished(
                "Widget « ${ready.config.label} » importé",
                hasScreenStateTrigger = ready.config.screenStateTrigger != null,
            )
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
 * [onScreenStateTrigger] runs after a successful import of a file with a `screenStateTrigger`.
 */
@Composable
fun rememberJsonWidgetImport(
    viewModel: JsonWidgetImportViewModel = hiltViewModel(),
    onScreenStateTrigger: () -> Unit = {},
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
            if (current.hasScreenStateTrigger) onScreenStateTrigger()
        }
        else -> Unit
    }

    return remember(viewModel, picker, context) {
        { pageIndex ->
            viewModel.prepare(pageIndex)
            picker.launch(arrayOf("application/json", "*/*"))
        }
    }
}

/**
 * Asks the value of each missing token (values are masked and never shown again), and asks to
 * allow each stored token the widget wants to send to a new origin (Q-15): "Annuler" imports nothing.
 */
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
                val host = TokenOrigins.display(ready.origin)
                ready.tokensToConfirm.forEach { key ->
                    Text("Le widget « ${ready.config.label} » veut utiliser le token $key vers $host.")
                }
                if (ready.tokensToConfirm.isNotEmpty()) {
                    Text("Ce token est déjà enregistré pour un autre serveur. N'acceptez que si vous faites confiance à $host.")
                }
                if (ready.missingTokens.isNotEmpty()) {
                    Text("Ce widget a besoin de ces valeurs, envoyées seulement à $host. Elles sont stockées chiffrées sur le téléphone.")
                }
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
            TextButton(onClick = { onConfirm(values.toMap()) }, enabled = complete) {
                Text(if (ready.tokensToConfirm.isEmpty()) "Importer" else "Autoriser et importer")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
