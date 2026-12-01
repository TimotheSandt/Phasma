package com.phasma.launcher.widgets

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Origin (`scheme://host:port`) a widget's tokens are bound to (Q-15). Pure logic.
 *
 * The origin is read from the url as written in the widget file: a `{{KEY}}` placeholder in the
 * scheme, host or port is refused, so the origin shown to the user cannot change with a token
 * value (nor carry one). A url with userinfo (`@` before the host, even empty) is refused: a
 * placeholder there could turn into a path and move the host (CWE-346). The fetcher checks the
 * really resolved url again with [ofResolved] just before sending.
 */
object TokenOrigins {

    /** Origin of [urlTemplate], or null if it is not a valid http(s) url, has userinfo, or its origin contains a placeholder. */
    fun of(urlTemplate: String): String? {
        // Two different stand-ins: if the origin changes with them, a placeholder is part of it.
        val first = ofResolved(TokenPlaceholders.resolve(urlTemplate) { "a" })
        val second = ofResolved(TokenPlaceholders.resolve(urlTemplate) { "b" })
        if (hasUserInfo(urlTemplate)) return null
        return first?.takeIf { it == second }
    }

    /** Origin of a url with no placeholder left, or null if it is invalid or has userinfo. */
    fun ofResolved(url: String): String? {
        if (hasUserInfo(url)) return null
        val parsed = url.toHttpUrlOrNull() ?: return null
        if (parsed.encodedUsername.isNotEmpty() || parsed.encodedPassword.isNotEmpty()) return null
        return of(parsed)
    }

    /**
     * True if the authority of [url] (after `://`, up to the first `/`, `\`, `?` or `#`) holds an
     * `@`, raw or percent-encoded: then something is given before the host.
     */
    private fun hasUserInfo(url: String): Boolean {
        val start = url.indexOf("://").takeIf { it >= 0 }?.plus(3) ?: 0
        val end = url.indexOfAny(charArrayOf('/', '\\', '?', '#'), start).takeIf { it >= 0 } ?: url.length
        val authority = url.substring(start, end)
        return '@' in authority || authority.contains("%40", ignoreCase = true)
    }

    fun of(url: HttpUrl): String = "${url.scheme}://${url.host}:${url.port}"

    /** Host and port of [origin] for a message (`api.example.com`, or `host:8080` for a non-default port). */
    fun display(origin: String): String {
        val url = "$origin/".toHttpUrlOrNull() ?: return origin
        return if (url.port == HttpUrl.defaultPort(url.scheme)) url.host else "${url.host}:${url.port}"
    }
}
