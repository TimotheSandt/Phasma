package com.phasma.launcher.widgets

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One API call for a JSON widget (T-38): resolves `{{TOKEN}}` references in the URL and headers,
 * only for tokens bound to the url's origin ([TokenRepository.isAllowed], Q-15), calls the API and extracts the configured fields. Never throws for network, HTTP or content
 * errors: they come back as [FetchResult.Failure] with a message that contains no token value.
 *
 * Kept apart from `WidgetPollingWorker` so it can be tested on the JVM with MockWebServer.
 */
@Singleton
class WidgetDataFetcher @Inject constructor(
    client: OkHttpClient,
    private val tokenRepository: TokenRepository,
) {

    /**
     * Redirects are followed by hand ([MAX_REDIRECTS], same origin only): OkHttp would forward
     * resolved token headers such as `X-Api-Key` to any host (it only strips `Authorization`).
     */
    private val widgetClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    sealed interface FetchResult {
        data class Success(val values: Map<String, String?>, val warnings: List<String>) : FetchResult
        data class Failure(val message: String) : FetchResult
    }

    /** Raw body of one call (editor test, T-75), or a message that contains no token value. */
    sealed interface BodyResult {
        data class Body(val text: String) : BodyResult
        data class Failure(val message: String) : BodyResult
    }

    suspend fun fetch(config: ApiWidgetConfig): FetchResult = withContext(Dispatchers.IO) {
        when (val body = bodyBlocking(config, emptyMap(), emptySet())) {
            is BodyResult.Failure -> FetchResult.Failure(body.message)
            is BodyResult.Body -> extract(body.text, config)
        }
    }

    /**
     * Calls the API of [config] (its fields are ignored) and returns the raw body, for the widget
     * editor's « Tester » (T-75). Same protections as [fetch]: GET only, tokens sent only to their
     * origin, same-origin redirects only, [MAX_BODY_BYTES] at most.
     *
     * [pendingTokens]: values typed in the editor and not stored yet; they are bound to the url's
     * origin by construction (typed for this widget) and take precedence over stored ones.
     * [approvedTokens]: stored tokens bound to other origins that the user allowed for this one
     * in the editor (nothing is stored by this call).
     * [inputsOrigin]: origin ([TokenOrigins]) the typed values and approvals were given for; when
     * it is not the url's origin they are ignored (null: given for the url's origin).
     */
    suspend fun fetchBody(
        config: ApiWidgetConfig,
        pendingTokens: Map<String, String> = emptyMap(),
        approvedTokens: Set<String> = emptySet(),
        inputsOrigin: String? = null,
    ): BodyResult = withContext(Dispatchers.IO) {
        // Values and approvals count only at the origin they were given for (CWE-863).
        val origin = TokenOrigins.of(config.api.url)
        if (inputsOrigin != null && inputsOrigin != origin) bodyBlocking(config, emptyMap(), emptySet())
        else bodyBlocking(config, pendingTokens.filterValues { it.isNotBlank() }, approvedTokens)
    }

    private fun extract(body: String, config: ApiWidgetConfig): FetchResult {
        val extraction = try {
            JsonPathExtractor.extract(body, config.fields)
        } catch (e: IllegalArgumentException) {
            return FetchResult.Failure("Response is not valid JSON")
        }
        val warnings = extraction.invalidPaths.map { (fieldId, reason) -> "Field $fieldId: $reason" }
        return FetchResult.Success(extraction.values, warnings)
    }

    private fun bodyBlocking(
        config: ApiWidgetConfig,
        pendingTokens: Map<String, String>,
        approvedTokens: Set<String>,
    ): BodyResult {
        val method = config.api.method.uppercase()
        if (method != "GET") return BodyResult.Failure("Unsupported HTTP method: $method (only GET)")

        val rawUrl = config.api.url
        val rawHeaders = config.api.headers
        // Tokens go only to an origin they are bound to (Q-15), first request included: the
        // origin comes from the url as written, a placeholder in it is refused (TokenOrigins).
        val origin = TokenOrigins.of(rawUrl) ?: return BodyResult.Failure(
            if (TokenPlaceholders.resolve(rawUrl) { "a" }.toHttpUrlOrNull() == null) "Invalid API url"
            else "A token cannot be part of the API scheme, host or port",
        )
        val keys = (listOf(rawUrl) + rawHeaders.keys + rawHeaders.values)
            .flatMapTo(LinkedHashSet()) { TokenPlaceholders.keysIn(it) }
        val stored = keys.filter { it !in pendingTokens }
        val missing = stored.filter { tokenRepository.getToken(it) == null }
        if (missing.isNotEmpty()) return BodyResult.Failure("Missing token: ${missing.joinToString()}")
        val refused = stored.filter { !tokenRepository.isAllowed(it, origin) && it !in approvedTokens }
        if (refused.isNotEmpty()) {
            return BodyResult.Failure("Token not allowed for ${TokenOrigins.display(origin)}: ${refused.joinToString()}")
        }
        // Every key was checked above: typed values first, then stored ones (bound or approved).
        val resolve: (String) -> String = { input ->
            TokenPlaceholders.resolve(input) { key -> pendingTokens[key] ?: tokenRepository.getToken(key) }
        }

        // Error messages below never echo the resolved URL or headers: they may carry tokens.
        val resolvedUrl = resolve(rawUrl)
        val url = resolvedUrl.toHttpUrlOrNull() ?: return BodyResult.Failure("Invalid API url")
        // Root check (CWE-346): the url really sent must still be at the origin the tokens are bound to.
        if (TokenOrigins.ofResolved(resolvedUrl) != origin) {
            return BodyResult.Failure("Resolved API url is not at ${TokenOrigins.display(origin)}")
        }
        val headers = try {
            Headers.Builder().apply {
                rawHeaders.forEach { (name, value) -> add(resolve(name), resolve(value)) }
            }.build()
        } catch (e: IllegalArgumentException) {
            return BodyResult.Failure("Invalid header in widget configuration")
        }

        val request = Request.Builder().url(url).headers(headers).get().build()
        return try {
            BodyResult.Body(download(request))
        } catch (e: FetchError) {
            BodyResult.Failure(e.message)
        } catch (e: IOException) {
            BodyResult.Failure("Network error: ${e.javaClass.simpleName}")
        }
    }

    /** Error with a message safe to store (no token). */
    private class FetchError(override val message: String) : Exception(message)

    /** Executes [first], following at most [MAX_REDIRECTS] same-origin redirects, and returns the body. */
    private fun download(first: Request): String {
        var request = first
        var redirects = 0
        while (true) {
            widgetClient.newCall(request).execute().use { response ->
                if (!response.isRedirect) return readBody(response)
                val target = response.header("Location")?.let(request.url::resolve)
                    ?: throw FetchError("Invalid redirect")
                if (!target.sameOriginAs(request.url)) {
                    throw FetchError("Redirect to another origin refused (${target.scheme}://${target.host}:${target.port})")
                }
                if (++redirects > MAX_REDIRECTS) throw FetchError("Too many redirects")
                request = request.newBuilder().url(target).build()
            }
        }
    }

    private fun readBody(response: Response): String {
        if (!response.isSuccessful) throw FetchError("HTTP ${response.code}")
        val peeked = response.peekBody(MAX_BODY_BYTES + 1)
        if (peeked.contentLength() > MAX_BODY_BYTES) {
            throw FetchError("Response larger than ${MAX_BODY_BYTES / 1024} KiB")
        }
        return peeked.string()
    }

    private fun HttpUrl.sameOriginAs(other: HttpUrl): Boolean =
        scheme == other.scheme && host == other.host && port == other.port

    companion object {
        const val MAX_BODY_BYTES = 1024L * 1024L
        const val MAX_REDIRECTS = 5
    }
}
