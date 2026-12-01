package com.phasma.launcher.widgets.favorites

import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.phasma.launcher.core.data.entity.FavoriteWidgetEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.JsonWidgetCheck
import com.phasma.launcher.widgets.JsonWidgetImporter
import com.phasma.launcher.widgets.NoRoomForWidgetException
import com.phasma.launcher.widgets.OfficialWidgets
import com.phasma.launcher.widgets.SystemWidgetPlacement
import com.phasma.launcher.widgets.SystemWidgetRepository
import com.phasma.launcher.widgets.WidgetHostManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** What [FavoritePageFiller.fill] did: widgets placed, and the names of those left out with why. */
data class FavoritePageFill(val placed: Int, val skipped: List<String>)

/**
 * Places a new copy of every widget of a favorite group on a home page (T-73, "Créer une page avec
 * ce groupe"), at the areas of [FavoritePagePlanner]. Official widgets are placed as is; a JSON
 * widget is imported again from its stored file (its tokens must already be stored and allowed for
 * its API); an Android widget is bound silently, only if the user already allowed PHASMA to bind
 * widgets and it needs no configuration screen. Anything else is skipped and named in the result.
 */
@Singleton
class FavoritePageFiller @Inject constructor(
    @ApplicationContext private val context: Context,
    private val favorites: FavoriteGroupsRepository,
    private val systemWidgets: SystemWidgetRepository,
    private val hostManager: WidgetHostManager,
    private val jsonImporter: JsonWidgetImporter,
) {

    suspend fun fill(groupId: Long, pageIndex: Int, grid: GridSize): FavoritePageFill {
        val entries = favorites.widgetsOf(groupId)
        val plan = FavoritePagePlanner.plan(entries, grid)
        val byId = entries.associateBy { it.id }
        val skipped = plan.skipped.mapNotNull { byId[it]?.let { e -> "${e.label} (pas de place)" } }.toMutableList()
        var placed = 0
        for ((id, rect) in plan.placed) {
            val entry = byId.getValue(id)
            val failure = try {
                place(entry, pageIndex, rect, grid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Favorite ${entry.id} not placed", e)
                "erreur"
            }
            if (failure == null) placed++ else skipped += "${entry.label} ($failure)"
        }
        return FavoritePageFill(placed, skipped)
    }

    /** Places [entry] at [rect]; null when done, else why not (in French, shown to the user). */
    private suspend fun place(entry: FavoriteWidgetEntity, pageIndex: Int, rect: GridRect, grid: GridSize): String? {
        val pageId = SystemWidgetPlacement.pageIdFor(pageIndex)
        return when (FavoriteGroups.kindOf(entry)) {
            FavoriteKind.OFFICIAL -> {
                val kind = FavoriteGroups.officialKindOf(entry) ?: return "widget inconnu"
                val widget = WidgetEntity(widgetId = OfficialWidgets.widgetIdFor(kind), type = WidgetType.OFFICIAL, pageId = pageId).at(rect)
                if (systemWidgets.insertAt(widget, grid)) null else "pas de place"
            }
            FavoriteKind.SYSTEM -> placeSystem(entry, pageId, rect, grid)
            FavoriteKind.JSON -> placeJson(entry, pageId, rect, grid)
            null -> "widget inconnu"
        }
    }

    private suspend fun placeSystem(entry: FavoriteWidgetEntity, pageId: String, rect: GridRect, grid: GridSize): String? {
        val provider = ComponentName.unflattenFromString(entry.ref) ?: return "widget inconnu"
        // Binder calls: off the main thread.
        val id = withContext(Dispatchers.IO) { hostManager.allocateWidgetId() }
        var kept = false
        try {
            val bound = withContext(Dispatchers.IO) { hostManager.bindIfAllowed(id, provider) }
            if (!bound) return "autorisation à donner : ajoutez-le depuis le sélecteur"
            if (withContext(Dispatchers.IO) { hostManager.getWidgetInfo(id)?.configure } != null) {
                return "à configurer : ajoutez-le depuis le sélecteur"
            }
            val widget = WidgetEntity(widgetId = SystemWidgetPlacement.widgetIdFor(id), type = WidgetType.SYSTEM, appWidgetId = id, pageId = pageId).at(rect)
            kept = systemWidgets.insertAt(widget, grid)
            return if (kept) null else "pas de place"
        } finally {
            // Also when cancelled: the id must not stay bound without a row (revue #66).
            if (!kept) withContext(NonCancellable + Dispatchers.IO) { hostManager.deleteWidget(id) }
        }
    }

    private suspend fun placeJson(entry: FavoriteWidgetEntity, pageId: String, rect: GridRect, grid: GridSize): String? {
        val text = entry.jsonText ?: return "fichier absent"
        return when (val check = jsonImporter.check(text)) {
            is JsonWidgetCheck.Invalid -> "fichier invalide"
            is JsonWidgetCheck.Ready -> {
                if (check.missingTokens.isNotEmpty() || check.tokensToConfirm.isNotEmpty()) return "tokens à saisir : importez le fichier"
                try {
                    jsonImporter.commit(check, emptyMap(), File(context.filesDir, "widgets"), pageId, grid, at = rect)
                    null
                } catch (e: NoRoomForWidgetException) {
                    // Area taken since the plan, or page gone: same reason as the other kinds (revue #66).
                    "pas de place"
                }
            }
        }
    }

    private fun WidgetEntity.at(rect: GridRect) =
        copy(x = rect.x.toFloat(), y = rect.y.toFloat(), width = rect.width, height = rect.height)

    private companion object {
        const val TAG = "FavoritePage"
    }
}

/** Message shown once a favorite group's page is made (T-73). */
object FavoritePageMessages {
    fun summary(pageIndex: Int, fill: FavoritePageFill): String {
        val placed = when (fill.placed) {
            0 -> "aucun widget placé"
            1 -> "1 widget placé"
            else -> "${fill.placed} widgets placés"
        }
        val skipped = if (fill.skipped.isEmpty()) "" else ". Non placés : ${fill.skipped.joinToString()}"
        return "Page ${pageIndex + 1} créée : $placed$skipped"
    }
}
