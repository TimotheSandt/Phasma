package com.phasma.launcher.widgets.favorites

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.JsonWidgetCheck
import com.phasma.launcher.widgets.JsonWidgetImporter
import com.phasma.launcher.widgets.JsonWidgetParser
import com.phasma.launcher.widgets.NoRoomForWidgetException
import com.phasma.launcher.widgets.OfficialWidgets
import com.phasma.launcher.widgets.SystemWidgetPlacement
import com.phasma.launcher.widgets.WidgetConfigReader
import com.phasma.launcher.widgets.WidgetHostManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** An imported JSON widget offered in the picker's "PHASMA" tab (T-72): a tap places a copy of it. */
data class JsonWidgetChoice(
    val widgetId: String,
    val label: String,
    val pageIndex: Int?,
    val template: FavoriteTemplate,
)

/**
 * Favorite groups (T-73) and the JSON widgets of the picker's "PHASMA" tab (T-72). Every write
 * runs in [viewModelScope]; failures and confirmations come back once through [messages].
 */
@HiltViewModel
class WidgetFavoritesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: FavoriteGroupsRepository,
    widgetDao: WidgetDao,
    private val configReader: WidgetConfigReader,
    private val parser: JsonWidgetParser,
    private val jsonImporter: JsonWidgetImporter,
    private val hostManager: WidgetHostManager,
) : ViewModel() {

    private val _messages = Channel<String>(Channel.BUFFERED)

    /** User-facing messages (each delivered once), shown as a Toast. */
    val messages: Flow<String> = _messages.receiveAsFlow()

    val groups: StateFlow<List<FavoriteGroup>> = repository.groups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Imported JSON widgets, one per distinct file, files read off the main thread. */
    val jsonWidgets: StateFlow<List<JsonWidgetChoice>?> = widgetDao.observeJsonWidgets()
        .map { rows -> rows.mapNotNull { jsonChoice(it) }.distinctBy { it.template.jsonText } }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun jsonChoice(widget: WidgetEntity): JsonWidgetChoice? = try {
        val text = configReader.read(widget.jsonConfigPath ?: return null)
        val config = parser.parse(text)
        JsonWidgetChoice(
            widgetId = widget.widgetId,
            label = config.label,
            pageIndex = SystemWidgetPlacement.pageIndexOf(widget.pageId),
            template = FavoriteTemplates.json(config.id, config.label, text, widget.width, widget.height),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "JSON widget ${widget.widgetId} not listed", e)
        null
    }

    fun createGroup(name: String?) = launchWrite("Groupe non créé") { repository.createGroup(name) }

    fun rename(groupId: Long, name: String) = launchWrite("Groupe non renommé") {
        if (!repository.rename(groupId, name)) _messages.send("Nom vide : groupe non renommé")
    }

    fun deleteGroup(groupId: Long) = launchWrite("Groupe non supprimé") { repository.deleteGroup(groupId) }

    fun removeWidget(widgetId: Long) = launchWrite("Widget non retiré") { repository.removeWidget(widgetId) }

    fun moveWidget(widgetId: Long, offset: Int) = launchWrite("Ordre non enregistré") { repository.moveWidget(widgetId, offset) }

    /** Adds [template] to group [groupId], or to a new group named [newGroupName] when [groupId] is null. */
    fun addToGroup(groupId: Long?, newGroupName: String?, template: FavoriteTemplate) = launchWrite("Favori non ajouté") {
        val target = groupId ?: repository.createGroup(newGroupName)
        val name = repository.group(target)?.name ?: ""
        _messages.send(
            when (repository.add(target, template)) {
                AddFavoriteResult.ADDED -> "« ${template.label} » ajouté à « $name »"
                AddFavoriteResult.ALREADY_THERE -> "« ${template.label} » est déjà dans « $name »"
                AddFavoriteResult.GROUP_GONE -> "Ce groupe n'existe plus"
            },
        )
    }

    /** Adds the placed widget [widget] (long press on home, T-73) to a group; see [addToGroup]. */
    fun addPlacedToGroup(groupId: Long?, newGroupName: String?, widget: WidgetEntity) {
        viewModelScope.launch {
            val template = templateOf(widget)
            if (template == null) _messages.send("Ce widget ne peut pas être mis en favori") else addToGroup(groupId, newGroupName, template)
        }
    }

    private suspend fun templateOf(widget: WidgetEntity): FavoriteTemplate? = withContext(Dispatchers.IO) {
        when (widget.type) {
            WidgetType.OFFICIAL -> OfficialWidgets.kindOf(widget)?.let { FavoriteTemplates.official(it).copy(width = widget.width, height = widget.height) }
            WidgetType.JSON -> jsonChoice(widget)?.template
            WidgetType.SYSTEM -> hostManager.getWidgetInfo(widget.appWidgetId)?.let { info ->
                val pm = context.packageManager
                val app = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() }
                    .getOrDefault(info.provider.packageName)
                FavoriteTemplates.system(info.provider.flattenToString(), app, info.loadLabel(pm), widget.width to widget.height)
            }
            else -> null
        }
    }

    /** Places a copy of a JSON widget ([template] of kind JSON) on home page [pageIndex]. */
    fun addJsonCopy(template: FavoriteTemplate, pageIndex: Int, grid: GridSize) {
        val text = template.jsonText ?: return
        viewModelScope.launch {
            try {
                when (val check = jsonImporter.check(text)) {
                    is JsonWidgetCheck.Invalid -> _messages.send("Fichier du widget invalide : ${check.message}")
                    is JsonWidgetCheck.Ready -> if (check.missingTokens.isNotEmpty() || check.tokensToConfirm.isNotEmpty()) {
                        _messages.send("Ce widget demande des tokens : importez à nouveau son fichier")
                    } else {
                        jsonImporter.commit(check, emptyMap(), File(context.filesDir, "widgets"), SystemWidgetPlacement.pageIdFor(pageIndex), grid)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NoRoomForWidgetException) {
                _messages.send(e.message ?: "Plus de place sur cette page")
            } catch (e: Exception) {
                Log.w(TAG, "JSON copy failed", e)
                _messages.send("Widget non ajouté : ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun launchWrite(failure: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, failure, e)
                _messages.send(failure)
            }
        }
    }

    private companion object {
        const val TAG = "WidgetFavorites"
    }
}
