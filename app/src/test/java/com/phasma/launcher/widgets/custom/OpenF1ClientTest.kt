package com.phasma.launcher.widgets.custom

import com.phasma.launcher.widgets.custom.OpenF1Fixtures.millis
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class OpenF1ClientTest {

    private val server = MockWebServer()
    private var now = 0L
    private lateinit var client: OpenF1Client

    @Before
    fun setUp() {
        server.start()
        val http = OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build()
        client = OpenF1Client(http, server.url("/v1/"), RequestBudget(perSecond = 100, perMinute = 100)) { now }
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `latest session without any token`() = runBlocking {
        server.enqueue(MockResponse().setBody(OpenF1Fixtures.text("sessions_latest.json")))
        assertEquals(OpenF1Fixtures.qatar, client.latestSession())
        val request = server.takeRequest()
        assertEquals("/v1/sessions?session_key=latest", request.path)
        assertNull(request.getHeader("Authorization"))
    }

    @Test
    fun `races and session endpoints`() = runBlocking {
        repeat(4) { server.enqueue(MockResponse().setBody("[]")) }
        client.races(2026)
        client.drivers(11428)
        client.positions(11428)
        client.laps(11428, 2)
        assertEquals("/v1/sessions?year=2026&session_type=Race", server.takeRequest().path)
        assertEquals("/v1/drivers?session_key=11428", server.takeRequest().path)
        assertEquals("/v1/position?session_key=11428", server.takeRequest().path)
        assertEquals("/v1/laps?session_key=11428&lap_number=2", server.takeRequest().path)
    }

    @Test
    fun `location filters are sent percent-encoded as OpenF1 expects`() = runBlocking {
        server.enqueue(MockResponse().setBody(OpenF1Fixtures.text("location_window.json")))
        val samples = client.locations(11428, millis("2026-11-29T16:30:00Z"), millis("2026-11-29T16:30:10Z"), driver = 63)
        assertEquals(24, samples.size)
        assertEquals(
            "/v1/location?session_key=11428&driver_number=63&date%3E%3D2026-11-29T16:30:00.000&date%3C2026-11-29T16:30:10.000",
            server.takeRequest().path,
        )
    }

    @Test
    fun `404 no results is an empty list`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"No results found."}"""))
        assertTrue(client.locations(1, 0L, 1_000L).isEmpty())
    }

    @Test
    fun `429 is reported as rate limited, other errors as plain failures`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(422).setBody("""{"detail":"too much data"}"""))
        try {
            client.drivers(1)
            fail()
        } catch (e: OpenF1Exception) {
            assertTrue(e.rateLimited)
        }
        try {
            client.drivers(1)
            fail()
        } catch (e: OpenF1Exception) {
            assertEquals(422, e.httpCode)
            assertTrue(!e.rateLimited)
        }
    }

    @Test
    fun `redirects are not followed`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://example.com/elsewhere"))
        try {
            client.drivers(1)
            fail()
        } catch (e: OpenF1Exception) {
            assertEquals(302, e.httpCode)
        }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `cancelling the caller cancels the HTTP call at once`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val started = System.nanoTime()
        val result = withTimeoutOrNull(300L) { client.drivers(1) }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertNull(result)
        // A blocking execute() would only return after the 2 s read timeout.
        assertTrue("$elapsedMs ms", elapsedMs < 1_500L)
    }

    @Test
    fun `body above the limit is refused`() = runBlocking {
        val big = "[" + "0,".repeat((OpenF1Client.MAX_BODY_BYTES / 2).toInt() + 1) + "0]"
        server.enqueue(MockResponse().setBody(big))
        try {
            client.drivers(1)
            fail()
        } catch (e: OpenF1Exception) {
            assertTrue(e.message!!.contains("larger"))
        }
    }

    @Test
    fun `unreachable server is an OpenF1Exception`() = runBlocking {
        server.shutdown()
        try {
            client.drivers(1)
            fail()
        } catch (e: OpenF1Exception) {
            assertTrue(e.message!!.startsWith("OpenF1 unreachable"))
        }
    }

    @Test
    fun `budget stays under OpenF1 free limits`() {
        val budget = RequestBudget() // 2/s, 25/min
        assertEquals(0L, budget.waitMillis(0L))
        budget.record(0L)
        budget.record(100L)
        // Third call in the same second waits for the first one to leave the window.
        assertEquals(900L, budget.waitMillis(100L))
        assertEquals(0L, budget.waitMillis(1_000L))
        var t = 1_000L
        repeat(23) {
            t += budget.waitMillis(t)
            budget.record(t)
        }
        // 25 calls in the minute: the 26th waits until the first one is a minute old.
        assertEquals(60_000L - t, budget.waitMillis(t))
    }
}
