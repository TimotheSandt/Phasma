package com.phasma.launcher.screenstates.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.entity.DefaultStateEntity
import com.phasma.launcher.screenstates.DefaultStateManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Name rules of a new Default State (T-50). */
object DefaultStateNames {
    const val MAX_LENGTH = 30

    /** Error message for [name] among [existing] names, or null when it can be used. */
    fun error(name: String, existing: Collection<String>): String? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> "Donnez un nom"
            trimmed.length > MAX_LENGTH -> "Nom trop long ($MAX_LENGTH caractères au plus)"
            existing.any { it.trim().equals(trimmed, ignoreCase = true) } -> "Ce nom existe déjà"
            else -> null
        }
    }
}

@HiltViewModel
class DefaultStatePickerViewModel @Inject constructor(
    private val manager: DefaultStateManager,
) : ViewModel() {

    val states: StateFlow<List<DefaultStateEntity>> = manager.allDefaultStates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun switchTo(state: DefaultStateEntity) {
        viewModelScope.launch {
            try {
                if (manager.switchTo(state.id)) _messages.tryEmit("Default State « ${state.name} »")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The write may have happened before a later read failed: say so, do not claim a rollback.
                Log.w("DefaultStatePicker", "Default State switch failed", e)
                _messages.tryEmit("Erreur pendant le changement de Default State (${e.message}) : vérifiez l'accueil, puis réessayez si besoin")
            }
        }
    }

    /** Creates [name] (with a copy of the apps of [page] if [copyPage]) and switches to it. */
    fun create(name: String, copyPage: Boolean, page: Int) {
        viewModelScope.launch {
            try {
                val trimmed = name.trim()
                val id = if (copyPage) manager.createDefaultStateCopyingPage(trimmed, page) else manager.createDefaultState(trimmed)
                if (id == null) {
                    _messages.tryEmit("Création impossible : aucun Default State actif")
                    return@launch
                }
                // Created whatever happens next: a failed switch must not read as a failed creation.
                val switched = try {
                    manager.switchTo(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("DefaultStatePicker", "Default State created but not switched to", e)
                    false
                }
                _messages.tryEmit(
                    if (switched) "Default State « $trimmed » créé"
                    else "Default State « $trimmed » créé mais pas activé : choisissez-le dans la liste",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("Création impossible : ${e.message}")
            }
        }
    }
}

/**
 * Default State picker (T-50), opened by a long press on the page indicator: lists the Default
 * States, switches to one, or creates one (optionally copying the apps of the current page
 * [currentPage], same cells). Switching keeps the active Screen State and the suspended ones.
 * Stays composed while hidden ([visible] false) so its results still reach the user (Toast).
 */
@Composable
fun DefaultStatePicker(
    visible: Boolean,
    currentPage: Int,
    onDismiss: () -> Unit,
    viewModel: DefaultStatePickerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    if (visible) PickerDialog(currentPage, onDismiss, viewModel)
}

@Composable
private fun PickerDialog(currentPage: Int, onDismiss: () -> Unit, viewModel: DefaultStatePickerViewModel) {
    val states by viewModel.states.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var copy by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    val error = DefaultStateNames.error(name, states.map { it.name })

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (creating) "Nouveau Default State" else "Default States") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!creating) {
                    states.forEach { state ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected = state.isActive, role = Role.RadioButton) {
                                    viewModel.switchTo(state)
                                    onDismiss()
                                }
                                .padding(vertical = 4.dp),
                        ) {
                            RadioButton(selected = state.isActive, onClick = null)
                            Text(state.name, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    HorizontalDivider()
                    Text(
                        "Chaque Default State a ses propres apps sur les pages d'accueil. Les Screen States actifs " +
                            "ou suspendus restent en place.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nom") },
                        singleLine = true,
                        isError = tried && error != null,
                        supportingText = { if (tried && error != null) Text(error) },
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.toggleable(value = copy, role = Role.Checkbox) { copy = it },
                    ) {
                        Checkbox(checked = copy, onCheckedChange = null)
                        Text("Copier les apps de la page ${currentPage + 1}", modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(onClick = {
                    tried = true
                    if (error == null) {
                        viewModel.create(name, copy, currentPage)
                        onDismiss()
                    }
                }) { Text("Créer et utiliser") }
            } else {
                TextButton(onClick = { creating = true }) { Text("Nouveau…") }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (creating) creating = false else onDismiss() }) { Text(if (creating) "Retour" else "Fermer") }
        },
    )
}
