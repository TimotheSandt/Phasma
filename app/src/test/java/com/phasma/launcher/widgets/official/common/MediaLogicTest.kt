package com.phasma.launcher.widgets.official.common

import com.phasma.launcher.widgets.OfficialWidgetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-133: pure logic of the media and people widgets. */
class MediaLogicTest {
    @Test
    fun `the playing session wins, its progress and times`() {
        val paused = NowPlaying("podcasts", "Épisode 12", "Radio", playing = false)
        val music = NowPlaying("music", "Titre", "Artiste", playing = true, positionMillis = 60_000, durationMillis = 240_000)
        assertEquals(music, NowPlaying.pick(listOf(paused, music)))
        assertEquals(paused, NowPlaying.pick(listOf(paused)))
        assertNull(NowPlaying.pick(emptyList()))
        assertEquals(0.25f, music.progress!!, 0.001f)
        assertNull(paused.progress)
        assertEquals("3:07", NowPlaying.time(187_000))
        assertEquals("1:02:05", NowPlaying.time(3_725_000))
    }

    @Test
    fun `media fields`() {
        val values = CommonFields.nowPlaying(NowPlaying("music", "Titre", "Artiste", playing = true), "Musique")
        assertEquals("oui", values["media_playing"])
        assertEquals("Musique", values["media_app"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.NOW_PLAYING).map { it.id }.toSet(), values.keys)
        assertEquals(mapOf("media_playing" to "non"), CommonFields.nowPlaying(null, null))
    }

    @Test
    fun `photos turn by the hour, the day or a tap`() {
        val uris = PhotoRotation.parse("content://a\n content://b \n\ncontent://a\ncontent://c")
        assertEquals(listOf("content://a", "content://b", "content://c"), uris)
        assertEquals(uris, PhotoRotation.parse(PhotoRotation.join(uris)))
        val hour = 3_600_000L
        assertEquals(0, PhotoRotation.index(3, PhotoRotation.Period.HOUR, 0, 0))
        assertEquals(1, PhotoRotation.index(3, PhotoRotation.Period.HOUR, hour, 0))
        assertEquals(2, PhotoRotation.index(3, PhotoRotation.Period.HOUR, hour, 1))
        assertEquals(0, PhotoRotation.index(3, PhotoRotation.Period.TAP, 50 * hour, 3))
        assertEquals(1, PhotoRotation.index(3, PhotoRotation.Period.DAY, 24 * hour, 0))
        // The day changes at local midnight: 23:30 UTC is already tomorrow in Paris (UTC+1).
        assertEquals(1, PhotoRotation.index(3, PhotoRotation.Period.DAY, 23 * hour + hour / 2, 0, zoneOffsetMillis = hour))
        assertEquals(0, PhotoRotation.index(0, PhotoRotation.Period.HOUR, hour, 0))
        assertEquals(PhotoRotation.Period.HOUR, PhotoRotation.periodOf(null))
    }

    @Test
    fun `search engines and app matches`() {
        assertEquals("https://duckduckgo.com/?q=caf%C3%A9+cr%C3%A8me", SearchEngine.DUCKDUCKGO.url(" café crème "))
        assertNull(SearchEngine.PHONE.url("x"))
        assertEquals(SearchEngine.PHONE, SearchEngine.of("nope"))
        val apps = listOf("Google Maps", "Messages", "Maps.me", "Agenda", "Émulateur", "Smaps")
        assertEquals(listOf("Maps.me", "Google Maps", "Smaps"), AppMatch.filter(apps, { it }, "maps"))
        assertEquals(listOf("Émulateur"), AppMatch.filter(apps, { it }, "emu"))
        assertTrue(AppMatch.filter(apps, { it }, "  ").isEmpty())
        assertEquals(2, AppMatch.filter(apps, { it }, "a", limit = 2).size)
    }

    @Test
    fun `contact initials and actions`() {
        assertEquals("TS", ContactFace.initials("Timothé  Sandt"))
        assertEquals("A", ContactFace.initials("anna"))
        assertEquals("JD", ContactFace.initials("Jean Paul Dupont"))
        assertEquals("#", ContactFace.initials("+33 6 12 34 56 78"))
        assertEquals(ContactFace.Action.OPEN, ContactFace.actionOf(null))
        assertEquals(ContactFace.Action.DIAL, ContactFace.actionOf("DIAL"))
    }
}
