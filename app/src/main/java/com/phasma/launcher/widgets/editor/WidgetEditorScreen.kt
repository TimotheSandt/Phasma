@file:OptIn(ExperimentalLayoutApi::class)

package com.phasma.launcher.widgets.editor

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.gson.JsonElement
import com.phasma.launcher.widgets.ApiWidgetConfig
import com.phasma.launcher.widgets.JsonPathExtractor
import com.phasma.launcher.widgets.JsonWidgetContent
import com.phasma.launcher.widgets.JsonWidgetDisplay
import com.phasma.launcher.widgets.JsonWidgetStatus
import com.phasma.launcher.widgets.JsonWidgetUi
import com.phasma.launcher.widgets.PollingDecision
import com.phasma.launcher.widgets.TokenOrigins
import com.phasma.launcher.widgets.dsl.DslView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId

/** Opens the widget editor (T-75); see [rememberWidgetEditor]. */
interface WidgetEditorLauncher {
    /** A new widget, placed on home page [pageIndex] when saved. */
    fun create(pageIndex: Int)

    /** Modify the saved JSON widget [widgetId]. */
    fun edit(widgetId: String)
}

/**
 * Wires the widget editor (T-75): composes its window while it is open and returns the actions
 * that open it. [onScreenStateTrigger] runs when the user accepts, after saving a widget with a
 * Screen State trigger, to create the state (the home opens the Screen States editor, which
 * proposes it).
 */
@Composable
fun rememberWidgetEditor(
    onScreenStateTrigger: () -> Unit,
    viewModel: WidgetEditorViewModel = hiltViewModel(),
): WidgetEditorLauncher {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    LaunchedEffect(viewModel) {
        viewModel.exports.collect { shareExport(context, it) }
    }

    val saved = ui.saved
    when {
        saved != null -> SavedDialog(
            saved = saved,
            onCreateState = {
                viewModel.close()
                onScreenStateTrigger()
            },
            onClose = viewModel::close,
        )
        ui.open -> WidgetEditorDialog(ui, viewModel)
    }

    return remember(viewModel) {
        object : WidgetEditorLauncher {
            override fun create(pageIndex: Int) = viewModel.openNew(pageIndex)
            override fun edit(widgetId: String) = viewModel.openExisting(widgetId)
        }
    }
}

/** Shares [file] (an exported widget) through the system share sheet. */
private fun shareExport(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.widgetexport", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/json")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri)
        context.startActivity(Intent.createChooser(send, "Exporter le widget").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Aucune app pour partager le fichier", Toast.LENGTH_LONG).show()
    } catch (e: IllegalArgumentException) {
        Log.e("WidgetEditor", "Export not shareable", e)
        Toast.makeText(context, "Export impossible", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun SavedDialog(saved: EditorSaved, onCreateState: () -> Unit, onClose: () -> Unit) {
    if (saved.stateId == null) {
        val context = LocalContext.current
        LaunchedEffect(saved) {
            Toast.makeText(context, "Widget « ${saved.label} » enregistré", Toast.LENGTH_LONG).show()
            onClose()
        }
        return
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Widget « ${saved.label} » enregistré") },
        text = {
            Text(
                "Il déclenche le Screen State « ${saved.stateId} ». Créer cet état maintenant ? " +
                    "L'éditeur de Screen States le propose, avec la condition déjà remplie.",
            )
        },
        confirmButton = { TextButton(onClick = onCreateState) { Text("Créer l'état") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Plus tard") } },
    )
}

private enum class EditorTab(val title: String) { SOURCE("Source"), FIELDS("Champs"), LAYOUT("Mise en page"), OPTIONS("Options") }

@Composable
private fun WidgetEditorDialog(ui: WidgetEditorUi, viewModel: WidgetEditorViewModel) {
    var tab by remember(ui.target) { mutableStateOf(EditorTab.SOURCE) }
    // After a successful test, go to the tree.
    val loadedAt = (ui.test as? ApiTest.Loaded)?.at
    LaunchedEffect(loadedAt) { if (loadedAt != null) tab = EditorTab.FIELDS }

    Dialog(
        onDismissRequest = viewModel::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(onBack = viewModel::close)
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (ui.target is EditorTarget.Existing) "Modifier le widget" else "Créer un widget",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    TextButton(onClick = viewModel::close) { Text("Fermer") }
                }
                TabRow(selectedTabIndex = tab.ordinal) {
                    EditorTab.entries.forEach { entry ->
                        Tab(selected = tab == entry, onClick = { tab = entry }, text = { Text(entry.title, maxLines = 1) })
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (ui.loading) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    } else {
                        when (tab) {
                            EditorTab.SOURCE -> SourceTab(ui, viewModel)
                            EditorTab.FIELDS -> FieldsTab(ui, viewModel)
                            EditorTab.LAYOUT -> LayoutTab(ui, viewModel)
                            EditorTab.OPTIONS -> OptionsTab(ui, viewModel)
                        }
                    }
                }
                HorizontalDivider()
                ui.errors.forEach { error ->
                    Text(
                        error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = viewModel::export, enabled = !ui.loading) { Text("Exporter") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = viewModel::save, enabled = !ui.loading && !ui.saving) {
                        Text(if (ui.saving) "Enregistrement…" else "Enregistrer")
                    }
                }
            }
        }
    }
}

// ── Source ──────────────────────────────────────────────────────────────────

@Composable
private fun SourceTab(ui: WidgetEditorUi, viewModel: WidgetEditorViewModel) {
    val draft = ui.draft
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = draft.url,
            onValueChange = { url -> viewModel.updateDraft { it.copy(url = url) } },
            label = { Text("Adresse de l'API (GET)") },
            placeholder = { Text("https://api.open-meteo.com/v1/forecast?…") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        Text("En-têtes", style = MaterialTheme.typography.titleSmall)
        draft.headers.forEachIndexed { index, header ->
            HeaderRow(
                header = header,
                onChange = { updated ->
                    viewModel.updateDraft { d -> d.copy(headers = d.headers.toMutableList().also { it[index] = updated }) }
                },
                onSecret = { secret ->
                    viewModel.updateDraft { d ->
                        val taken = d.headers.mapNotNullTo(HashSet()) { it.tokenKey }
                        val updated = WidgetDrafts.withSecret(header, secret, taken)
                        d.copy(headers = d.headers.toMutableList().also { it[index] = updated })
                    }
                },
                onRemove = { viewModel.updateDraft { d -> d.copy(headers = d.headers.filterIndexed { i, _ -> i != index }) } },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { viewModel.updateDraft { it.copy(headers = it.headers + HeaderDraft("")) } }) {
                Text("En-tête")
            }
            OutlinedButton(onClick = {
                viewModel.updateDraft { d ->
                    val taken = d.headers.mapNotNullTo(HashSet()) { it.tokenKey }
                    d.copy(headers = d.headers + HeaderDraft("Authorization", "Bearer ", WidgetDrafts.tokenKeyFor("API_KEY", taken)))
                }
            }) { Text("En-tête avec token") }
        }
        TokensSection(ui, viewModel)
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = viewModel::test, enabled = ui.test != ApiTest.Running && draft.url.isNotBlank()) { Text("Tester") }
            when (val test = ui.test) {
                ApiTest.Idle -> Text("Appelle l'API une fois et affiche sa réponse.", style = MaterialTheme.typography.bodySmall)
                ApiTest.Running -> CircularProgressIndicator(modifier = Modifier.size(24.dp))
                is ApiTest.Loaded -> Text("Réponse reçue : choisissez les valeurs dans l'onglet Champs.", style = MaterialTheme.typography.bodySmall)
                is ApiTest.Failed -> Text("Échec : ${test.message}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun HeaderRow(
    header: HeaderDraft,
    onChange: (HeaderDraft) -> Unit,
    onSecret: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .padding(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = header.name,
                onValueChange = { onChange(header.copy(name = it)) },
                label = { Text("Nom") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRemove) { Icon(Icons.Filled.Delete, contentDescription = "Retirer l'en-tête") }
        }
        OutlinedTextField(
            value = header.value,
            onValueChange = { onChange(header.copy(value = it)) },
            label = { Text(if (header.tokenKey != null) "Texte avant le token (ex. « Bearer  »)" else "Valeur") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Valeur secrète (token)", modifier = Modifier.weight(1f))
            Switch(checked = header.tokenKey != null, onCheckedChange = onSecret)
        }
        header.tokenKey?.let {
            Text(
                "Envoyé : ${header.value}{{$it}}. La valeur se saisit masquée dans « Tokens » ci-dessous.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/**
 * One line per token the draft refers to: stored for this origin (nothing to do), stored for
 * another one (to allow), or missing (typed, masked). Values are never shown again.
 */
@Composable
private fun TokensSection(ui: WidgetEditorUi, viewModel: WidgetEditorViewModel) {
    val tokens = ui.tokens
    if (tokens.isEmpty()) return
    val host = ui.tokenNeeds?.origin?.let(TokenOrigins::display)
    Text("Tokens", style = MaterialTheme.typography.titleSmall)
    Text(
        if (host != null) "Envoyés seulement à $host, stockés chiffrés sur le téléphone, jamais exportés."
        else "Saisissez d'abord une adresse d'API valide.",
        style = MaterialTheme.typography.bodySmall,
    )
    tokens.forEach { (key, status) ->
        when (status) {
            TokenStatus.STORED -> Text("$key : déjà enregistré pour ce serveur.", style = MaterialTheme.typography.bodyMedium)
            TokenStatus.CHECKING -> Text("$key : vérification…", style = MaterialTheme.typography.bodyMedium)
            TokenStatus.TO_CONFIRM -> Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = key in ui.approvedTokens, onCheckedChange = { viewModel.approveToken(key, it) })
                Text(
                    "$key est déjà enregistré pour un autre serveur. L'autoriser aussi vers ${host.orEmpty()} ?",
                    modifier = Modifier.weight(1f),
                )
            }
            TokenStatus.MISSING -> OutlinedTextField(
                value = ui.typedTokens[key].orEmpty(),
                onValueChange = { viewModel.typeToken(key, it) },
                label = { Text(key) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ── Fields (response tree) ──────────────────────────────────────────────────

@Composable
private fun FieldsTab(ui: WidgetEditorUi, viewModel: WidgetEditorViewModel) {
    val test = ui.test
    if (test !is ApiTest.Loaded) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Testez d'abord l'API dans l'onglet Source : sa réponse s'affichera ici.")
        }
        return
    }
    val lines = remember(test.root, ui.expanded) { JsonTree.lines(test.root, ui.expanded) }
    val chosen = ui.draft.fields.mapTo(HashSet()) { it.jsonPath }
    Column(Modifier.fillMaxSize()) {
        Text(
            "Touchez une valeur pour l'ajouter au widget (${ui.draft.fields.size} champ(s)). Touchez { } ou [ ] pour déplier.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(16.dp, 8.dp),
        )
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            itemsIndexed(lines) { _, line ->
                when (line) {
                    is TreeLine.More -> Text(
                        "… ${line.count} de plus",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = (16 + line.depth * 16).dp, top = 4.dp, bottom = 4.dp),
                    )
                    is TreeLine.Node -> TreeNodeRow(
                        node = line,
                        chosen = line.path != null && line.path in chosen,
                        onClick = {
                            if (line.isContainer) viewModel.toggle(line.steps)
                            else if (line.path != null) viewModel.addField(line.steps)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TreeNodeRow(node: TreeLine.Node, chosen: Boolean, onClick: () -> Unit) {
    val marker = when {
        node.isContainer -> if (node.expanded) "▾ " else "▸ "
        chosen -> "✓ "
        else -> "+ "
    }
    val action = when {
        node.isContainer -> if (node.expanded) "Replier" else "Déplier"
        node.path == null -> "Clé illisible par le widget"
        chosen -> "Déjà ajouté"
        else -> "Ajouter"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = node.isContainer || (node.path != null && !chosen), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "${node.name} ${node.preview}, $action" }
            .padding(start = (16 + node.depth * 16).dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(marker, fontFamily = FontFamily.Monospace)
        Text(node.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(" : ", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            node.preview,
            color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

// ── Layout ──────────────────────────────────────────────────────────────────

/** Values of the draft's fields read from the test response (empty without a test). */
private fun previewValues(root: JsonElement?, draft: WidgetDraft): Map<String, String?> {
    if (root == null) return emptyMap()
    return draft.fields.associate { field ->
        field.id to try {
            JsonPathExtractor.read(root, field.jsonPath)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}

@Composable
private fun LayoutTab(ui: WidgetEditorUi, viewModel: WidgetEditorViewModel) {
    val draft = ui.draft
    val test = ui.test as? ApiTest.Loaded
    val values = remember(test?.root, draft.fields) { previewValues(test?.root, draft) }
    if (draft.fields.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Aucun champ : ajoutez-en depuis l'onglet Champs.")
        }
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LivePreview(draft, values, test?.at)
        Text("Champs (glisser ≡ pour réordonner)", style = MaterialTheme.typography.titleSmall)
        ReorderableFields(draft, values, viewModel)
    }
}

/** Live preview: the home card ([JsonWidgetContent]) with the test values, full view then compact view. */
@Composable
private fun LivePreview(draft: WidgetDraft, values: Map<String, String?>, testedAt: Long?) {
    val config = WidgetDrafts.toConfig(draft)
    val status = testedAt?.let {
        val now = System.currentTimeMillis()
        JsonWidgetStatus.Updated(JsonWidgetDisplay.formatTime(it, now, ZoneId.systemDefault()))
    } ?: JsonWidgetStatus.Waiting
    val title = config.label.ifBlank { JsonWidgetDisplay.FALLBACK_TITLE }
    // DSL of an opened file (T-76), evaluated off the main thread; null when the file has none.
    var dslFull by remember { mutableStateOf<DslView?>(null) }
    var dslCompact by remember { mutableStateOf<DslView?>(null) }
    LaunchedEffect(config, values) {
        dslFull = previewDsl(config, values, compact = false)
        dslCompact = previewDsl(config, values, compact = true)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        PreviewCard("Vue complète", JsonWidgetUi(title, JsonWidgetDisplay.rows(config, values), status, dslFull), Modifier.weight(3f))
        PreviewCard(
            "Vue compacte",
            JsonWidgetUi(title, JsonWidgetDisplay.rows(config, values, JsonWidgetDisplay.compactFields(config)), status, dslCompact),
            Modifier.weight(2f),
        )
    }
}

private suspend fun previewDsl(config: ApiWidgetConfig, values: Map<String, String?>, compact: Boolean): DslView? =
    if (config.dsl == null) {
        null
    } else {
        withContext(Dispatchers.Default) {
            val job = coroutineContext.job
            JsonWidgetDisplay.dsl(config, values, compact) { job.ensureActive() }
        }
    }

@Composable
private fun PreviewCard(caption: String, ui: JsonWidgetUi, modifier: Modifier) {
    Column(modifier) {
        Text(caption, style = MaterialTheme.typography.labelSmall)
        Surface(
            color = Color(0xFF263238),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp)) { JsonWidgetContent(ui) }
        }
    }
}

/**
 * The fields, reordered by dragging their handle (TalkBack: « Monter » / « Descendre » actions).
 * A drag moves the field by one place each time it passes half of its neighbour.
 */
@Composable
private fun ReorderableFields(draft: WidgetDraft, values: Map<String, String?>, viewModel: WidgetEditorViewModel) {
    val heights = remember { mutableStateMapOf<String, Int>() }
    var draggedId by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val fields by rememberUpdatedState(draft.fields)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        draft.fields.forEachIndexed { index, field ->
            // Keyed: the dragged field keeps its gesture when it changes place.
            key(field.id) {
                val dragged = draggedId == field.id
                Box(
                    modifier = Modifier
                        .zIndex(if (dragged) 1f else 0f)
                        .graphicsLayer { translationY = if (dragged) offset else 0f }
                        .onSizeChanged { heights[field.id] = it.height }
                        .semantics {
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction("Monter") { viewModel.updateDraft { WidgetDrafts.moveField(it, index, index - 1) }; true })
                                if (index < draft.fields.lastIndex) {
                                    add(CustomAccessibilityAction("Descendre") { viewModel.updateDraft { WidgetDrafts.moveField(it, index, index + 1) }; true })
                                }
                            }
                        },
                ) {
                    FieldCard(
                        field = field,
                        value = values[field.id],
                        hasValues = values.isNotEmpty(),
                        onChange = { change -> viewModel.updateDraft { WidgetDrafts.updateField(it, field.id, change) } },
                        onRemove = { viewModel.updateDraft { WidgetDrafts.removeField(it, field.id) } },
                        dragHandle = {
                            Icon(
                                Icons.Filled.Menu,
                                contentDescription = "Glisser pour réordonner",
                                modifier = Modifier
                                    .pointerInput(field.id) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggedId = field.id
                                                offset = 0f
                                            },
                                            onDragEnd = { draggedId = null; offset = 0f },
                                            onDragCancel = { draggedId = null; offset = 0f },
                                        ) { change, amount ->
                                            change.consume()
                                            offset += amount.y
                                            val current = fields.indexOfFirst { it.id == draggedId }
                                            if (current < 0) return@detectDragGestures
                                            val move = FieldReorder.step(
                                                offset,
                                                current,
                                                fields.map { heights[it.id] ?: 0 },
                                                8.dp.toPx(),
                                            ) ?: return@detectDragGestures
                                            viewModel.updateDraft { WidgetDrafts.moveField(it, move.from, move.to) }
                                            offset = move.offset
                                        }
                                    }
                                    .padding(8.dp),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FieldCard(
    field: FieldDraft,
    value: String?,
    hasValues: Boolean,
    onChange: ((FieldDraft) -> FieldDraft) -> Unit,
    onRemove: () -> Unit,
    dragHandle: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                dragHandle()
                OutlinedTextField(
                    value = field.label,
                    onValueChange = { label -> onChange { it.copy(label = label) } },
                    label = { Text("Libellé") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRemove) { Icon(Icons.Filled.Delete, contentDescription = "Retirer le champ ${field.label}") }
            }
            Text(
                field.jsonPath + if (hasValues) "  =  ${value ?: JsonWidgetDisplay.MISSING_VALUE}" else "",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                WidgetDrafts.FONT_SIZES.forEach { size ->
                    FilterChip(
                        selected = field.fontSize == size,
                        onClick = { onChange { it.copy(fontSize = size) } },
                        label = { Text("$size") },
                    )
                }
                FilterChip(selected = field.bold, onClick = { onChange { it.copy(bold = !it.bold) } }, label = { Text("Gras") })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                WidgetDrafts.PALETTE.forEach { hex ->
                    val argb = JsonWidgetDisplay.parseColor(hex) ?: JsonWidgetDisplay.DEFAULT_COLOR_ARGB
                    val selected = field.color.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(Color(argb.toInt()), CircleShape)
                            .border(if (selected) 3.dp else 1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .clickable(role = Role.RadioButton) { onChange { it.copy(color = hex) } }
                            .semantics { contentDescription = "Couleur $hex" + if (selected) ", choisie" else "" },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = field.inFull, onCheckedChange = { checked -> onChange { it.copy(inFull = checked) } })
                Text("Vue complète")
                Spacer(Modifier.width(12.dp))
                Checkbox(checked = field.inCompact, onCheckedChange = { checked -> onChange { it.copy(inCompact = checked) } })
                Text("Vue compacte")
            }
        }
    }
}

// ── Options ─────────────────────────────────────────────────────────────────

private fun intervalLabel(seconds: Int): String = if (seconds % 3600 == 0) "${seconds / 3600} h" else "${seconds / 60} min"

private val OPERATOR_LABELS = mapOf("eq" to "égal à", "gt" to "plus grand que", "lt" to "plus petit que", "contains" to "contient")

@Composable
private fun OptionsTab(ui: WidgetEditorUi, viewModel: WidgetEditorViewModel) {
    val draft = ui.draft
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = draft.name,
            onValueChange = { name -> viewModel.updateDraft { it.copy(name = name) } },
            label = { Text("Nom du widget") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Rafraîchissement", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val choices = (WidgetDrafts.INTERVALS + draft.pollingIntervalSec).distinct().sorted()
            choices.forEach { seconds ->
                FilterChip(
                    selected = draft.pollingIntervalSec == seconds,
                    onClick = { viewModel.updateDraft { it.copy(pollingIntervalSec = seconds) } },
                    label = { Text(intervalLabel(seconds)) },
                )
            }
        }
        Text(
            "En veille, le widget est rafraîchi au rythme choisi, jamais plus d'une fois toutes les 15 min " +
                "(minimum d'Android : 1 et 5 min valent 15 min). " +
                if (PollingDecision.hasEventInterval(draft.eventIntervalSec)) {
                    "Tant qu'un Screen State qui l'affiche est actif, il est rafraîchi toutes les ${draft.eventIntervalSec} s."
                } else {
                    "Il garde ce rythme même pendant un Screen State actif : le fichier ne déclare pas " +
                        "d'eventIntervalSec de 1 à 60 s (à ajouter à la main dans le fichier, puis l'importer)."
                },
            style = MaterialTheme.typography.bodySmall,
        )
        HorizontalDivider()
        TriggerSection(draft, viewModel)
    }
}

@Composable
private fun TriggerSection(draft: WidgetDraft, viewModel: WidgetEditorViewModel) {
    val trigger = draft.trigger
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Déclencher un Screen State", style = MaterialTheme.typography.titleSmall)
            Text("Quand un champ remplit une condition. L'état se crée ensuite dans l'éditeur de Screen States.", style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = trigger != null,
            enabled = draft.fields.isNotEmpty() || trigger != null,
            onCheckedChange = { on ->
                viewModel.updateDraft { d ->
                    d.copy(
                        trigger = if (!on) null else TriggerDraft(
                            stateId = WidgetDrafts.slug(d.name).ifEmpty { "etat" } + "_actif",
                            fieldId = d.fields.first().id,
                        ),
                    )
                }
            },
        )
    }
    if (trigger == null) return
    fun set(change: (TriggerDraft) -> TriggerDraft) = viewModel.updateDraft { d -> d.copy(trigger = d.trigger?.let(change)) }
    OutlinedTextField(
        value = trigger.stateId,
        onValueChange = { id -> set { it.copy(stateId = id) } },
        label = { Text("Identifiant de l'état") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    var menu by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Champ : " + (draft.fields.firstOrNull { it.id == trigger.fieldId }?.label ?: "à choisir"))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            draft.fields.forEach { field ->
                DropdownMenuItem(
                    text = { Text(field.label.ifBlank { field.id }) },
                    onClick = {
                        menu = false
                        set { it.copy(fieldId = field.id) }
                    },
                )
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        WidgetDrafts.OPERATORS.forEach { op ->
            FilterChip(
                selected = trigger.operator == op,
                onClick = { set { it.copy(operator = op) } },
                label = { Text(OPERATOR_LABELS[op] ?: op) },
            )
        }
    }
    OutlinedTextField(
        value = trigger.value,
        onValueChange = { value -> set { it.copy(value = value) } },
        label = { Text("Valeur") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
}
