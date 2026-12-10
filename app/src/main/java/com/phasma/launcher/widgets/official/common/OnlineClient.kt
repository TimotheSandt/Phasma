package com.phasma.launcher.widgets.official.common

import com.phasma.launcher.widgets.official.weather.GeoPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Free services without account of the online widgets (T-135): Open-Meteo air quality, Frankfurter
 * (European Central Bank rates), CoinGecko (public price API), any RSS / Atom feed, French
 * Wikipedia. Each answer is kept in memory for a while (per address), so several widgets and the
 * conditions share one call. Reuses the app's OkHttp client.
 */
@Singleton
class OnlineClient @Inject constructor(client: OkHttpClient) {
    // No redirect from https to http: every address here is https (the feed one is checked).
    private val http = client.newBuilder().callTimeout(20, TimeUnit.SECONDS).followSslRedirects(false).build()
    private val mutex = Mutex()
    private val cache = HashMap<String, Pair<Long, String>>()

    suspend fun air(place: GeoPlace): AirQuality = AirQuality.parse(
        get(
            AIR.toHttpUrl().newBuilder()
                .addQueryParameter("latitude", place.latitude.toString())
                .addQueryParameter("longitude", place.longitude.toString())
                .addQueryParameter("current", "european_aqi,pm2_5,pm10,uv_index," + AirQuality.POLLENS.keys.joinToString(","))
                .addQueryParameter("timezone", "auto")
                .build(),
            30 * MINUTE,
        ),
    )

    suspend fun rates(base: String, symbols: List<String>): Rates.Latest = Rates.latest(
        get(FX.toHttpUrl().newBuilder().addPathSegment("latest").addQueryParameter("base", base).addQueryParameter("symbols", symbols.joinToString(",")).build(), 60 * MINUTE),
    )

    /** Last 30 days of [symbol] against [base]. */
    suspend fun history(base: String, symbol: String, today: LocalDate): List<Pair<LocalDate, Double>> = Rates.history(
        get(FX.toHttpUrl().newBuilder().addPathSegment("${today.minusDays(30)}..").addQueryParameter("base", base).addQueryParameter("symbols", symbol).build(), 6 * 60 * MINUTE),
        symbol,
    )

    suspend fun crypto(ids: List<String>, currency: String): List<CryptoPrices.Coin> = CryptoPrices.parse(
        get(
            CRYPTO.toHttpUrl().newBuilder()
                .addQueryParameter("ids", ids.joinToString(","))
                .addQueryParameter("vs_currencies", currency)
                .addQueryParameter("include_24hr_change", "true")
                .build(),
            5 * MINUTE,
        ),
        ids,
        currency,
    )

    suspend fun feed(url: String): FeedParser.Feed {
        val address = url.trim().toHttpUrlOrNull()?.takeIf { FeedParser.validUrl(url) } ?: throw OnlineException("Adresse du fil invalide")
        return FeedParser.parse(get(address, 15 * MINUTE))
    }

    suspend fun wiki(mode: Wiki.Mode, today: LocalDate): List<Wiki.Entry> = when (mode) {
        Wiki.Mode.RANDOM -> listOf(Wiki.summary(get(WIKI.toHttpUrl().newBuilder().addPathSegments("page/random/summary").build(), 30 * MINUTE)))
        else -> {
            val url = WIKI.toHttpUrl().newBuilder()
                .addPathSegments("feed/featured/" + today.toString().replace('-', '/')).build()
            val body = get(url, 3 * 60 * MINUTE)
            if (mode == Wiki.Mode.ON_THIS_DAY) Wiki.onThisDay(body) else Wiki.mostRead(body)
        }
    }

    /**
     * Body at [url], from the cache when younger than [ttl]. Only the cache is locked: calls to
     * several services run side by side, a slow one does not hold the others.
     */
    private suspend fun get(url: HttpUrl, ttl: Long): String {
        val key = url.toString()
        mutex.withLock { cache[key] }?.let { (at, body) -> if (System.currentTimeMillis() - at < ttl) return body }
        val body = withContext(Dispatchers.IO) {
            try {
                http.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute().use { response ->
                    if (!response.isSuccessful) throw OnlineException("Service indisponible (HTTP ${response.code})")
                    val source = response.body?.source() ?: throw OnlineException("Réponse vide")
                    if (source.request(MAX_BODY_BYTES + 1)) throw OnlineException("Réponse trop grande")
                    source.buffer.readUtf8()
                }
            } catch (e: IOException) {
                throw OnlineException("Pas de réseau", e)
            }
        }
        mutex.withLock {
            if (cache.size > 40) cache.clear()
            cache[key] = System.currentTimeMillis() to body
        }
        return body
    }

    companion object {
        const val AIR = "https://air-quality-api.open-meteo.com/v1/air-quality"
        const val FX = "https://api.frankfurter.dev/v1/"
        const val CRYPTO = "https://api.coingecko.com/api/v3/simple/price"
        const val WIKI = "https://fr.wikipedia.org/api/rest_v1/"
        private const val USER_AGENT = "PHASMA-launcher"
        private const val MINUTE = 60_000L
        private const val MAX_BODY_BYTES = 2L * 1024 * 1024
    }
}
