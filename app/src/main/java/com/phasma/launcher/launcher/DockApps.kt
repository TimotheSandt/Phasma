package com.phasma.launcher.launcher

/** Outcome of [DockApps.add]. */
sealed interface DockAdd {
    data class Added(val dock: List<ComponentKey>) : DockAdd
    data object AlreadyIn : DockAdd
    data object Full : DockAdd
}

/**
 * Apps of the dock (T-05, Q-23): an ordered list of launcher activities, the same on every page,
 * at most [MAX] apps. Pure logic, unit tested; stored by [DockSettings].
 */
object DockApps {

    /** At most 5 apps (Q-23): 5 icons of 52 dp keep a comfortable gap on a 360 dp wide phone. */
    const val MAX = 5

    /**
     * Dock before the user ever changed it: the first [MAX] apps of the drawer (sorted by label),
     * which is what the dock showed up to v0.4. Saved once, on the first launch after the update.
     */
    fun initial(sortedApps: List<ComponentKey>): List<ComponentKey> = sortedApps.distinct().take(MAX)

    fun add(dock: List<ComponentKey>, app: ComponentKey): DockAdd = when {
        app in dock -> DockAdd.AlreadyIn
        dock.size >= MAX -> DockAdd.Full
        else -> DockAdd.Added(dock + app)
    }

    fun remove(dock: List<ComponentKey>, app: ComponentKey): List<ComponentKey> = dock - app

    /**
     * [app] dropped into the dock at index [toVisibleIndex] of [visible], the apps shown (T-78):
     * it goes just before the shown app at that index (after the last one when the index is past
     * the end), the saved order of hidden apps being kept.
     */
    fun insertVisible(
        saved: List<ComponentKey>,
        visible: List<ComponentKey>,
        app: ComponentKey,
        toVisibleIndex: Int,
    ): DockAdd {
        if (app in saved) return DockAdd.AlreadyIn
        if (saved.size >= MAX) return DockAdd.Full
        val before = visible.getOrNull(toVisibleIndex.coerceAtLeast(0))
        val at = before?.let { saved.indexOf(it) }?.takeIf { it >= 0 }
            ?: visible.lastOrNull()?.let { last -> saved.indexOf(last).takeIf { it >= 0 }?.plus(1) }
            ?: saved.size
        return DockAdd.Added(saved.toMutableList().apply { add(at, app) })
    }

    /** [app] moved to [toIndex] (clamped to the dock); unchanged if [app] is not in it. */
    fun move(dock: List<ComponentKey>, app: ComponentKey, toIndex: Int): List<ComponentKey> {
        val from = dock.indexOf(app)
        if (from < 0) return dock
        val rest = dock.toMutableList().apply { removeAt(from) }
        rest.add(toIndex.coerceIn(0, rest.size), app)
        return rest
    }

    /**
     * Moves [app] to index [toVisibleIndex] of [visible], the apps actually shown (saved apps that
     * are disabled are hidden): the saved order of hidden apps is kept.
     */
    fun moveVisible(
        saved: List<ComponentKey>,
        visible: List<ComponentKey>,
        app: ComponentKey,
        toVisibleIndex: Int,
    ): List<ComponentKey> {
        val from = visible.indexOf(app)
        if (from < 0 || app !in saved || visible.isEmpty()) return saved
        val to = toVisibleIndex.coerceIn(0, visible.lastIndex)
        if (to == from) return saved
        // The shown app that [app] takes the place of: [app] goes just after it (moving right)
        // or just before it (moving left), wherever hidden apps sit in between.
        val target = visible[to]
        val rest = saved - app
        val at = rest.indexOf(target).takeIf { it >= 0 } ?: return saved
        return rest.toMutableList().apply { add(if (to > from) at + 1 else at, app) }
    }

    /**
     * Drops the apps that are no longer launchable and whose activity no longer exists (same rule
     * as the home pages, T-69: a disabled activity keeps its place). An empty [launchable] list
     * means the query failed: nothing is removed.
     */
    fun prune(
        dock: List<ComponentKey>,
        launchable: Set<ComponentKey>,
        componentExists: (ComponentKey) -> Boolean,
    ): List<ComponentKey> =
        if (launchable.isEmpty()) dock else dock.filter { it in launchable || componentExists(it) }

    /** Stored form: one `ComponentName.flattenToString()` ("package/class") per line, in order. */
    fun encode(dock: List<ComponentKey>): String =
        dock.joinToString("\n") { if (it.className.isEmpty()) it.packageName else "${it.packageName}/${it.className}" }

    fun decode(stored: String): List<ComponentKey> = parseKeys(stored).take(MAX).toList()

    /** Apps of [stored] (one per line, as [encode] writes them), in order, without duplicates; no limit. */
    internal fun parseKeys(stored: String): Sequence<ComponentKey> = stored.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { line ->
            val slash = line.indexOf('/')
            if (slash < 0) {
                ComponentKey(line, "")
            } else {
                val pkg = line.substring(0, slash)
                val cls = line.substring(slash + 1)
                // flattenToShortString form ("pkg/.Main"): expand like ComponentName.unflattenFromString.
                ComponentKey(pkg, if (cls.startsWith(".")) pkg + cls else cls)
            }
        }
        .distinct()
}

/**
 * Horizontal layout of the dock (T-05): items of equal width spread with equal gaps (before,
 * between and after them), so the row stays centred whatever the number of apps.
 */
object DockLayout {

    /** Left edge of each of [count] items of [itemWidth] in a row of [width] (same unit, e.g. px). */
    fun positions(count: Int, width: Float, itemWidth: Float): List<Float> {
        if (count <= 0) return emptyList()
        val gap = ((width - count * itemWidth) / (count + 1)).coerceAtLeast(0f)
        // Too narrow for the gaps: items are packed and centred.
        val start = if (gap > 0f) gap else (width - count * itemWidth) / 2f
        return List(count) { i -> start + i * (itemWidth + gap) }
    }

    /**
     * Index where an item dragged by [dragX] (physical offset, positive = to the right of the
     * screen) from slot [from] lands: the slot whose centre is nearest to the item's centre.
     * [positions] are in reading order; with [rtl] they are mirrored on screen (`placeRelative`).
     */
    fun dropIndex(from: Int, dragX: Float, positions: List<Float>, itemWidth: Float, rtl: Boolean = false): Int {
        if (positions.isEmpty()) return 0
        val readingDrag = if (rtl) -dragX else dragX
        val centre = positions[from.coerceIn(positions.indices)] + itemWidth / 2f + readingDrag
        return positions.indices.minBy { kotlin.math.abs(positions[it] + itemWidth / 2f - centre) }
    }

    /**
     * Destination indices of the item at [index] among [count] for the "move left" and "move
     * right" commands (menu and TalkBack), or null at the edge. Left and right are on screen: with
     * [rtl] the row is mirrored, so moving left goes towards the end of the list.
     */
    fun sideTargets(index: Int, count: Int, rtl: Boolean): SideTargets {
        val before = (index - 1).takeIf { index > 0 }
        val after = (index + 1).takeIf { index < count - 1 }
        return if (rtl) SideTargets(left = after, right = before) else SideTargets(left = before, right = after)
    }

    /** See [sideTargets]. */
    data class SideTargets(val left: Int?, val right: Int?)
}
