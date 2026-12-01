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
    /**
     * Valid file whose API is at [origin] ([TokenOrigins]). [missingTokens] are the required
     * `{{KEY}}` tokens to enter: not stored, or stored without any bound origin (Q-15).
     * [tokensToConfirm] are stored tokens bound to other origins only: the user must allow
     * each of them for [origin] explicitly, or nothing is imported.
     */
    data class Ready(
        val jsonText: String,
        val config: ApiWidgetConfig,
        val missingTokens: List<String>,
        val origin: String,
        val tokensToConfirm: List<String>,
    ) : JsonWidgetCheck

    /** Unusable file, with a message for the user. Nothing has been written. */
    data class Invalid(val message: String) : JsonWidgetCheck
}

/**
 * Imports a JSON widget (schema v1, T-37): checks the file, stores the missing tokens bound to
 * the widget's origin, copies the file into the app's widgets directory and records a
 * [WidgetType.JSON] entity. Reading the user's file (content Uri) is done by the caller.
 */
@Singleton
class JsonWidgetImporter @Inject constructor(
    private val parser: JsonWidgetParser,
    private val tokenRepository: TokenRepository,
    private val widgetDao: WidgetDao,
    private val placementLock: WidgetPlacementLock,
    private val originMigration: TokenOriginMigration,
    private val pageBounds: WidgetPageBounds,
    private val pageApps: PageApps,
) {

    /**
     * Parses [jsonText] and lists the tokens still to be entered or to be allowed for its origin.
     * Old tokens are bound to their widgets first ([TokenOriginMigration]), so that an import
     * cannot take an unbound token used by a saved widget.
     */
    suspend fun check(jsonText: String): JsonWidgetCheck {
        val config = try {
            parser.parse(jsonText)
        } catch (e: IllegalArgumentException) {
            return JsonWidgetCheck.Invalid("Fichier de widget invalide : ${e.message}")
        }
        val origin = TokenOrigins.of(config.api.url) ?: return JsonWidgetCheck.Invalid(
            "Fichier de widget invalide : api.url doit être une adresse http(s) valide, sans token dans le schéma, l'hôte ou le port",
        )
        originMigration.ensureMigrated()
        val needs = withContext(Dispatchers.IO) { tokenNeeds(config, origin) }
        return JsonWidgetCheck.Ready(jsonText, config, needs.missing, origin, needs.toConfirm)
    }

    /**
     * Token needs of [config] at its origin, as [check] computes them, without requiring a
     * complete file (the widget editor asks for tokens before any field is chosen, T-75).
     * Null if the API url has no valid origin ([TokenOrigins]).
     */
    suspend fun tokenNeedsFor(config: ApiWidgetConfig): JsonWidgetTokenNeeds? {
        val origin = TokenOrigins.of(config.api.url) ?: return null
        originMigration.ensureMigrated()
        val needs = withContext(Dispatchers.IO) { tokenNeeds(config, origin) }
        return JsonWidgetTokenNeeds(origin, needs.missing, needs.toConfirm)
    }

    private class TokenNeeds(val missing: List<String>, val toConfirm: List<String>)

    /** Disk + Keystore reads: call off the main thread. */
    private fun tokenNeeds(config: ApiWidgetConfig, origin: String): TokenNeeds {
        val missing = mutableListOf<String>()
        val toConfirm = mutableListOf<String>()
        for (key in config.requiredTokenKeys()) {
            val origins = tokenRepository.allowedOrigins(key)
            when {
                tokenRepository.getToken(key) == null || origins == null -> missing += key
                origin !in origins -> toConfirm += key
            }
        }
        return TokenNeeds(missing, toConfirm)
    }

    /**
     * Stores [tokens] bound to the widget's origin (every missing token must have a non-blank
     * value), adds that origin to the stored tokens listed in [approvedTokens] (every token to
     * confirm must be there), copies the file to [widgetsDir] and inserts the entity on page
     * [pageId], in the first free area of [grid] (around its widgets and pinned apps) high enough for its fields: full width if
     * possible, otherwise narrower ([WidgetGrid.findJsonSpot]).
     * The token needs are checked again here (they may have changed since [check]).
     * The copy is removed, and the origins added to approved tokens are taken back, if a token
     * write or the insert fails, or on cancellation.
     * The free area is looked up and taken under [WidgetPlacementLock], shared with the other
     * placement paths, so a concurrent add cannot take it in between.
     * @throws IllegalArgumentException (before anything is written) if a token is missing or not approved.
     * @throws WidgetPageGoneException (before anything is written) if [pageId] is not a home page that exists.
     * With [at] (a favorite group's page, T-73), the widget takes that area instead, if it is still free.
     * @throws NoRoomForWidgetException (before anything is written) if the page has no such area.
     */
    suspend fun commit(
        ready: JsonWidgetCheck.Ready,
        tokens: Map<String, String>,
        widgetsDir: File,
        pageId: String,
        grid: GridSize,
        approvedTokens: Set<String> = emptySet(),
        at: GridRect? = null,
    ): WidgetEntity {
        val origin = TokenOrigins.of(ready.config.api.url)
        requireNotNull(origin) { "Adresse de l'API invalide" }
        val needs = withContext(Dispatchers.IO) { tokenNeeds(ready.config, origin) }
        val absent = needs.missing.filter { tokens[it].isNullOrBlank() }
        require(absent.isEmpty()) { "Tokens manquants : ${absent.joinToString()}" }
        val notApproved = needs.toConfirm.filter { it !in approvedTokens }
        require(notApproved.isEmpty()) {
            "Token(s) ${notApproved.joinToString()} non autorisé(s) vers ${TokenOrigins.display(origin)}"
        }
        return placementLock.withLock {
            place(ready, origin, needs, tokens, widgetsDir, pageId, grid, at)
        }
    }

    /**
     * Replaces the configuration of the existing JSON widget [widgetId] with [ready] (widget
     * editor, T-75): same widget id, page, position, size and depth; only the file changes.
     * Tokens are checked and stored as in [commit]. The new text is written to a new file in
     * [widgetsDir] and the row points to it (the home card is keyed by that path, so it reads the
     * new config), then the previous copy is deleted (only if it lies in [widgetsDir]).
     * On failure or cancellation before the row is updated, the new file is removed and the
     * origins added to approved tokens are taken back; the widget keeps its previous config.
     * @throws IllegalArgumentException (before anything is written) if a token is missing or not approved.
     * @throws WidgetGoneException (before anything is written) if the widget is not a stored JSON widget.
     */
    suspend fun replace(
        widgetId: String,
        ready: JsonWidgetCheck.Ready,
        tokens: Map<String, String>,
        widgetsDir: File,
        approvedTokens: Set<String> = emptySet(),
    ): WidgetEntity {
        val origin = TokenOrigins.of(ready.config.api.url)
        requireNotNull(origin) { "Adresse de l'API invalide" }
        val needs = withContext(Dispatchers.IO) { tokenNeeds(ready.config, origin) }
        val absent = needs.missing.filter { tokens[it].isNullOrBlank() }
        require(absent.isEmpty()) { "Tokens manquants : ${absent.joinToString()}" }
        val notApproved = needs.toConfirm.filter { it !in approvedTokens }
        require(notApproved.isEmpty()) {
            "Token(s) ${notApproved.joinToString()} non autorisé(s) vers ${TokenOrigins.display(origin)}"
        }
        // Under the placement lock: a move writes the stored row, never a stale copy of it.
        return placementLock.withLock {
            val stored = widgetDao.getById(widgetId)?.takeIf { it.type == WidgetType.JSON }
                ?: throw WidgetGoneException()
            val file = File(widgetsDir, "$widgetId-${UUID.randomUUID().toString().take(8)}.json")
            val previousOrigins = mutableMapOf<String, Set<String>>()
            var updated = false
            try {
                withContext(Dispatchers.IO) {
                    if (!widgetsDir.isDirectory && !widgetsDir.mkdirs()) {
                        throw IOException("Impossible de créer ${widgetsDir.path}")
                    }
                    file.writeText(ready.jsonText)
                    needs.missing.forEach {
                        tokenRepository.setToken(it, tokens.getValue(it))
                        tokenRepository.setAllowedOrigins(it, setOf(origin))
                    }
                    needs.toConfirm.forEach { key ->
                        val before = tokenRepository.allowedOrigins(key).orEmpty()
                        previousOrigins[key] = before
                        tokenRepository.setAllowedOrigins(key, before + origin)
                    }
                }
                val entity = stored.copy(jsonConfigPath = file.absolutePath)
                widgetDao.update(entity)
                updated = true
                stored.jsonConfigPath?.takeIf { it.isNotBlank() }?.let { old ->
                    withContext(NonCancellable + Dispatchers.IO) {
                        JsonWidgetRepository.deleteConfigCopy(File(old), widgetsDir)
                    }
                }
                entity
            } catch (e: Throwable) {
                if (!updated) {
                    // As in place(): keep the new file if the row may already point to it.
                    withContext(NonCancellable + Dispatchers.IO) {
                        val committed: Boolean? = try {
                            widgetDao.getById(widgetId)?.jsonConfigPath == file.absolutePath
                        } catch (readError: Exception) {
                            null
                        }
                        if (committed == false) {
                            file.delete()
                            previousOrigins.forEach { (key, before) -> runCatching { tokenRepository.setAllowedOrigins(key, before) } }
                        }
                    }
                }
                throw e
            }
        }
    }

    private suspend fun place(
        ready: JsonWidgetCheck.Ready,
        origin: String,
        needs: TokenNeeds,
        tokens: Map<String, String>,
        widgetsDir: File,
        pageId: String,
        grid: GridSize,
        at: GridRect?,
    ): WidgetEntity {
        val pageIndex = SystemWidgetPlacement.pageIndexOf(pageId)
        if (pageIndex == null || pageIndex !in 0 until pageBounds.homePageCount()) throw WidgetPageGoneException()
        val shownFields = JsonWidgetDisplay.shownFields(ready.config).size // same rows as the card
        // One grid for widgets and pinned apps (Q-10): the card goes around both.
        val occupied = WidgetGrid.resolveHome(
            SystemWidgetPlacement.drawable(widgetDao.getWidgetsForPage(pageId).first()),
            pageApps.appsOn(pageIndex),
            grid,
        ).placed.values
        val spot = if (at != null) {
            at.takeIf { WidgetGrid.canPlace(it, occupied, grid) }
        } else {
            WidgetGrid.findJsonSpot(WidgetGrid.jsonWidgetHeight(shownFields, grid), occupied, grid)
        } ?: throw NoRoomForWidgetException()

        val widgetId = "json-${safeFileStem(ready.config.id)}-${UUID.randomUUID().toString().take(8)}"
        val file = File(widgetsDir, "$widgetId.json")
        // Origins of the approved tokens before this import, put back if it fails.
        val previousOrigins = mutableMapOf<String, Set<String>>()
        try {
            withContext(Dispatchers.IO) {
                if (!widgetsDir.isDirectory && !widgetsDir.mkdirs()) {
                    throw IOException("Impossible de créer ${widgetsDir.path}")
                }
                file.writeText(ready.jsonText)
                // Disk + Keystore work: off the main thread. A failure removes the copy (catch below).
                needs.missing.forEach {
                    tokenRepository.setToken(it, tokens.getValue(it))
                    tokenRepository.setAllowedOrigins(it, setOf(origin))
                }
                needs.toConfirm.forEach { key ->
                    val before = tokenRepository.allowedOrigins(key).orEmpty()
                    previousOrigins[key] = before
                    tokenRepository.setAllowedOrigins(key, before + origin)
                }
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
            // Keep the copy when the row was committed just before the cancellation, and when the
            // row cannot be read back (unknown: a saved widget must never lose its file). The
            // first error [e] is the one rethrown.
            withContext(NonCancellable + Dispatchers.IO) {
                val committed: Boolean? = try {
                    widgetDao.getById(widgetId) != null
                } catch (readError: Exception) {
                    null
                }
                if (committed == false) {
                    file.delete()
                    previousOrigins.forEach { (key, before) -> runCatching { tokenRepository.setAllowedOrigins(key, before) } }
                }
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

/** Token needs of a widget at [origin]: see [JsonWidgetCheck.Ready] for [missing] and [toConfirm]. */
data class JsonWidgetTokenNeeds(
    val origin: String,
    val missing: List<String>,
    val toConfirm: List<String>,
)

/** The widget to modify is no longer stored (removed meanwhile), or is not a JSON widget. */
class WidgetGoneException : IllegalStateException("Ce widget n'existe plus")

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
