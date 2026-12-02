package com.phasma.launcher.settings

import com.phasma.launcher.widgets.TokenOriginMigration
import com.phasma.launcher.widgets.TokenRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** A stored widget token (T-64): its name and the origins it may be sent to; never its value. */
data class StoredToken(val key: String, val origins: Set<String>)

/** Reads the stored widget tokens for the settings screen, sorted by name, off the main thread. */
class StoredTokensReader @Inject constructor(
    private val originMigration: TokenOriginMigration,
    private val tokens: TokenRepository,
) {
    /**
     * Binds the tokens saved before Q-15 first ([TokenOriginMigration], as the import and the
     * polling do), so that the origins shown are those the token will really be sent to.
     */
    suspend fun read(): List<StoredToken> = withContext(Dispatchers.IO) {
        originMigration.ensureMigrated()
        tokens.getAllTokenKeys().sorted().map { StoredToken(it, tokens.allowedOrigins(it).orEmpty()) }
    }
}
