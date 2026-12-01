package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Soft migration of the tokens stored before origin binding (Q-15): a token with no bound origin
 * is bound to the origin of the first saved JSON widget (table order) that already uses it.
 * A token used by no saved widget stays unbound: it is never sent, and the next import that
 * needs it asks for it again. Idempotent (only unbound tokens are touched); runs once per
 * process, before an import is checked and before a polling round.
 */
@Singleton
class TokenOriginMigration @Inject constructor(
    private val widgetDao: WidgetDao,
    private val parser: JsonWidgetParser,
    private val configReader: WidgetConfigReader,
    private val tokens: TokenRepository,
) {
    private val mutex = Mutex()
    @Volatile private var done = false

    /** Runs [migrate] until it succeeds once in this process. Never throws (except cancellation). */
    suspend fun ensureMigrated() {
        if (done) return
        mutex.withLock {
            if (done) return
            done = try {
                withContext(Dispatchers.IO) { migrate() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false // database or secret store unreadable: tried again next time
            }
        }
    }

    /** @return true if every binding it decided was written. */
    internal suspend fun migrate(): Boolean {
        val unbound = tokens.getAllTokenKeys().filterTo(LinkedHashSet()) { tokens.allowedOrigins(it) == null }
        if (unbound.isEmpty()) return true
        var complete = true
        for (widget in widgetDao.getJsonWidgets()) {
            if (unbound.isEmpty()) break
            val path = widget.jsonConfigPath?.takeIf { it.isNotBlank() } ?: continue
            val config = try {
                parser.parse(configReader.read(path))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue // unreadable widget: it cannot claim a token
            }
            val origin = TokenOrigins.of(config.api.url) ?: continue
            for (key in config.requiredTokenKeys()) {
                if (!unbound.remove(key)) continue
                try {
                    tokens.setAllowedOrigins(key, setOf(origin))
                } catch (e: IllegalStateException) {
                    complete = false
                }
            }
        }
        return complete
    }
}
