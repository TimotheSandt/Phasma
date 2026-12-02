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

/** How the buttons of a state's name page are drawn (T-86). */
enum class StateButtonStyle(val label: String) {
    /** Main action filled in the accent colour, the others outlined (as before T-86). */
    PILLS("Pilules"),

    /** Every button outlined in white. */
    OUTLINED("Contour"),

    /** Round icon buttons with a short name under them. */
    ICONS("Icônes"),

    /** Buttons on a glass card, in the launcher theme. */
    GLASS("Verre"),
}

/** Buttons of a state's name page (T-86): centre at ([x], [y]), fractions of the page, and their [style]. */
data class StateButtons(
    val x: Float = 0.5f,
    val y: Float = 0.85f,
    val style: StateButtonStyle = StateButtonStyle.PILLS,
)

/**
 * Pages of a Screen State (T-81, Q-37 point 6; T-86, Q-38 point 7): [page] is the index of its
 * first page, a home grid of its own (apps and widgets, stored like those of a home page under
 * that index; null until it is first shown), [pageCount] how many pages it has (each one its own
 * grid, [StatePages.pageIndex]), [title] and [buttons] place its name and buttons on its name page.
 */
data class StatePageLayout(
    val page: Int? = null,
    val title: StateTitle = StateTitle(),
    val pageCount: Int = 1,
    val buttons: StateButtons = StateButtons(),
) {
    /** Indices of the pages of the state, in order; empty until it has a first page. */
    val pages: List<Int> get() = page?.let { first -> (0 until pageCount).map { StatePages.pageIndex(first, it) } }.orEmpty()

    /** Grid of the state's name page (T-104, its « page à gauche »), once it has a first page. */
    val namePage: Int? get() = page?.let(StatePages::namePageIndex)
}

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

    /**
     * Pages after the first one of each state (T-86) use indices from [EXTRA_FIRST] on, a block
     * of [MAX_PAGES] per state: the first page keeps the index it was given (no migration).
     */
    const val EXTRA_FIRST = 100_000

    /** Pages of a state at most (as for home, `HomeAppGrid.MAX_PAGES`). */
    const val MAX_PAGES = 9

    fun isStatePage(page: Int): Boolean = page >= FIRST_PAGE

    /** Index of page [position] (0 = the first one) of the state whose first page is [first]. */
    fun pageIndex(first: Int, position: Int): Int =
        if (position <= 0) first else EXTRA_FIRST + (first - FIRST_PAGE) * MAX_PAGES + position

    /**
     * Grid index of the name page of the state whose first page is [first] (T-104): slot 0 of the
     * state's block of extra pages, which [pageIndex] never gives (its extra pages start at 1).
     */
    fun namePageIndex(first: Int): Int = EXTRA_FIRST + (first - FIRST_PAGE) * MAX_PAGES

    /** [count] clamped to 1 .. [MAX_PAGES]. */
    fun clampPageCount(count: Int): Int = count.coerceIn(1, MAX_PAGES)

    /** Anything that is not the object above (the old "[]", broken JSON) gives the default layout. */
    fun decode(json: String): StatePageLayout = try {
        val root = JsonParser.parseString(json)
        if (!root.isJsonObject) {
            StatePageLayout()
        } else {
            val obj = root.asJsonObject
            val page = obj.intOrNull("page")?.takeIf { it in FIRST_PAGE until EXTRA_FIRST }
            val title = obj.get("title")?.takeIf { it.isJsonObject }?.asJsonObject
            val buttons = obj.get("buttons")?.takeIf { it.isJsonObject }?.asJsonObject
            StatePageLayout(
                page = page,
                title = StateTitle(
                    x = title?.floatOrNull("x")?.coerceIn(0f, 1f) ?: StateTitle().x,
                    y = title?.floatOrNull("y")?.coerceIn(0f, 1f) ?: StateTitle().y,
                    style = title?.stringOrNull("style")?.let { name -> StateTitleStyle.entries.firstOrNull { it.name == name } }
                        ?: StateTitle().style,
                ),
                pageCount = clampPageCount(obj.intOrNull("pageCount") ?: 1),
                buttons = StateButtons(
                    x = buttons?.floatOrNull("x")?.coerceIn(0f, 1f) ?: StateButtons().x,
                    y = buttons?.floatOrNull("y")?.coerceIn(0f, 1f) ?: StateButtons().y,
                    style = buttons?.stringOrNull("style")?.let { name -> StateButtonStyle.entries.firstOrNull { it.name == name } }
                        ?: StateButtons().style,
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
        if (layout.pageCount != 1) addProperty("pageCount", layout.pageCount)
        if (layout.buttons != StateButtons()) {
            add(
                "buttons",
                JsonObject().apply {
                    addProperty("x", layout.buttons.x)
                    addProperty("y", layout.buttons.y)
                    addProperty("style", layout.buttons.style.name)
                },
            )
        }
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

    /**
     * Centre ([x], [y]) (fractions of the page) put on the home grid of [columns] × [rows] cells
     * (T-86, Timothe's feedback of 2026-12-02): on the nearest cell centre or cell edge (half
     * cells, so that a wide name can still be centred), never closer to a side than half a cell.
     */
    fun snapToGrid(x: Float, y: Float, columns: Int, rows: Int): Pair<Float, Float> =
        snapAxis(x, columns) to snapAxis(y, rows)

    private fun snapAxis(value: Float, cells: Int): Float {
        if (cells <= 0) return value.coerceIn(0f, 1f)
        val steps = 2 * cells
        val snapped = kotlin.math.round(value.coerceIn(0f, 1f) * steps) / steps
        return snapped.coerceIn(1f / steps, 1f - 1f / steps)
    }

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
