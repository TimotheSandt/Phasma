package com.phasma.launcher.widgets.official.common

import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

/** What a media app is playing (T-133), read from its media session. Pure. */
data class NowPlaying(
    val packageName: String,
    val title: String,
    val artist: String,
    val playing: Boolean,
    val positionMillis: Long? = null,
    val durationMillis: Long? = null,
) {
    /** 0..1, or null without a known length. */
    val progress: Float?
        get() {
            val d = durationMillis?.takeIf { it > 0 } ?: return null
            return ((positionMillis ?: return null).toFloat() / d).coerceIn(0f, 1f)
        }

    companion object {
        /** The session to show among [sessions] (most important first): the first playing, else the first. */
        fun pick(sessions: List<NowPlaying>): NowPlaying? = sessions.firstOrNull { it.playing } ?: sessions.firstOrNull()

        /** `3:07`, `1:02:05`. */
        fun time(millis: Long): String {
            val s = millis / 1000
            return if (s >= 3600) "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60)
            else "%d:%02d".format(Locale.ROOT, s / 60, s % 60)
        }
    }
}

/** Photos of the « Photo » widget (T-133): the chosen pictures and which one shows. Pure. */
object PhotoRotation {
    enum class Period(val label: String, val millis: Long?) {
        HOUR("Toutes les heures", 3_600_000L),
        DAY("Chaque jour", 86_400_000L),
        TAP("Au toucher seulement", null),
    }

    /** Settings value of the chosen pictures: one content URI per line. */
    fun parse(text: String?): List<String> = text.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun join(uris: List<String>): String = uris.distinct().joinToString("\n")

    /** Index of the picture shown at [now] among [count], moved on by [taps]. */
    fun index(count: Int, period: Period, now: Long, taps: Int, zoneOffsetMillis: Long = 0): Int {
        if (count <= 0) return 0
        val steps = period.millis?.let { (now + zoneOffsetMillis) / it } ?: 0L
        return (((steps + taps) % count + count) % count).toInt()
    }

    fun periodOf(id: String?): Period = Period.entries.firstOrNull { it.name == id } ?: Period.HOUR

    /** Pictures kept at most (each needs a lasting read grant). */
    const val MAX = 30
}

/** Search bar of the « Recherche » widget (T-133): engines and app matches. Pure. */
enum class SearchEngine(val label: String, private val base: String?) {
    PHONE("Recherche du téléphone", null),
    GOOGLE("Google", "https://www.google.com/search?q="),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q="),
    QWANT("Qwant", "https://www.qwant.com/?q="),
    ECOSIA("Ecosia", "https://www.ecosia.org/search?q="),
    BING("Bing", "https://www.bing.com/search?q=");

    /** Web address of [query] on this engine; null for the phone's own search app. */
    fun url(query: String): String? = base?.let { it + URLEncoder.encode(query.trim(), "UTF-8") }

    companion object {
        fun of(id: String?): SearchEngine = entries.firstOrNull { it.name == id } ?: PHONE
    }
}

object AppMatch {
    private fun fold(t: String) = Normalizer.normalize(t.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /**
     * Apps whose label matches [query] (case and accents ignored): labels starting with it first,
     * then a word starting with it, then containing it; at most [limit].
     */
    fun <T> filter(apps: List<T>, label: (T) -> String, query: String, limit: Int = 4): List<T> {
        val q = fold(query.trim())
        if (q.isEmpty()) return emptyList()
        return apps.mapNotNull { app ->
            val l = fold(label(app))
            val rank = when {
                l.startsWith(q) -> 0
                l.split(' ', '-', '.').any { it.startsWith(q) } -> 1
                l.contains(q) -> 2
                else -> return@mapNotNull null
            }
            rank to app
        }.sortedWith(compareBy({ it.first }, { label(it.second).lowercase(Locale.ROOT) })).take(limit).map { it.second }
    }
}

/** Favourite contacts of the « Contacts favoris » widget (T-133). Pure. */
object ContactFace {
    /** `TS` for « Timothé Sandt », `A` for « anna », `#` for a number. */
    fun initials(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() && it.first().isLetter() }
        return when {
            words.isEmpty() -> "#"
            words.size == 1 -> words[0].take(1).uppercase(Locale.FRENCH)
            else -> (words.first().take(1) + words.last().take(1)).uppercase(Locale.FRENCH)
        }
    }

    enum class Action(val label: String) { OPEN("Ouvrir la fiche"), DIAL("Composer le numéro"), MESSAGE("Écrire un message") }

    fun actionOf(id: String?): Action = Action.entries.firstOrNull { it.name == id } ?: Action.OPEN
}
