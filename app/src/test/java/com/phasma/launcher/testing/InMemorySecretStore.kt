package com.phasma.launcher.testing

import com.phasma.launcher.core.security.LegacyTokenMigration
import com.phasma.launcher.core.security.SecretStore
import com.phasma.launcher.widgets.TokenRepository

/** Map-backed [SecretStore] for JVM tests (no encryption: the real cipher is tested apart). */
class InMemorySecretStore(initial: Map<String, String> = emptyMap()) : SecretStore {
    private val values = initial.toMutableMap()
    override fun get(key: String): String? = values[key]
    override fun set(key: String, value: String) { values[key] = value }
    override fun remove(key: String) { values.remove(key) }
    override fun contains(key: String): Boolean = key in values
    override fun keys(): Set<String> = values.keys.toSet()
}

/** A migration that finds no old file. */
fun noLegacyMigration(target: SecretStore): LegacyTokenMigration =
    LegacyTokenMigration(
        object : LegacyTokenMigration.LegacyTokenSource {
            override fun exists() = false
            override fun readAll(): Map<String, String> = error("not called")
            override fun delete(): Boolean = error("not called")
        },
        target,
        report = {},
    )

/**
 * [TokenRepository] over an in-memory store holding [tokens], with nothing to migrate.
 * [origins] binds tokens to the origins they may be sent to (unbound tokens are sent nowhere).
 */
fun tokenRepositoryOf(
    tokens: Map<String, String> = emptyMap(),
    origins: Map<String, Set<String>> = emptyMap(),
): TokenRepository {
    val store = InMemorySecretStore(tokens)
    return TokenRepository(store, noLegacyMigration(store)).apply {
        origins.forEach { (key, allowed) -> setAllowedOrigins(key, allowed) }
    }
}
