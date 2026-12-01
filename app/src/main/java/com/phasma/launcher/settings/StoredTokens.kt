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
    @Suppress("unused") private val originMigration: TokenOriginMigration,
    private val tokens: TokenRepository,
) {
    suspend fun read(): List<StoredToken> = withContext(Dispatchers.IO) {
        tokens.getAllTokenKeys().sorted().map { StoredToken(it, tokens.allowedOrigins(it).orEmpty()) }
    }
}
