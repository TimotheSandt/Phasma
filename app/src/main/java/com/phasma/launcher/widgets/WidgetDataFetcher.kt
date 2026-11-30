package com.phasma.launcher.widgets

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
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
    private val client: OkHttpClient,
    private val tokenRepository: TokenRepository,
) {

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
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return FetchResult.Failure("HTTP ${response.code}")
                val peeked = response.peekBody(MAX_BODY_BYTES + 1)
                if (peeked.contentLength() > MAX_BODY_BYTES) {
                    return FetchResult.Failure("Response larger than ${MAX_BODY_BYTES / 1024} KiB")
                }
                peeked.string()
            }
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

    companion object {
        const val MAX_BODY_BYTES = 1024L * 1024L

        private val TOKEN_PATTERN = Regex("\\{\\{(\\w+)\\}\\}")

        fun unresolvedTokens(text: String): List<String> =
            TOKEN_PATTERN.findAll(text).map { it.groupValues[1] }.toList()
    }
}
