package com.phasma.launcher.screenstates

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser

/** How the name of a Screen State is drawn on its name page (T-81). */
enum class StateTitleStyle(val label: String) {
    /** Large, bold, in the state's accent colour. */
    LARGE("Grand"),

    /** Smaller, white, light. */
    DISCREET("Discret"),

    /** White on a band of the accent colour. */
    BANNER("Bandeau"),

    /** Capitals, spaced, white. */
    CAPITALS("Majuscules"),
}

/** Name of a state on its name page: centre at ([x], [y]), fractions of the page (0 to 1), and its [style]. */
data class StateTitle(
    val x: Float = 0.5f,
    val y: Float = 0.3f,
    val style: StateTitleStyle = StateTitleStyle.LARGE,
)

/**
 * Pages of a Screen State (T-81, Q-37 point 6): [page] is the index of its normal page, a home
 * grid of its own (apps and widgets, stored like those of a home page under that index; null until
 * it is first shown), and [title] places its name on its name page.
 */
data class StatePageLayout(val page: Int? = null, val title: StateTitle = StateTitle())

/**
 * Stored form and rules of [StatePageLayout], kept in `screen_states.pagesJson` (until T-81 an
 * unused "[]"): `{"page":1000,"title":{"x":0.5,"y":0.3,"style":"LARGE"}}`. Pure, unit tested.
 *
 * The normal page of a state uses a page index from [FIRST_PAGE] on, far above the home pages
 * (at most 9): home apps and widgets need no new column, and the home page code tells them apart
 * with [isStatePage] (never counted, moved nor renumbered with the home pages).
 */
object StatePages {

    const val FIRST_PAGE = 1000

    fun isStatePage(page: Int): Boolean = page >= FIRST_PAGE

    /** Anything that is not the object above (the old "[]", broken JSON) gives the default layout. */
    fun decode(json: String): StatePageLayout = try {
        val root = JsonParser.parseString(json)
        if (!root.isJsonObject) {
            StatePageLayout()
        } else {
            val obj = root.asJsonObject
            val page = obj.intOrNull("page")?.takeIf(::isStatePage)
            val title = obj.get("title")?.takeIf { it.isJsonObject }?.asJsonObject
            StatePageLayout(
                page = page,
                title = StateTitle(
                    x = title?.floatOrNull("x")?.coerceIn(0f, 1f) ?: StateTitle().x,
                    y = title?.floatOrNull("y")?.coerceIn(0f, 1f) ?: StateTitle().y,
                    style = title?.stringOrNull("style")?.let { name -> StateTitleStyle.entries.firstOrNull { it.name == name } }
                        ?: StateTitle().style,
                ),
            )
        }
    } catch (e: JsonParseException) {
        StatePageLayout()
    } catch (e: IllegalStateException) {
        StatePageLayout()
    }

    fun encode(layout: StatePageLayout): String = JsonObject().apply {
        layout.page?.let { addProperty("page", it) }
        add(
            "title",
            JsonObject().apply {
                addProperty("x", layout.title.x)
                addProperty("y", layout.title.y)
                addProperty("style", layout.title.style.name)
            },
        )
    }.toString()

    /**
     * Page index for a state that has none yet: after every page already given ([used], the
     * pages of the states, and [counter], the next index ever given, kept even when a state is
     * deleted so that a new state never shows a deleted state's apps and widgets).
     */
    fun nextPage(counter: Int?, used: Collection<Int>): Int =
        maxOf(FIRST_PAGE, counter ?: FIRST_PAGE, (used.filter(::isStatePage).maxOrNull() ?: (FIRST_PAGE - 1)) + 1)

    /**
     * What to store when a state is saved with [incoming] while [stored] is in the database: an
     * editor opened before the state got its page must not take it away (its apps and widgets
     * would be lost). The stored layout wins when [incoming] has no page.
     */
    fun keepPage(stored: String?, incoming: String): String {
        if (stored == null || decode(incoming).page != null) return incoming
        return if (decode(stored).page != null) stored else incoming
    }

    /** [title] centred at ([x], [y]), kept on the page. */
    fun moveTitle(title: StateTitle, x: Float, y: Float): StateTitle =
        title.copy(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f))

    /** Widget ids of a state's page, top to bottom then left to right ([widgets]: id, y, x). */
    fun pageWidgetOrder(widgets: List<Triple<String, Float, Float>>): List<String> =
        widgets.sortedWith(compareBy<Triple<String, Float, Float>>({ it.second }, { it.third }, { it.first })).map { it.first }

    /**
     * Widgets of a state (T-82): those of its page; while its page holds none, the [legacy] list
     * chosen with "Widgets affichés" before T-82 (states made from a widget's trigger keep theirs).
     */
    fun effectiveWidgetIds(pageWidgets: List<String>, legacy: List<String>): List<String> = pageWidgets.ifEmpty { legacy }

    /** One step of the TalkBack moves (left, right, up, down). */
    const val NUDGE = 0.1f

    private fun JsonObject.intOrNull(key: String): Int? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asNumber?.toDouble()
            ?.takeIf { it % 1.0 == 0.0 && it in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble() }?.toInt()

    private fun JsonObject.floatOrNull(key: String): Float? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asFloat?.takeIf { it.isFinite() }

    private fun JsonObject.stringOrNull(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
}
