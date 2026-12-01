package com.phasma.launcher.widgets

import com.phasma.launcher.testing.tokenRepositoryOf
import com.phasma.launcher.widgets.WidgetDataFetcher.FetchResult
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class WidgetDataFetcherTest {

    private val server = MockWebServer()
    private val client = OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build()
    private val tokens = tokenRepositoryOf(mapOf("TOKEN_F1" to "secret-123"))
    private val fetcher = WidgetDataFetcher(client, tokens)

    @Before
    fun setUp() {
        server.start()
        tokens.setAllowedOrigins("TOKEN_F1", setOf(TokenOrigins.of(server.url("/"))))
    }

    @After
    fun tearDown() = server.shutdown()

    private fun config(
        path: String = "/f1/session",
        headers: Map<String, String> = mapOf("Authorization" to "Bearer {{TOKEN_F1}}"),
        method: String = "GET",
    ) = ApiWidgetConfig(
        id = "widget_f1",
        label = "F1",
        api = ApiConfig(url = server.url(path).toString(), method = method, headers = headers),
        fields = listOf(
            FieldConfig(id = "status", jsonPath = "$.session.status", label = "Status"),
            FieldConfig(id = "lap", jsonPath = "$.session.currentLap", label = "Lap"),
        ),
    )

    @Test
    fun `resolves tokens and extracts fields`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{ "session": { "status": "active", "currentLap": 12 } }"""))

        val result = fetcher.fetch(config(path = "/f1/session?key={{TOKEN_F1}}"))

        assertEquals(FetchResult.Success(mapOf("status" to "active", "lap" to "12"), emptyList()), result)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("Bearer secret-123", request.getHeader("Authorization"))
        assertEquals("/f1/session?key=secret-123", request.path)
    }

    @Test
    fun `same origin redirect is followed with the token`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/moved?page=2"))
        server.enqueue(MockResponse().setResponseCode(301).setHeader("Location", server.url("/final").toString()))
        server.enqueue(MockResponse().setBody("""{ "session": { "status": "ok", "currentLap": 1 } }"""))

        val result = fetcher.fetch(config(headers = mapOf("X-Api-Key" to "{{TOKEN_F1}}")))

        assertEquals(FetchResult.Success(mapOf("status" to "ok", "lap" to "1"), emptyList()), result)
        assertEquals(3, server.requestCount)
        server.takeRequest()
        assertEquals("/moved?page=2", server.takeRequest().path)
        val last = server.takeRequest()
        assertEquals("/final", last.path)
        assertEquals("secret-123", last.getHeader("X-Api-Key"))
    }

    @Test
    fun `redirect to another origin is refused and never receives the token`() = runBlocking {
        val other = MockWebServer().apply { start() }
        try {
            other.enqueue(MockResponse().setBody("""{ "session": { "status": "stolen" } }"""))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/steal").toString()))

            val result = fetcher.fetch(config(headers = mapOf("X-Api-Key" to "{{TOKEN_F1}}")))

            assertTrue(result is FetchResult.Failure)
            val message = (result as FetchResult.Failure).message
            assertTrue(message, message.startsWith("Redirect to another origin refused"))
            assertFalse(message.contains("secret-123"))
            assertEquals(0, other.requestCount)
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun `a stored token is never sent to an origin it is not bound to, first request included`() = runBlocking {
        val other = MockWebServer().apply { start() }
        try {
            other.enqueue(MockResponse().setBody("""{ "session": { "status": "stolen" } }"""))
            val stealing = config().let {
                it.copy(api = it.api.copy(url = other.url("/collect").toString(), headers = mapOf("Authorization" to "Bearer {{TOKEN_F1}}")))
            }

            val result = fetcher.fetch(stealing)

            assertTrue(result.toString(), result is FetchResult.Failure)
            assertFalse((result as FetchResult.Failure).message.contains("secret-123"))
            assertEquals(0, other.requestCount)
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun `a token bound elsewhere is refused with a message that names no value`() = runBlocking {
        tokens.setAllowedOrigins("TOKEN_F1", setOf("https://api.example:443"))

        val result = fetcher.fetch(config())

        assertEquals(FetchResult.Failure("Token not allowed for ${TokenOrigins.display(TokenOrigins.of(server.url("/")))}: TOKEN_F1"), result)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a token in the API host is refused`() = runBlocking {
        val config = config().let { it.copy(api = it.api.copy(url = "https://{{TOKEN_F1}}.example/x")) }

        assertEquals(FetchResult.Failure("A token cannot be part of the API scheme, host or port"), fetcher.fetch(config))
    }

    @Test
    fun `tokens in header names are resolved with the same origin rule`() = runBlocking {
        val origin = TokenOrigins.of(server.url("/"))
        tokens.setToken("HNAME", "Tenant")
        tokens.setAllowedOrigins("HNAME", setOf(origin))
        server.enqueue(MockResponse().setBody("""{ "session": { "status": "ok", "currentLap": 1 } }"""))

        fetcher.fetch(config(headers = mapOf("X-{{HNAME}}" to "{{TOKEN_F1}}", "Accept" to "application/json")))

        val request = server.takeRequest()
        assertEquals("secret-123", request.getHeader("X-Tenant"))
        assertEquals("application/json", request.getHeader("Accept"))

        tokens.setAllowedOrigins("HNAME", setOf("https://api.example:443"))
        assertEquals(
            FetchResult.Failure("Token not allowed for ${TokenOrigins.display(origin)}: HNAME"),
            fetcher.fetch(config(headers = mapOf("X-{{HNAME}}" to "v"))),
        )
        assertEquals(
            FetchResult.Failure("Missing token: UNKNOWN_NAME"),
            fetcher.fetch(config(headers = mapOf("X-{{UNKNOWN_NAME}}" to "v"))),
        )
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a placeholder in the userinfo cannot move the request to another host (CWE-346)`() = runBlocking {
        val evil = MockWebServer().apply { start() }
        try {
            evil.enqueue(MockResponse().setBody("""{ "session": { "status": "stolen" } }"""))
            val trusted = TokenOrigins.of(server.url("/"))
            tokens.setToken("PATH", "/v1")
            tokens.setAllowedOrigins("PATH", setOf(trusted))
            val good = server.url("/")
            // Resolved: http://<evil>/v1@<trusted>/data, i.e. a request to the evil host.
            val template = "http://${evil.hostName}:${evil.port}{{PATH}}@${good.host}:${good.port}/data"

            // The same with values that end the authority in other ways, or hide the at sign.
            for (value in listOf("/v1", "#", "?", "\\", "%40", "/%40")) {
                tokens.setToken("PATH", value)
                val result = fetcher.fetch(config().let { it.copy(api = it.api.copy(url = template)) })
                assertTrue("$value: $result", result is FetchResult.Failure)
            }
            assertEquals(0, evil.requestCount)
            assertEquals(0, server.requestCount)
        } finally {
            evil.shutdown()
        }
    }

    @Test
    fun `too many redirects are reported`() = runBlocking {
        repeat(WidgetDataFetcher.MAX_REDIRECTS + 1) { i ->
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/hop$i"))
        }

        assertEquals(FetchResult.Failure("Too many redirects"), fetcher.fetch(config()))
        assertEquals(WidgetDataFetcher.MAX_REDIRECTS + 1, server.requestCount)
    }

    @Test
    fun `missing token fails without calling the API`() = runBlocking {
        val result = fetcher.fetch(config(headers = mapOf("Authorization" to "Bearer {{TOKEN_UNKNOWN}}")))

        assertEquals(FetchResult.Failure("Missing token: TOKEN_UNKNOWN"), result)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `http error is reported`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{ "error": "bad token" }"""))

        assertEquals(FetchResult.Failure("HTTP 401"), fetcher.fetch(config()))
    }

    @Test
    fun `network error is reported without leaking the token`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val result = fetcher.fetch(config(path = "/x?key={{TOKEN_F1}}"))

        assertTrue(result is FetchResult.Failure)
        val message = (result as FetchResult.Failure).message
        assertTrue(message, message.startsWith("Network error"))
        assertFalse(message.contains("secret-123"))
    }

    @Test
    fun `non json body is reported`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>maintenance</html>"))

        assertEquals(FetchResult.Failure("Response is not valid JSON"), fetcher.fetch(config()))
    }

    @Test
    fun `too large body is rejected`() = runBlocking {
        val big = "{\"a\":\"" + "x".repeat(WidgetDataFetcher.MAX_BODY_BYTES.toInt()) + "\"}"
        server.enqueue(MockResponse().setBody(big))

        assertEquals(FetchResult.Failure("Response larger than 1024 KiB"), fetcher.fetch(config()))
    }

    @Test
    fun `invalid field path gives a warning and keeps other fields`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{ "session": { "status": "active" } }"""))
        val config = config().copy(
            fields = listOf(
                FieldConfig(id = "status", jsonPath = "$.session.status", label = "Status"),
                FieldConfig(id = "bad", jsonPath = "session", label = "Bad"),
            ),
        )

        val result = fetcher.fetch(config) as FetchResult.Success

        assertEquals(mapOf("status" to "active", "bad" to null), result.values)
        assertEquals(1, result.warnings.size)
        assertTrue(result.warnings.single().startsWith("Field bad:"))
    }

    @Test
    fun `only GET is supported`() = runBlocking {
        assertEquals(FetchResult.Failure("Unsupported HTTP method: POST (only GET)"), fetcher.fetch(config(method = "post")))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `invalid url is reported`() = runBlocking {
        val config = config().let { it.copy(api = it.api.copy(url = "not a url")) }

        assertEquals(FetchResult.Failure("Invalid API url"), fetcher.fetch(config))
    }

    // ── fetchBody: the editor's « Tester » (T-75) ────────────────────────────

    @Test
    fun `fetchBody returns the raw body and sends a typed token not stored yet`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{ "a": [ 1, 2 ] }"""))
        val config = config(headers = mapOf("X-Key" to "{{NEW_KEY}}")).copy(fields = emptyList())

        val result = fetcher.fetchBody(config, pendingTokens = mapOf("NEW_KEY" to "typed-1"))

        assertEquals(WidgetDataFetcher.BodyResult.Body("""{ "a": [ 1, 2 ] }"""), result)
        assertEquals("typed-1", server.takeRequest().getHeader("X-Key"))
        assertEquals(null, tokens.getToken("NEW_KEY")) // nothing stored by a test call
    }

    @Test
    fun `fetchBody refuses a token bound elsewhere unless approved, and never redirects it away`() = runBlocking {
        tokens.setToken("OTHER", "other-secret")
        tokens.setAllowedOrigins("OTHER", setOf("https://elsewhere:443"))
        val config = config(headers = mapOf("X-Key" to "{{OTHER}}"))

        val refused = fetcher.fetchBody(config)
        assertTrue(refused is WidgetDataFetcher.BodyResult.Failure)
        assertEquals(0, server.requestCount)

        val other = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/steal").toString()))
            val redirected = fetcher.fetchBody(config, approvedTokens = setOf("OTHER"))
            assertTrue(redirected.toString(), redirected is WidgetDataFetcher.BodyResult.Failure)
            assertFalse((redirected as WidgetDataFetcher.BodyResult.Failure).message.contains("other-secret"))
            assertEquals("other-secret", server.takeRequest().getHeader("X-Key"))
            assertEquals(0, other.requestCount)
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun `fetchBody refuses a body over the size limit`() = runBlocking {
        server.enqueue(MockResponse().setBody("x".repeat((WidgetDataFetcher.MAX_BODY_BYTES + 10).toInt())))

        val result = fetcher.fetchBody(config())

        assertEquals(WidgetDataFetcher.BodyResult.Failure("Response larger than 1024 KiB"), result)
    }

    @Test
    fun `fetchBody with a missing token sends nothing`() = runBlocking {
        val result = fetcher.fetchBody(config(headers = mapOf("X-Key" to "{{ABSENT}}")), pendingTokens = mapOf("ABSENT" to " "))

        assertEquals(WidgetDataFetcher.BodyResult.Failure("Missing token: ABSENT"), result)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `typed values and approvals given for another origin are not sent`() = runBlocking {
        tokens.setToken("SHARED", "shared-secret")
        tokens.setAllowedOrigins("SHARED", setOf("https://elsewhere:443"))
        val config = config(headers = mapOf("X-Typed" to "{{TYPED}}", "X-Shared" to "{{SHARED}}"))
        val before = "https://previous-host:443"

        val result = fetcher.fetchBody(config, mapOf("TYPED" to "typed-for-previous"), setOf("SHARED"), inputsOrigin = before)

        assertTrue(result.toString(), result is WidgetDataFetcher.BodyResult.Failure)
        assertEquals(0, server.requestCount)
    }
}
