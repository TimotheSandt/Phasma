package com.phasma.launcher.widgets.official.f1live

import com.google.gson.JsonParser
import com.phasma.launcher.widgets.official.f1.F1DataException
import com.phasma.launcher.widgets.official.f1.F1TokenRefused
import com.phasma.launcher.widgets.official.f1.F1Race
import com.phasma.launcher.widgets.official.f1.F1SessionTime
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.time.Instant
import java.util.Base64
import java.util.zip.Deflater

/** T-95: F1 TV token, SignalR framing, merge of the feed, live model, session window, connection. */
class F1LiveTest {

    private val server = MockWebServer()

    @After
    fun tearDown() = server.shutdown()

    private fun b64(json: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())
    private fun jwt(claims: String) = "${b64("""{"alg":"RS256","typ":"JWT"}""")}.${b64(claims)}.c2lnbmF0dXJl"
    private val subscription = jwt("""{"SubscriberId":"123","SubscriptionStatus":"active","SubscribedProduct":"F1 TV Access Annual","exp":1900000000}""")

    @Test
    fun `subscription token is read from the login-session cookie, an access token or itself`() {
        val cookie = "foo=1; login-session=" + URLEncoder.encode("""{"data":{"subscriptionToken":"$subscription"}}""", "UTF-8") + "; bar=2"
        val fromCookie = F1TvTokens.find(cookie)!!
        assertEquals(subscription, fromCookie.value)
        assertEquals("active", fromCookie.status)
        assertEquals("F1 TV Access Annual", fromCookie.product)
        assertEquals(1_900_000_000L, fromCookie.expiresAt)
        val access = jwt("""{"sub":"x","exp":1800000000,"subscriptionToken":"$subscription"}""")
        assertEquals(subscription, F1TvTokens.find("storage: $access other")!!.value)
        assertEquals(subscription, F1TvTokens.find(subscription)!!.value)
        assertTrue(fromCookie.isValid(1_899_000_000))
        assertTrue(!fromCookie.isValid(1_899_999_800)) // within the 5 min margin
    }

    @Test
    fun `unrelated JWTs and text are not taken for a subscription`() {
        assertNull(F1TvTokens.find(jwt("""{"sub":"x","exp":1800000000}""")))
        assertNull(F1TvTokens.find("nothing here"))
        assertNull(F1TvTokens.find(jwt("""{"SubscriptionStatus":"active"}"""))) // no expiry
        assertNull(F1TvTokens.claims("a.b"))
        assertNull(F1TvTokens.claims("eyJ.%%%.x"))
    }

    private fun deflate(text: String): String {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        deflater.setInput(text.toByteArray())
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) out.write(buf, 0, deflater.deflate(buf))
        deflater.end()
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    @Test
    fun `signalr frames are split and parsed, compressed topics inflated`() {
        val z = deflate("""{"Entries":[{"Utc":"x"}]}""")
        val frame = "{}\u001e" +
            """{"type":1,"target":"feed","arguments":["TimingData",{"Lines":{"1":{"Position":"2"}}},"2026-12-06T13:05:00.123Z"]}""" + "\u001e" +
            """{"type":1,"target":"feed","arguments":["CarData.z","$z","2026-12-06T13:05:01Z"]}""" + "\u001e" +
            """{"type":3,"invocationId":"1","result":{"LapCount":{"CurrentLap":3,"TotalLaps":58}}}""" + "\u001e" +
            """{"type":6}""" + "\u001e" + """{"type":7,"error":"bye"}""" + "\u001e" + "garbage\u001e"
        val messages = SignalR.parse(frame)
        assertEquals(SignalR.Message.Handshake(null), messages[0])
        val feed = messages[1] as SignalR.Message.Feed
        assertEquals("TimingData", feed.topic)
        assertEquals(Instant.parse("2026-12-06T13:05:00.123Z"), feed.at)
        val car = messages[2] as SignalR.Message.Feed
        assertEquals("x", car.data.asJsonObject.getAsJsonArray("Entries")[0].asJsonObject.get("Utc").asString)
        assertEquals(58, (messages[3] as SignalR.Message.Snapshot).topics.getValue("LapCount").asJsonObject.get("TotalLaps").asInt)
        assertEquals(SignalR.Message.Ping, messages[4])
        assertEquals(SignalR.Message.Close("bye"), messages[5])
        assertEquals(6, messages.size)
        val subscribe = JsonParser.parseString(SignalR.subscribe().trimEnd('\u001e')).asJsonObject
        assertEquals("Subscribe", subscribe.get("target").asString)
        assertTrue(subscribe.getAsJsonArray("arguments")[0].asJsonArray.any { it.asString == "ChampionshipPrediction" })
    }

    @Test
    fun `partial updates are merged into objects and arrays by index`() {
        val base = JsonParser.parseString("""{"Lines":{"1":{"Position":"1","Sectors":[{"Value":"28.1"},{"Value":""}]}},"Gone":1}""")
        val update = JsonParser.parseString("""{"Lines":{"1":{"Sectors":{"1":{"Value":"30.2","PersonalFastest":true}}},"44":{"Position":"2"}},"_deleted":["Gone"]}""")
        val merged = LiveMerge.merge(base, update).asJsonObject
        val line = merged.getAsJsonObject("Lines").getAsJsonObject("1")
        assertEquals("1", line.get("Position").asString)
        assertEquals("28.1", line.getAsJsonArray("Sectors")[0].asJsonObject.get("Value").asString)
        assertEquals("30.2", line.getAsJsonArray("Sectors")[1].asJsonObject.get("Value").asString)
        assertEquals("2", merged.getAsJsonObject("Lines").getAsJsonObject("44").get("Position").asString)
        assertNull(merged.get("Gone"))
    }

    private val snapshot = mapOf(
        "DriverList" to """{"16":{"RacingNumber":"16","Tla":"LEC","TeamColour":"E8002D"},"12":{"RacingNumber":"12","Tla":"ANT","TeamColour":"27F4D2"}}""",
        "TimingData" to """{"Lines":{"16":{"Position":"2","GapToLeader":"+1.204","IntervalToPositionAhead":{"Value":"+1.204"},"BestLapTime":{"Value":"1:26.001"},"LastLapTime":{"Value":"1:26.400","PersonalFastest":false},"NumberOfLaps":10,"Sectors":[{"Value":"28.512","PersonalFastest":true,"Segments":[{"Status":2049},{"Status":2051},{"Status":2048}]},{"Value":"","Segments":[{"Status":0},{"Status":0}]}]},"12":{"Position":"1","GapToLeader":"LAP 10","IntervalToPositionAhead":{"Value":""},"BestLapTime":{"Value":"1:25.407"},"NumberOfLaps":10,"Sectors":[]}}}""",
        "TimingAppData" to """{"Lines":{"16":{"Stints":[{"Compound":"HARD"},{"Compound":"MEDIUM"}]},"12":{"Stints":{"0":{"Compound":"SOFT"}}}}}""",
        "LapCount" to """{"CurrentLap":11,"TotalLaps":58}""",
        "SessionInfo" to """{"Meeting":{"Name":"Abu Dhabi Grand Prix"},"Name":"Race","Type":"Race"}""",
        "TrackStatus" to """{"Status":"4","Message":"SCDeployed"}""",
        "ChampionshipPrediction" to """{"Drivers":{"16":{"RacingNumber":"16","CurrentPosition":4,"PredictedPosition":3,"CurrentPoints":250,"PredictedPoints":268},"12":{"RacingNumber":"12","CurrentPosition":1,"PredictedPosition":1,"CurrentPoints":427,"PredictedPoints":452}},"Teams":{"Mercedes":{"TeamName":"Mercedes","CurrentPosition":1,"PredictedPosition":1,"CurrentPoints":709,"PredictedPoints":740}}}""",
    ).mapValues { JsonParser.parseString(it.value) }

    @Test
    fun `live model gives order, gaps, sectors, tyres, prediction`() {
        val state = LiveState().apply { snapshot(snapshot) }
        val s = state.session(receivedAt = 42)
        assertEquals("Abu Dhabi Grand Prix · Race", s.title)
        assertEquals(11, s.lap)
        assertEquals("Voiture de sécurité", s.trackStatus)
        assertEquals(listOf("ANT", "LEC"), s.drivers.map { it.code })
        val lec = s.drivers[1]
        assertEquals("+1.204", lec.interval)
        assertEquals("1:26.001", lec.bestLap)
        assertEquals(0xFFE8002D, lec.teamColour)
        assertEquals("MEDIUM", lec.tyre)
        assertEquals("SOFT", s.drivers[0].tyre)
        assertEquals(listOf(SegmentColor.GREEN, SegmentColor.PURPLE, SegmentColor.YELLOW), lec.sectors[0].segments)
        assertEquals(SegmentColor.GREEN, lec.sectors[0].color)
        assertNull(lec.sectors[1].time)
        assertEquals(SegmentColor.YELLOW, lec.lastLapColor)
        assertEquals(listOf("ANT", "LEC"), s.prediction.map { it.code })
        assertEquals(268.0, s.prediction[1].predictedPoints, 0.0)
        assertEquals("Mercedes", s.teamPrediction.single().name)
        assertEquals(42, s.receivedAt)
    }

    @Test
    fun `a new lap count marks the start of the running lap`() {
        val state = LiveState().apply { snapshot(snapshot) }
        val t1 = Instant.parse("2026-12-06T13:20:00Z")
        state.apply("TimingData", JsonParser.parseString("""{"Lines":{"16":{"NumberOfLaps":11}}}"""), t1)
        state.apply("Heartbeat", JsonParser.parseString("{}"), t1.plusSeconds(5))
        val s = state.session()
        assertEquals(t1, s.drivers.first { it.code == "LEC" }.lapStartedAt)
        assertEquals(t1.plusSeconds(5), s.at)
        assertEquals("1:23.4", LiveModel.lapClock(83_450))
        assertEquals("M", LiveModel.tyreLetter("medium"))
        assertEquals(0xFF9E9E9E, LiveModel.colour("zz"))
    }

    @Test
    fun `the feed is joined around the sessions of the weekend only`() {
        val quali = F1SessionTime("Qualifications", Instant.parse("2026-12-05T14:00:00Z"))
        val race = F1SessionTime(F1Race.RACE, Instant.parse("2026-12-06T13:00:00Z"))
        val gp = F1Race("2026", 23, "GP d'Abu Dhabi", "Yas Marina", "Abu Dhabi", "UAE", listOf(quali, race))
        assertNull(LiveWindow.current(gp, Instant.parse("2026-12-05T13:44:00Z")))
        assertEquals(quali, LiveWindow.current(gp, Instant.parse("2026-12-05T13:46:00Z")))
        assertNull(LiveWindow.current(gp, Instant.parse("2026-12-05T15:41:00Z")))
        assertEquals(race, LiveWindow.current(gp, Instant.parse("2026-12-06T15:59:00Z")))
        assertEquals(race, LiveWindow.next(gp, Instant.parse("2026-12-05T20:00:00Z")))
        assertNull(LiveWindow.current(null, Instant.now()))
    }

    @Test
    fun `negotiation answer`() {
        assertEquals("tok", LiveNegotiation.connectionToken("""{"connectionId":"id","connectionToken":"tok","negotiateVersion":1}"""))
        assertEquals("id", LiveNegotiation.connectionToken("""{"connectionId":"id"}"""))
        assertNull(LiveNegotiation.connectionToken("<html>"))
    }

    @Test
    fun `connection negotiates with the token, subscribes and streams the feed`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"connectionToken":"abc","negotiateVersion":1}""").addHeader("Set-Cookie", "AWSALBCORS=lb1; Path=/"))
        server.enqueue(
            MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) = Unit
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.contains("\"protocol\"")) {
                        webSocket.send("{}\u001e")
                    } else if (text.contains("Subscribe")) {
                        webSocket.send("""{"type":3,"invocationId":"1","result":{"LapCount":{"CurrentLap":1}}}""" + "\u001e" + """{"type":6}""" + "\u001e")
                        webSocket.send("""{"type":1,"target":"feed","arguments":["LapCount",{"CurrentLap":2},"2026-12-06T13:00:00Z"]}""" + "\u001e")
                    }
                }
            }),
        )
        val connection = LiveTimingConnection(OkHttpClient(), server.url("/signalrcore"))
        val messages = withTimeout(10_000) { connection.messages("TOKEN").take(2).toList() }
        assertTrue(messages[0] is SignalR.Message.Snapshot)
        assertEquals(2, (messages[1] as SignalR.Message.Feed).data.asJsonObject.get("CurrentLap").asInt)
        val negotiate = server.takeRequest()
        assertEquals("/signalrcore/negotiate?negotiateVersion=1", negotiate.path)
        assertEquals("Bearer TOKEN", negotiate.getHeader("Authorization"))
        val ws = server.takeRequest()
        assertEquals("/signalrcore?id=abc", ws.path)
        assertEquals("Bearer TOKEN", ws.getHeader("Authorization"))
        assertNotNull(ws.getHeader("Cookie")?.takeIf { it.contains("AWSALBCORS=lb1") })
    }

    @Test
    fun `a refused token is reported`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        val connection = LiveTimingConnection(OkHttpClient(), server.url("/signalrcore"))
        try {
            withTimeout(10_000) { connection.messages("BAD").toList() }
            fail("expected an error")
        } catch (e: F1DataException) {
            assertTrue(e.message!!.contains("refusé"))
            assertTrue(e is F1TokenRefused) // the repository then waits for a new token (revue #97)
        }
    }

    @Test
    fun `a refused token is not tried again until a new token or a successful test (revue #98)`() {
        val token = F1TvTokens.find(subscription)!!
        val refusal = TokenRefusal()
        val now = 1_800_000_000L
        assertNull(liveTokenGate(token, refusal, now))
        refusal.mark(token.value)
        assertEquals(LiveUi.Refused, liveTokenGate(token, refusal, now))
        // A new sign-in gives another token: usable at once.
        val other = F1TvTokens.find(jwt("""{"SubscriberId":"123","SubscriptionStatus":"active","exp":1900000001}"""))!!
        assertNull(liveTokenGate(other, refusal, now))
        // A successful « Tester le direct » clears the refusal.
        refusal.clear()
        assertNull(liveTokenGate(token, refusal, now))
        assertEquals(LiveUi.NeedsLogin, liveTokenGate(null, refusal, now))
        assertEquals(LiveUi.Expired(Instant.ofEpochSecond(1_900_000_000L)), liveTokenGate(token, refusal, 1_900_000_000L))
    }

    @Test
    fun `a sign-in whose token could not be saved is not shown as connected (revue #101)`() {
        assertEquals("Connecté à F1 TV", F1LoginResult.message(android.app.Activity.RESULT_OK))
        assertTrue(F1LoginResult.message(F1LoginActivity.RESULT_SAVE_FAILED).contains("pas pu être enregistré"))
        assertEquals("Connexion annulée", F1LoginResult.message(android.app.Activity.RESULT_CANCELED))
        // The write itself: a failing store is reported as a failure (sign-in, paste and sign-out use it).
        assertTrue(F1LoginResult.trySave { })
        assertFalse(F1LoginResult.trySave { throw IllegalStateException("disk full") })
    }
}
