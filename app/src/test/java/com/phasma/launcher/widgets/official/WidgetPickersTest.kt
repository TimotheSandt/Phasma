package com.phasma.launcher.widgets.official

import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.common.CounterState
import com.phasma.launcher.widgets.official.common.CryptoPrices
import com.phasma.launcher.widgets.official.common.HabitLog
import com.phasma.launcher.widgets.official.common.MobileData
import com.phasma.launcher.widgets.official.common.Rates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T-126: the settings of the Widgets courants are picked, nothing to type in a format (Timothe,
 * 2026-12-05: « la même pour le taux de change »), and what the pickers write is read back by
 * the widgets.
 */
class WidgetPickersTest {

    private val kinds = listOf(
        OfficialWidgetKind.FOCUS, OfficialWidgetKind.MOBILE_DATA, OfficialWidgetKind.HABITS, OfficialWidgetKind.COUNTER,
        OfficialWidgetKind.DAYS_SINCE, OfficialWidgetKind.EXCHANGE, OfficialWidgetKind.CRYPTO,
    )

    @Test
    fun `no field of these widgets is typed text, but their names`() {
        for (kind in kinds) {
            val typed = OfficialSettingsSpec.fieldsFor(kind).filterIsInstance<SettingField.Text>().map { it.key }
            assertTrue("$kind: $typed", typed.all { it == OfficialSettingsSpec.TITLE })
        }
    }

    @Test
    fun `every number starts inside its range, and its range is valid`() {
        for (kind in OfficialWidgetKind.entries) {
            for (field in OfficialSettingsSpec.fieldsFor(kind).filterIsInstance<SettingField.Number>()) {
                assertTrue("$kind ${field.key}", field.min <= field.default && field.default <= field.max)
                assertTrue("$kind ${field.key}", (field.default - field.min) % field.step == 0L)
                // Whatever the picker writes passes the validation.
                for (v in listOf(field.min, field.default, field.max)) {
                    assertNull("$kind ${field.key}=$v", OfficialSettingsSpec.validate(kind, completed(kind) + (field.key to v.toString())))
                }
            }
        }
    }

    /** The other settings a widget needs to be saved (a date, a habit). */
    private fun completed(kind: OfficialWidgetKind): Map<String, String> = when (kind) {
        OfficialWidgetKind.DAYS_SINCE -> mapOf(OfficialSettingsSpec.TARGET to "2026-01-01")
        OfficialWidgetKind.HABITS -> mapOf(OfficialSettingsSpec.HABITS to "Sport")
        OfficialWidgetKind.COUNTDOWN -> mapOf(OfficialSettingsSpec.TARGET to "2030-01-01")
        OfficialWidgetKind.WEATHER, OfficialWidgetKind.WEATHER_WEEK, OfficialWidgetKind.SUN, OfficialWidgetKind.AIR ->
            WeatherPlaceSetting.write(WeatherPlaceSetting.Choice.Here)
        OfficialWidgetKind.RSS -> mapOf(OfficialSettingsSpec.RSS_URL to "https://example.org/feed")
        OfficialWidgetKind.GITHUB_REPO -> mapOf(OfficialSettingsSpec.REPO to "TimotheSandt/Phasma")
        else -> emptyMap()
    }

    @Test
    fun `the numbers written are read by the widgets`() {
        assertEquals(20_000_000_000L, MobileData.limitBytes("20"))
        assertEquals(28, MobileData.cycleDay("28"))
        assertEquals(1_000, CounterState.number("1000", null))
    }

    @Test
    fun `every currency offered is read back, and the euro comes first`() {
        assertEquals("EUR", Rates.CURRENCIES.first().first)
        assertEquals(30, Rates.CURRENCIES.size)
        for ((code, _) in Rates.CURRENCIES) assertEquals(listOf(code), Rates.codes(code))
    }

    @Test
    fun `the currencies picked are read in their order, four at most`() {
        var text: String? = null
        for (code in listOf("USD", "GBP", "CHF", "JPY", "CAD")) {
            text = SettingPickers.togglePick(text, code, 4, Rates.CURRENCIES)
        }
        assertEquals("USD, GBP, CHF, JPY", text)
        assertEquals(listOf("USD", "GBP", "CHF", "JPY"), Rates.codes(text))
        assertEquals("USD, CHF, JPY", SettingPickers.togglePick(text, "GBP", 4, Rates.CURRENCIES))
    }

    @Test
    fun `the base currency is one, a touch replaces it`() {
        assertEquals("USD", SettingPickers.togglePick("EUR", "USD", 1, Rates.CURRENCIES))
        assertEquals("USD", SettingPickers.togglePick("USD", "USD", 1, Rates.CURRENCIES))
    }

    @Test
    fun `a setting typed before is read as the options, whatever its case`() {
        assertEquals(listOf("USD", "GBP"), SettingPickers.picks("usd; gbp", Rates.CURRENCIES))
        // A coin not offered stays, so it can still be shown and removed.
        assertEquals(listOf("bitcoin", "pepe"), SettingPickers.picks("Bitcoin, pepe", CryptoPrices.COINS))
        assertEquals("pepe", SettingPickers.togglePick("bitcoin, pepe", "bitcoin", 5, CryptoPrices.COINS))
    }

    @Test
    fun `every coin offered is a CoinGecko id read back`() {
        for ((id, _) in CryptoPrices.COINS) assertEquals(listOf(id), CryptoPrices.ids(id))
        val text = CryptoPrices.COINS.take(6).fold(null as String?) { t, (id, _) -> SettingPickers.togglePick(t, id, 5, CryptoPrices.COINS) }
        assertEquals(CryptoPrices.COINS.take(5).map { it.first }, CryptoPrices.ids(text))
    }

    @Test
    fun `habit names are written without the separators, empty rows left out`() {
        val text = SettingPickers.writeNames(listOf(" Sport ", "", "Eau, thé", "Lecture;  soir"))
        assertEquals("Sport, Eau thé, Lecture soir", text)
        assertEquals(listOf("Sport", "Eau thé", "Lecture soir"), HabitLog.names(text))
        assertEquals(listOf("Sport", "Eau thé", "Lecture soir"), SettingPickers.names(text))
        assertEquals(listOf("Sport", "Lecture"), SettingPickers.names("Sport\nLecture"))
    }

    @Test
    fun `the start date is a date alone, read back by the widget`() {
        val field = OfficialSettingsSpec.fieldsFor(OfficialWidgetKind.DAYS_SINCE).filterIsInstance<SettingField.DateTime>().single()
        assertEquals(false, field.withTime)
        val text = SettingPickers.writeDateTime(java.time.LocalDate.of(2026, 1, 1), null)
        assertNull(OfficialSettingsSpec.validate(OfficialWidgetKind.DAYS_SINCE, mapOf(OfficialSettingsSpec.TARGET to text)))
    }

    @Test
    fun `a long list shows its first options and the picks, the rest on demand`() {
        // Seen on the emulator (2026-12-29): 30 currencies, one chip a line, twice over.
        val shown = SettingPickers.visibleOptions(Rates.CURRENCIES, listOf("MXN"), expanded = false)
        assertEquals(listOf("EUR", "USD", "GBP", "CHF", "JPY", "CAD", "MXN"), shown)
        assertEquals(Rates.CURRENCIES.map { it.first }, SettingPickers.visibleOptions(Rates.CURRENCIES, listOf("MXN"), expanded = true))
        // A pick typed before and not offered is shown too, so it can be removed.
        assertEquals(listOf("bitcoin", "ethereum", "solana", "binancecoin", "ripple", "cardano", "pepe"),
            SettingPickers.visibleOptions(CryptoPrices.COINS, listOf("pepe", "bitcoin"), expanded = false))
        // A short list is shown whole.
        val few = listOf("a" to "A", "b" to "B")
        assertEquals(listOf("a", "b"), SettingPickers.visibleOptions(few, emptyList(), expanded = false))
    }

    @Test
    fun `a number typed before is stored as the picker shows it`() {
        val limit = SettingField.Number("limit", "Forfait", 1, 500, 1, 20, "Go", none = "Sans limite")
        // Review #159: the picker showed 3 Go while the widget kept 2,5.
        assertEquals("3", SettingPickers.storedNumber("2,5", limit))
        assertEquals("500", SettingPickers.storedNumber("600", limit))
        assertEquals("20", SettingPickers.storedNumber(" 20 ", limit))
        // Unreadable with a « none » chip: the chip is shown, so nothing is stored.
        assertNull(SettingPickers.storedNumber("beaucoup", limit))
        assertNull(SettingPickers.storedNumber("NaN", limit))
        assertNull(SettingPickers.storedNumber("Infinity", limit))
        assertNull(SettingPickers.storedNumber(null, limit))
        // Without one, the default is shown, so the default is stored.
        val step = SettingField.Number("step", "Pas", 1, 100, 1, 1, "")
        assertEquals("1", SettingPickers.storedNumber("x", step))
        assertNull(SettingPickers.storedNumber(null, step))
    }
}
