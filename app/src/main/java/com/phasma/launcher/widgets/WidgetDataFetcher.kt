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
 * calls the API and extracts the configured fields. Never throws for network, HTTP or content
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

    suspend fun fetch(config: ApiWidgetConfig): FetchResult = withContext(Dispatchers.IO) {
        fetchBlocking(config)
    }

    private fun fetchBlocking(config: ApiWidgetConfig): FetchResult {
        val method = config.api.method.uppercase()
        if (method != "GET") return FetchResult.Failure("Unsupported HTTP method: $method (only GET)")

        val rawUrl = config.api.url
        val rawHeaders = config.api.headers
        val missing = (listOf(rawUrl) + rawHeaders.values)
            .flatMap { unresolvedTokens(tokenRepository.resolveTokens(it)) }
            .distinct()
        if (missing.isNotEmpty()) return FetchResult.Failure("Missing token: ${missing.joinToString()}")

        // Error messages below never echo the resolved URL or headers: they may carry tokens.
        val url = tokenRepository.resolveTokens(rawUrl).toHttpUrlOrNull()
            ?: return FetchResult.Failure("Invalid API url")
        val headers = try {
            Headers.Builder().apply {
                rawHeaders.forEach { (name, value) -> add(name, tokenRepository.resolveTokens(value)) }
            }.build()
        } catch (e: IllegalArgumentException) {
            return FetchResult.Failure("Invalid header in widget configuration")
        }

        val request = Request.Builder().url(url).headers(headers).get().build()
        val body = try {
            download(request)
        } catch (e: FetchError) {
            return FetchResult.Failure(e.message)
        } catch (e: IOException) {
            return FetchResult.Failure("Network error: ${e.javaClass.simpleName}")
        }

        val extraction = try {
            JsonPathExtractor.extract(body, config.fields)
        } catch (e: IllegalArgumentException) {
            return FetchResult.Failure("Response is not valid JSON")
        }
        val warnings = extraction.invalidPaths.map { (fieldId, reason) -> "Field $fieldId: $reason" }
        return FetchResult.Success(extraction.values, warnings)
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

        private val TOKEN_PATTERN = Regex("\\{\\{(\\w+)\\}\\}")

        fun unresolvedTokens(text: String): List<String> =
            TOKEN_PATTERN.findAll(text).map { it.groupValues[1] }.toList()
    }
}
