package com.phasma.launcher.widgets.official.common

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.w3c.dom.Element
import java.io.StringReader
import java.time.LocalDate
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

/** A body the online widgets could not read (T-135). */
class OnlineException(message: String, cause: Throwable? = null) : Exception(message, cause)

private fun obj(json: String): JsonObject = try {
    JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject ?: throw OnlineException("Réponse illisible")
} catch (e: com.google.gson.JsonParseException) {
    throw OnlineException("Réponse illisible", e)
}

private fun JsonObject.num(key: String): Double? = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble
private fun JsonObject.str(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive }?.asString
private fun JsonObject.child(key: String): JsonObject? = get(key)?.takeIf { it.isJsonObject }?.asJsonObject
private fun JsonElement.objects(): List<JsonObject> = if (isJsonArray) asJsonArray.filter { it.isJsonObject }.map { it.asJsonObject } else emptyList()

/** Air quality, UV and pollen of a place (« Air et UV », Open-Meteo air quality). Pure. */
data class AirQuality(val aqi: Int?, val pm25: Double?, val pm10: Double?, val uv: Double?, val pollen: Map<String, Double>) {
    /** European AQI level. */
    val level: String? get() = aqi?.let(::aqiLevel)

    /** The strongest pollen now, with its name, or null when there is none. */
    val topPollen: Pair<String, Double>? get() = pollen.filterValues { it > 0 }.maxByOrNull { it.value }?.toPair()

    companion object {
        val POLLENS = linkedMapOf(
            "alder_pollen" to "Aulne", "birch_pollen" to "Bouleau", "grass_pollen" to "Graminées",
            "mugwort_pollen" to "Armoise", "olive_pollen" to "Olivier", "ragweed_pollen" to "Ambroisie",
        )
        val AQI_LEVELS = listOf("bon", "correct", "moyen", "médiocre", "très mauvais", "extrêmement mauvais")
        val UV_LEVELS = listOf("faible", "modéré", "élevé", "très élevé", "extrême")
        val POLLEN_LEVELS = listOf("aucun", "faible", "moyen", "élevé")

        fun aqiLevel(aqi: Int): String = AQI_LEVELS[when {
            aqi < 20 -> 0
            aqi < 40 -> 1
            aqi < 60 -> 2
            aqi < 80 -> 3
            aqi <= 100 -> 4
            else -> 5
        }]

        fun uvLevel(uv: Double): String = UV_LEVELS[when {
            uv < 3 -> 0
            uv < 6 -> 1
            uv < 8 -> 2
            uv < 11 -> 3
            else -> 4
        }]

        /** Rough levels in grains/m³, the same for every pollen. */
        fun pollenLevel(grains: Double?): String = POLLEN_LEVELS[when {
            grains == null || grains < 1 -> 0
            grains < 20 -> 1
            grains < 80 -> 2
            else -> 3
        }]

        fun parse(json: String): AirQuality {
            val current = obj(json).child("current") ?: throw OnlineException("Réponse sans qualité de l'air")
            return AirQuality(
                aqi = current.num("european_aqi")?.roundToInt(),
                pm25 = current.num("pm2_5"),
                pm10 = current.num("pm10"),
                uv = current.num("uv_index"),
                pollen = POLLENS.mapNotNull { (key, name) -> current.num(key)?.let { name to it } }.toMap(),
            )
        }
    }
}

/** Exchange rates of the European Central Bank (« Taux de change », Frankfurter). Pure. */
object Rates {
    data class Latest(val base: String, val date: String, val rates: Map<String, Double>)

    fun latest(json: String): Latest {
        val o = obj(json)
        val rates = o.child("rates") ?: throw OnlineException("Réponse sans taux")
        return Latest(o.str("base").orEmpty(), o.str("date").orEmpty(), rates.keySet().mapNotNull { k -> rates.num(k)?.let { k to it } }.toMap())
    }

    /** Daily rates of [symbol] over a period, oldest first. */
    fun history(json: String, symbol: String): List<Pair<LocalDate, Double>> {
        val rates = obj(json).child("rates") ?: throw OnlineException("Réponse sans taux")
        return rates.keySet().mapNotNull { day ->
            val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return@mapNotNull null
            rates.child(day)?.num(symbol)?.let { date to it }
        }.sortedBy { it.first }
    }

    /** Change from the first to the last value, in percent. */
    fun changePercent(values: List<Double>): Double? {
        val first = values.firstOrNull()?.takeIf { it != 0.0 } ?: return null
        return (values.last() - first) / first * 100
    }

    /**
     * The currencies Frankfurter publishes (its `currencies` list, checked on 2026-12-10), code to
     * French name, for the pickers of the settings (T-126). The euro first: the default base.
     */
    val CURRENCIES: List<Pair<String, String>> = listOf(
        "EUR" to "euro", "USD" to "dollar américain", "GBP" to "livre sterling", "CHF" to "franc suisse",
        "JPY" to "yen", "CAD" to "dollar canadien", "AUD" to "dollar australien", "NZD" to "dollar néo-zélandais",
        "CNY" to "yuan", "HKD" to "dollar de Hong Kong", "SGD" to "dollar de Singapour", "KRW" to "won",
        "INR" to "roupie indienne", "IDR" to "roupie indonésienne", "MYR" to "ringgit", "PHP" to "peso philippin",
        "THB" to "baht", "SEK" to "couronne suédoise", "NOK" to "couronne norvégienne", "DKK" to "couronne danoise",
        "ISK" to "couronne islandaise", "CZK" to "couronne tchèque", "PLN" to "zloty", "HUF" to "forint",
        "RON" to "leu roumain", "TRY" to "livre turque", "ILS" to "shekel", "ZAR" to "rand",
        "BRL" to "réal brésilien", "MXN" to "peso mexicain",
    ).map { (code, name) -> code to "$code · $name" }

    /** Currency codes of a setting (`USD, gbp`), upper case, three letters, at most four. */
    fun codes(text: String?): List<String> =
        text.orEmpty().split(',', ' ', ';').map { it.trim().uppercase(Locale.ROOT) }.filter { it.matches(Regex("[A-Z]{3}")) }.distinct().take(4)

    /** `1,0827`, `0,834`, `162,35`: four significant digits at least, French decimals. */
    fun text(rate: Double): String = when {
        rate >= 100 -> "%.2f".format(Locale.FRENCH, rate)
        else -> "%.4f".format(Locale.FRENCH, rate)
    }
}

// Spaces of the French number format, shown as plain spaces.
private const val NARROW_NBSP = '\u202F'
private const val NBSP = '\u00A0'

/** Crypto prices (« Crypto », CoinGecko simple price). Pure. */
object CryptoPrices {
    data class Coin(val id: String, val price: Double, val change24h: Double?)

    /** Coins of [ids] found in the body, in the order asked. */
    fun parse(json: String, ids: List<String>, currency: String): List<Coin> {
        val o = obj(json)
        return ids.mapNotNull { id ->
            val c = o.child(id) ?: return@mapNotNull null
            val price = c.num(currency) ?: return@mapNotNull null
            Coin(id, price, c.num("${currency}_24h_change"))
        }
    }

    /** Coins offered by the settings' picker (T-126): CoinGecko id to name, ids checked on 2026-12-10. */
    val COINS: List<Pair<String, String>> = listOf(
        "bitcoin" to "Bitcoin", "ethereum" to "Ethereum", "solana" to "Solana", "binancecoin" to "BNB",
        "ripple" to "XRP", "cardano" to "Cardano", "dogecoin" to "Dogecoin", "tron" to "TRON",
        "avalanche-2" to "Avalanche", "the-open-network" to "Toncoin", "chainlink" to "Chainlink",
        "polkadot" to "Polkadot", "litecoin" to "Litecoin", "bitcoin-cash" to "Bitcoin Cash",
        "stellar" to "Stellar", "monero" to "Monero", "near" to "NEAR", "shiba-inu" to "Shiba Inu",
        "tether" to "Tether (USDT)", "usd-coin" to "USD Coin",
    )

    /** CoinGecko ids of a setting (`bitcoin, ethereum`), at most five. */
    fun ids(text: String?): List<String> =
        text.orEmpty().split(',', ' ', ';').map { it.trim().lowercase(Locale.ROOT) }.filter { it.matches(Regex("[a-z0-9-]{2,60}")) }.distinct().take(5)

    /** `47 737 €`, `1 454,95 €`, `0,3412 $`. */
    fun price(value: Double, currency: String): String {
        val sign = if (currency == "usd") "$" else "€"
        val digits = when {
            value >= 1_000 -> 0
            value >= 1 -> 2
            else -> 4
        }
        return String.format(Locale.FRENCH, "%,.${digits}f", value).replace(NARROW_NBSP, ' ').replace(NBSP, ' ') + " " + sign
    }

    fun label(id: String): String = id.split('-').joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.FRENCH) } }
}

/** A headline of « Fil RSS ». */
data class FeedItem(val title: String, val link: String)

/** RSS 2.0 and Atom feeds (« Fil RSS »). Pure. */
object FeedParser {
    private const val BOM = '\uFEFF'

    data class Feed(val title: String, val items: List<FeedItem>)

    /** Any DTD, refused before parsing: Android's parser may not know `disallow-doctype-decl` (revue de #138). */
    private val DOCTYPE = Regex("<!DOCTYPE", RegexOption.IGNORE_CASE)

    fun parse(xml: String, limit: Int = 10): Feed {
        if (DOCTYPE.containsMatchIn(xml)) throw OnlineException("Fil refusé : DTD interdite")
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            // No DTD, no outside entity (refused by parsers that do not know the feature: they load none anyway).
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val doc = try {
            factory.newDocumentBuilder().parse(org.xml.sax.InputSource(StringReader(xml.trimStart(BOM, ' ', '\n', '\r', '\t'))))
        } catch (e: Exception) {
            throw OnlineException("Fil illisible", e)
        }
        val root = doc.documentElement ?: throw OnlineException("Fil vide")
        fun Element.text(name: String): String? {
            val nodes = getElementsByTagNameNS("*", name).let { if (it.length == 0) getElementsByTagName(name) else it }
            for (i in 0 until nodes.length) {
                val n = nodes.item(i) as? Element ?: continue
                if (n.parentNode == this) return n.textContent?.trim()?.takeIf { it.isNotEmpty() }
            }
            return null
        }
        val atom = root.localName == "feed" || root.nodeName == "feed"
        val channel = if (atom) root else root.getElementsByTagName("channel").item(0) as? Element ?: root
        val itemTag = if (atom) "entry" else "item"
        val nodes = root.getElementsByTagNameNS("*", itemTag).let { if (it.length == 0) root.getElementsByTagName(itemTag) else it }
        val items = (0 until nodes.length).mapNotNull { i ->
            val e = nodes.item(i) as? Element ?: return@mapNotNull null
            val title = e.text("title")?.let(::clean) ?: return@mapNotNull null
            val link = if (atom) {
                val links = e.getElementsByTagNameNS("*", "link")
                (0 until links.length).map { links.item(it) as Element }
                    .sortedBy { if (it.getAttribute("rel").let { r -> r.isEmpty() || r == "alternate" }) 0 else 1 }
                    .firstOrNull()?.getAttribute("href").orEmpty()
            } else {
                e.text("link") ?: e.text("guid").orEmpty()
            }
            FeedItem(title, link.trim())
        }.take(limit)
        return Feed(channel.text("title")?.let(::clean).orEmpty(), items)
    }

    /** Text without tags or runs of blanks. */
    private fun clean(text: String): String = text.replace(Regex("<[^>]*>"), "").replace(Regex("\\s+"), " ").trim()

    /** True for an https address with a host that OkHttp can call. */
    fun validUrl(text: String?): Boolean {
        val url = text?.trim()?.toHttpUrlOrNull() ?: return false
        return url.isHttps && url.host.isNotBlank()
    }
}

/** French Wikipedia feeds (« Wikipédia »). Pure. */
object Wiki {
    data class Entry(val heading: String, val text: String, val url: String?)

    enum class Mode(val label: String) { ON_THIS_DAY("Ce jour-là"), MOST_READ("Le plus lu hier"), RANDOM("Article au hasard") }

    fun modeOf(id: String?): Mode = Mode.entries.firstOrNull { it.name == id } ?: Mode.ON_THIS_DAY

    private fun pageUrl(page: JsonObject?): String? = page?.child("content_urls")?.child("mobile")?.str("page")
        ?: page?.child("content_urls")?.child("desktop")?.str("page")

    /** Events of « Ce jour-là » of the featured feed, newest first. */
    fun onThisDay(json: String): List<Entry> = obj(json).get("onthisday")?.objects().orEmpty().mapNotNull { e ->
        val text = e.str("text")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val year = e.get("year")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        Entry(year, text, pageUrl(e.get("pages")?.objects()?.firstOrNull()))
    }

    /** Most read articles of yesterday, most read first (main page and specials left out). */
    fun mostRead(json: String): List<Entry> = obj(json).child("mostread")?.get("articles")?.objects().orEmpty()
        .filter { (it.child("namespace")?.num("id") ?: 0.0) == 0.0 && it.str("title") != "Wikipédia:Accueil_principal" }
        .mapNotNull { a ->
            val title = a.child("titles")?.str("normalized") ?: a.str("title")?.replace('_', ' ') ?: return@mapNotNull null
            Entry(title, a.str("extract")?.trim().orEmpty().ifEmpty { a.str("description").orEmpty() }, pageUrl(a))
        }

    fun summary(json: String): Entry {
        val o = obj(json)
        val title = o.child("titles")?.str("normalized") ?: o.str("title") ?: throw OnlineException("Article sans titre")
        return Entry(title, o.str("extract")?.trim().orEmpty(), pageUrl(o))
    }
}
