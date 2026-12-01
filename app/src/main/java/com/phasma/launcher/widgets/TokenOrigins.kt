package com.phasma.launcher.widgets

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Origin (`scheme://host:port`) a widget's tokens are bound to (Q-15). Pure logic.
 *
 * The origin is read from the url as written in the widget file: a `{{KEY}}` placeholder in the
 * scheme, host or port is refused, so the origin shown to the user and checked before each call
 * cannot change with a token value (nor carry one).
 */
object TokenOrigins {

    /** Origin of [urlTemplate], or null if it is not a valid http(s) url or its origin contains a placeholder. */
    fun of(urlTemplate: String): String? {
        // Two different stand-ins: if the origin changes with them, a placeholder is part of it.
        val first = TokenPlaceholders.resolve(urlTemplate) { "a" }.toHttpUrlOrNull()?.let(::of)
        val second = TokenPlaceholders.resolve(urlTemplate) { "b" }.toHttpUrlOrNull()?.let(::of)
        return first?.takeIf { it == second }
    }

    fun of(url: HttpUrl): String = "${url.scheme}://${url.host}:${url.port}"

    /** Host and port of [origin] for a message (`api.example.com`, or `host:8080` for a non-default port). */
    fun display(origin: String): String {
        val url = "$origin/".toHttpUrlOrNull() ?: return origin
        return if (url.port == HttpUrl.defaultPort(url.scheme)) url.host else "${url.host}:${url.port}"
    }
}
