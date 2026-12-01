package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Result of checking a JSON widget file before it is imported. */
sealed interface JsonWidgetCheck {
    /** Valid file. [missingTokens] are the required `{{KEY}}` tokens not stored yet. */
    data class Ready(
        val jsonText: String,
        val config: ApiWidgetConfig,
        val missingTokens: List<String>,
    ) : JsonWidgetCheck

    /** Unusable file, with a message for the user. Nothing has been written. */
    data class Invalid(val message: String) : JsonWidgetCheck
}

/**
 * Imports a JSON widget (schema v1, T-37): checks the file, stores the missing tokens,
 * copies the file into the app's widgets directory and records a [WidgetType.JSON] entity.
 * Reading the user's file (content Uri) is done by the caller.
 */
@Singleton
class JsonWidgetImporter @Inject constructor(
    private val parser: JsonWidgetParser,
    private val tokenRepository: TokenRepository,
    private val widgetDao: WidgetDao,
    private val placementLock: WidgetPlacementLock,
) {

    /** Parses [jsonText] and lists the tokens still to be entered. Pure apart from token reads. */
    fun check(jsonText: String): JsonWidgetCheck {
        val config = try {
            parser.parse(jsonText)
        } catch (e: IllegalArgumentException) {
            return JsonWidgetCheck.Invalid("Fichier de widget invalide : ${e.message}")
        }
        val missing = config.requiredTokenKeys().filter { tokenRepository.getToken(it) == null }
        return JsonWidgetCheck.Ready(jsonText, config, missing)
    }

    /**
     * Stores [tokens] (every missing token must have a non-blank value), copies the file to
     * [widgetsDir] and inserts the entity on page [pageId], in the first free area of [grid] high
     * enough for its fields: full width if possible, otherwise narrower ([WidgetGrid.findJsonSpot]).
     * The copy is removed if a token write or the insert fails, or on cancellation.
     * The free area is looked up and taken under [WidgetPlacementLock], shared with the other
     * placement paths, so a concurrent add cannot take it in between.
     * @throws NoRoomForWidgetException (before anything is written) if the page has no such area.
     */
    suspend fun commit(
        ready: JsonWidgetCheck.Ready,
        tokens: Map<String, String>,
        widgetsDir: File,
        pageId: String,
        grid: GridSize,
    ): WidgetEntity {
        val absent = ready.missingTokens.filter { tokens[it].isNullOrBlank() }
        require(absent.isEmpty()) { "Tokens manquants : ${absent.joinToString()}" }
        return placementLock.withLock { place(ready, tokens, widgetsDir, pageId, grid) }
    }

    private suspend fun place(
        ready: JsonWidgetCheck.Ready,
        tokens: Map<String, String>,
        widgetsDir: File,
        pageId: String,
        grid: GridSize,
    ): WidgetEntity {
        val shownFields = ready.config.layouts?.full?.takeIf { it.isNotEmpty() }?.size ?: ready.config.fields.size
        val occupied = WidgetGrid.resolve(
            SystemWidgetPlacement.drawable(widgetDao.getWidgetsForPage(pageId).first()),
            grid,
        ).placed.values
        val spot = WidgetGrid.findJsonSpot(WidgetGrid.jsonWidgetHeight(shownFields, grid), occupied, grid)
            ?: throw NoRoomForWidgetException()

        val widgetId = "json-${safeFileStem(ready.config.id)}-${UUID.randomUUID().toString().take(8)}"
        val file = File(widgetsDir, "$widgetId.json")
        try {
            withContext(Dispatchers.IO) {
                if (!widgetsDir.isDirectory && !widgetsDir.mkdirs()) {
                    throw IOException("Impossible de créer ${widgetsDir.path}")
                }
                file.writeText(ready.jsonText)
                // Disk + Keystore work: off the main thread. A failure removes the copy (catch below).
                ready.missingTokens.forEach { tokenRepository.setToken(it, tokens.getValue(it)) }
            }

            val entity = WidgetEntity(
                widgetId = widgetId,
                type = WidgetType.JSON,
                jsonConfigPath = file.absolutePath,
                pageId = pageId,
                x = spot.x.toFloat(),
                y = spot.y.toFloat(),
                width = spot.width,
                height = spot.height,
            )
            widgetDao.insert(entity)
            return entity
        } catch (e: Throwable) {
            // Also on cancellation: NonCancellable lets the cleanup run before rethrowing.
            // Keep the copy when the row was committed just before the cancellation.
            withContext(NonCancellable + Dispatchers.IO) {
                val committed = runCatching { widgetDao.getById(widgetId) != null }.getOrDefault(false)
                if (!committed) file.delete()
            }
            throw e
        }
    }

    companion object {
        /** Upper bound for an imported file: a widget description is a few kilobytes. */
        const val MAX_FILE_BYTES = 256 * 1024

        /** Page id used for widgets placed on home page [index]: same convention as Android widgets (Q-06). */
        fun homePageId(index: Int): String = SystemWidgetPlacement.pageIdFor(index)

        internal fun safeFileStem(id: String): String =
            id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40).ifEmpty { "widget" }
    }
}

/**
 * Reads [input] as UTF-8, refusing anything larger than [maxBytes].
 * @throws IOException if the stream is too large or cannot be read.
 */
fun readLimitedUtf8(input: InputStream, maxBytes: Int = JsonWidgetImporter.MAX_FILE_BYTES): String {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        out.write(buffer, 0, read)
        if (out.size() > maxBytes) throw IOException("Fichier trop gros (plus de ${maxBytes / 1024} Ko)")
    }
    return out.toString(Charsets.UTF_8.name())
}
