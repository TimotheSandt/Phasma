package com.phasma.launcher.widgets.official.common

import com.phasma.launcher.widgets.OfficialWidgetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** T-135: parsers of the online widgets, on bodies shaped like the real answers (2026-12-04). */
class OnlineLogicTest {
    @Test
    fun `air quality uv and pollen`() {
        val air = AirQuality.parse(
            """{"latitude":48.8,"current":{"time":"2026-12-04T06:00","european_aqi":46,"pm2_5":14.4,"pm10":17.3,"uv_index":0.00,""" +
                """"birch_pollen":0.0,"grass_pollen":35.5,"ragweed_pollen":null,"alder_pollen":2.0}}""",
        )
        assertEquals(46, air.aqi)
        assertEquals("moyen", air.level)
        assertEquals("Graminées" to 35.5, air.topPollen)
        assertEquals("moyen", AirQuality.pollenLevel(35.5))
        assertEquals("aucun", AirQuality.pollenLevel(null))
        assertEquals("élevé", AirQuality.uvLevel(7.0))
        assertEquals("extrême", AirQuality.uvLevel(11.0))
        assertEquals("extrêmement mauvais", AirQuality.aqiLevel(120))
        val values = CommonFields.air(air)
        assertEquals("46", values["aqi"])
        assertEquals("0.0", values["uv_index"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.AIR).map { it.id }.toSet(), values.keys)
    }

    @Test(expected = OnlineException::class)
    fun `an error page is not air`() {
        AirQuality.parse("<html>502</html>")
    }

    @Test
    fun `exchange rates and their history`() {
        val latest = Rates.latest("""{"amount":1.0,"base":"EUR","date":"2026-12-03","rates":{"CHF":0.9187,"GBP":0.834,"USD":1.0827}}""")
        assertEquals("EUR", latest.base)
        assertEquals(1.0827, latest.rates["USD"]!!, 1e-9)
        val history = Rates.history(
            """{"base":"EUR","rates":{"2026-12-03":{"USD":1.0827},"2026-11-27":{"USD":1.0957},"2026-12-01":{"USD":1.0907}}}""",
            "USD",
        )
        assertEquals(LocalDate.of(2026, 11, 27), history.first().first)
        val change = Rates.changePercent(history.map { it.second })!!
        assertEquals(-1.19, change, 0.01)
        assertEquals(listOf("USD", "GBP"), Rates.codes("usd, gbp; nope, USD"))
        assertEquals("1,0827", Rates.text(1.0827))
        assertEquals("162,35", Rates.text(162.354))
        val values = CommonFields.exchange(1.0827, history.map { it.second })
        assertEquals("1.0827", values["rate"])
        assertEquals("-1.2", values["change_30d"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.EXCHANGE).map { it.id }.toSet(), values.keys)
        assertFalse("change_30d" in CommonFields.exchange(1.0, listOf(1.0)))
    }

    @Test
    fun `crypto prices in the order asked`() {
        val coins = CryptoPrices.parse(
            """{"ethereum":{"eur":1454.95,"eur_24h_change":-4.36},"bitcoin":{"eur":47737,"eur_24h_change":-11.92}}""",
            listOf("bitcoin", "ethereum", "dogecoin"), "eur",
        )
        assertEquals(listOf("bitcoin", "ethereum"), coins.map { it.id })
        assertEquals(-11.92, coins[0].change24h!!, 1e-9)
        assertEquals("47 737 €", CryptoPrices.price(47737.0, "eur"))
        assertEquals("1 455 €", CryptoPrices.price(1454.95, "eur"))
        assertEquals("142,50 €", CryptoPrices.price(142.5, "eur"))
        assertEquals("0,3412 $", CryptoPrices.price(0.34123, "usd"))
        assertEquals(listOf("bitcoin", "shiba-inu"), CryptoPrices.ids("Bitcoin, shiba-inu, $$"))
        assertEquals("Shiba Inu", CryptoPrices.label("shiba-inu"))
        val values = CommonFields.crypto(coins.first())
        assertEquals("47737.00", values["price"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.CRYPTO).map { it.id }.toSet(), values.keys)
        assertTrue(CommonFields.crypto(null).isEmpty())
    }

    @Test
    fun `rss and atom feeds`() {
        val rss = FeedParser.parse(
            """<?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/"><channel><title>Le Monde.fr</title>
            <item><title><![CDATA[Un <b>titre</b>  avec   espaces]]></title><link>https://www.lemonde.fr/a.html</link>
            <media:content url="x"><media:title>image</media:title></media:content></item>
            <item><title>Deuxième</title><guid>https://www.lemonde.fr/b.html</guid></item>
            <item><link>https://sans-titre</link></item>
            </channel></rss>""",
        )
        assertEquals("Le Monde.fr", rss.title)
        assertEquals(listOf(FeedItem("Un titre avec espaces", "https://www.lemonde.fr/a.html"), FeedItem("Deuxième", "https://www.lemonde.fr/b.html")), rss.items)
        val atom = FeedParser.parse(
            """<feed xmlns="http://www.w3.org/2005/Atom"><title>Blog</title>
            <entry><title>Billet</title><link rel="edit" href="https://blog/edit"/><link href="https://blog/billet"/></entry></feed>""",
        )
        assertEquals("Blog", atom.title)
        assertEquals(listOf(FeedItem("Billet", "https://blog/billet")), atom.items)
        assertEquals(mapOf("latest_title" to "Billet"), CommonFields.rss(atom))
        assertTrue(FeedParser.validUrl("https://www.lemonde.fr/rss/une.xml"))
        assertFalse(FeedParser.validUrl("http://insecure.example/rss"))
        assertFalse(FeedParser.validUrl("pas une adresse"))
    }

    @Test(expected = OnlineException::class)
    fun `a feed with an outside entity is refused`() {
        FeedParser.parse("""<?xml version="1.0"?><!DOCTYPE r [<!ENTITY x SYSTEM "file:///etc/passwd">]><rss><channel><title>&x;</title></channel></rss>""")
    }

    @Test
    fun `a DTD is refused before parsing, whatever the parser knows (revue de #138)`() {
        for (xml in listOf(
            """<?xml version="1.0"?><!DOCTYPE rss SYSTEM "http://example.com/rss.dtd"><rss><channel><title>T</title></channel></rss>""",
            """<!-- avant --><!doctype rss><rss><channel><title>T</title></channel></rss>""",
        )) {
            val e = runCatching { FeedParser.parse(xml) }.exceptionOrNull()
            assertEquals(xml, "Fil refusé : DTD interdite", e?.message)
        }
    }

    @Test
    fun `wikipedia on this day, most read and summary`() {
        val featured = """{"onthisday":[{"text":"inauguration du Bauhaus à Dessau.","year":1926,"pages":[{"content_urls":{"mobile":{"page":"https://fr.m.wikipedia.org/wiki/Bauhaus"}}}]},{"text":""}],
            "mostread":{"articles":[{"title":"Wikipédia:Accueil_principal","namespace":{"id":4}},{"title":"Marie_Curie","titles":{"normalized":"Marie Curie"},"namespace":{"id":0},"extract":"Physicienne.","content_urls":{"desktop":{"page":"https://fr.wikipedia.org/wiki/Marie_Curie"}}}]}}"""
        val otd = Wiki.onThisDay(featured)
        assertEquals(1, otd.size)
        assertEquals(Wiki.Entry("1926", "inauguration du Bauhaus à Dessau.", "https://fr.m.wikipedia.org/wiki/Bauhaus"), otd[0])
        assertEquals(listOf(Wiki.Entry("Marie Curie", "Physicienne.", "https://fr.wikipedia.org/wiki/Marie_Curie")), Wiki.mostRead(featured))
        assertEquals("Lyon", Wiki.summary("""{"title":"Lyon","extract":"Ville."}""").heading)
        assertNull(Wiki.summary("""{"title":"Lyon"}""").url)
        assertEquals(Wiki.Mode.ON_THIS_DAY, Wiki.modeOf(null))
    }

    @Test
    fun `a feed address is https and callable by OkHttp (revue de #132)`() {
        assertTrue(FeedParser.validUrl(" https://www.lemonde.fr/rss/une.xml "))
        assertFalse(FeedParser.validUrl("http://www.lemonde.fr/rss/une.xml"))
        assertFalse(FeedParser.validUrl("https://example.com:99999/rss")) // java.net.URI took it, OkHttp refuses it
        assertFalse(FeedParser.validUrl("ftp://example.com/rss"))
        assertFalse(FeedParser.validUrl(""))
        assertFalse(FeedParser.validUrl(null))
    }
}
