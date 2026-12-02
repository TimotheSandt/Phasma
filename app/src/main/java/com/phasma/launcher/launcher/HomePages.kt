package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.SystemWidgetPlacement

/**
 * State of home page [page] when "Supprimer la page" checked it: the confirmation applies to
 * this state only (the page count and the apps on it), not to whatever page has that index later.
 */
data class PageSnapshot(val page: Int, val pageCount: Int, val appIds: Set<Long>)

/** What "Supprimer la page" must ask before deleting a home page ([HomePages.deleteCheck]). */
sealed interface PageDeleteCheck {
    /** Nothing on the page: deleted at once, no confirmation. */
    data class Empty(val snapshot: PageSnapshot) : PageDeleteCheck

    /**
     * The page holds [apps] apps: confirmation, with the choice "move them" (only offered when
     * [canMove], every app fits in the free cells of the other pages) or "remove them from home".
     */
    data class HasApps(val apps: Int, val canMove: Boolean, val snapshot: PageSnapshot) : PageDeleteCheck

    /** The page still holds widgets: refused, like a page count reduction (they are not moved). */
    data object RefusedWidgets : PageDeleteCheck

    /** Only one home page left ([HomeAppGrid.MIN_PAGES]): it cannot be deleted. */
    data object RefusedLastPage : PageDeleteCheck
}

/** Outcome of [HomePages.planDelete] / `HomeAppsRepository.deletePage`. */
sealed interface PageDeletePlan {
    /**
     * Apply: delete [removedIds] (apps removed from home), rewrite [rewritten] (apps relocated or
     * renumbered, same ids), then save [pageCount]. Widgets on page `old` go to `widgetPageMoves[old]`.
     */
    data class Apply(
        val pageCount: Int,
        val removedIds: List<Long>,
        val rewritten: List<HomeAppEntity>,
        val widgetPageMoves: Map<Int, Int>,
    ) : PageDeletePlan

    data object RefusedWidgets : PageDeletePlan
    data object RefusedLastPage : PageDeletePlan

    /** The pages changed since the confirmation was asked ([PageSnapshot]): nothing is deleted, ask again. */
    data object Stale : PageDeletePlan

    /** "Move" chosen but the [appsToMove] apps no longer fit in the [freeCells] free cells: nothing changes. */
    data class RefusedNoRoom(val appsToMove: Int, val freeCells: Int) : PageDeletePlan

    /**
     * Apps and widgets were saved but not the new count: the old count stays, so an empty page is
     * left at the end (nothing lost, nothing hidden). Deleting that empty page finishes it.
     */
    data class SaveFailed(val removed: Int) : PageDeletePlan
}

/**
 * Home pages in edit mode (R-26, Q-21): the "+" page, adding and deleting a page. Pure logic,
 * unit tested on the JVM (`HomePagesTest`). Deleting reuses the lossless reduction rule of
 * [HomeAppGrid.planPageCount]: the deleted page is renumbered last, then the count is reduced by one.
 */
object HomePages {

    /** Pages of the pager: the home pages, plus the "+" page in edit mode while a page can still be added. */
    fun pagerPageCount(pageCount: Int, editing: Boolean): Int =
        pageCount + if (canAddPage(pageCount, editing)) 1 else 0

    fun canAddPage(pageCount: Int, editing: Boolean): Boolean = editing && pageCount < HomeAppGrid.MAX_PAGES

    /**
     * Whether "Supprimer la page" is shown (T-84, Timothe's feedback of 2026-12-02): only when the
     * page can be deleted, i.e. it is not the only one and holds no widget ([deleteCheck] refuses
     * those).
     */
    fun showDeleteButton(pageCount: Int, pageHasWidgets: Boolean): Boolean =
        pageCount > HomeAppGrid.MIN_PAGES && !pageHasWidgets

    /** The same for a page of a Screen State (T-86): only an empty page, never its only one. */
    fun showStateDeleteButton(pageCount: Int, pageHasApps: Boolean, pageHasWidgets: Boolean): Boolean =
        pageCount > 1 && !pageHasApps && !pageHasWidgets

    /** True for the "+" page: right after the last home page, in edit mode only. */
    fun isAddPage(index: Int, pageCount: Int, editing: Boolean): Boolean =
        canAddPage(pageCount, editing) && index == pageCount

    /** Home page targeted by the edit actions (add a widget…) from pager page [index]: the "+" page targets the last home page. */
    fun targetPage(index: Int, pageCount: Int): Int = index.coerceIn(0, (pageCount - 1).coerceAtLeast(0))

    /** Index of page [page] once page [deleted] is gone; [deleted] itself becomes the last one ([pageCount] - 1). */
    fun renumber(page: Int, deleted: Int, pageCount: Int): Int = when {
        page < deleted -> page
        page > deleted -> page - 1
        else -> pageCount - 1
    }

    fun snapshot(apps: Collection<HomeAppEntity>, page: Int, pageCount: Int) =
        PageSnapshot(page, pageCount, apps.filter { it.page == page }.mapTo(HashSet()) { it.id })

    /** Confirmation needed to delete [page] (see [PageDeleteCheck]). */
    fun deleteCheck(
        apps: Collection<HomeAppEntity>,
        page: Int,
        pageCount: Int,
        pagesWithWidgets: Set<Int>,
        grid: GridSize,
        blocked: (Int) -> Collection<GridRect> = HomeAppGrid.NO_WIDGETS,
    ): PageDeleteCheck {
        if (pageCount <= HomeAppGrid.MIN_PAGES) return PageDeleteCheck.RefusedLastPage
        if (page in pagesWithWidgets) return PageDeleteCheck.RefusedWidgets
        val snapshot = snapshot(apps, page, pageCount)
        if (snapshot.appIds.isEmpty()) return PageDeleteCheck.Empty(snapshot)
        val canMove = planDelete(apps, page, pageCount, pagesWithWidgets, keepApps = true, grid = grid, blocked = blocked) is PageDeletePlan.Apply
        return PageDeleteCheck.HasApps(snapshot.appIds.size, canMove, snapshot)
    }

    /**
     * Deletion of home page [page] among [pageCount]. Pages after it move back by one (apps with
     * their cells and sizes, and widgets). Its apps go to the free areas of the other pages when
     * [keepApps] (lossless rule of [HomeAppGrid.planPageCount], from the last page backwards,
     * around the widgets given by [blocked] with the page indices after deletion, keeping each
     * app's size if possible, else as 1 × 1; refused if they do not fit),
     * otherwise they are removed from home (they stay in the drawer). Refused if the page holds
     * widgets or is the only one.
     */
    fun planDelete(
        apps: Collection<HomeAppEntity>,
        page: Int,
        pageCount: Int,
        pagesWithWidgets: Set<Int>,
        keepApps: Boolean,
        grid: GridSize,
        blocked: (Int) -> Collection<GridRect> = HomeAppGrid.NO_WIDGETS,
    ): PageDeletePlan {
        if (pageCount <= HomeAppGrid.MIN_PAGES || page !in 0 until pageCount) return PageDeletePlan.RefusedLastPage
        if (page in pagesWithWidgets) return PageDeletePlan.RefusedWidgets
        val newCount = pageCount - 1
        val renumbered = apps.map { it.copy(page = renumber(it.page, page, pageCount)) }
        val removedIds: List<Long>
        val finalApps: List<HomeAppEntity>
        if (keepApps) {
            when (val plan = HomeAppGrid.planPageCount(renumbered, newCount, emptySet(), grid, blocked)) {
                is PageCountPlan.Apply -> {
                    val moved = plan.moved.associateBy { it.id }
                    finalApps = renumbered.map { moved[it.id] ?: it }
                    removedIds = emptyList()
                }
                is PageCountPlan.RefusedNoRoom -> return PageDeletePlan.RefusedNoRoom(plan.appsToMove, plan.freeCells)
                // Widgets were checked above (none passed in); planPageCount never saves anything.
                is PageCountPlan.RefusedWidgets -> return PageDeletePlan.RefusedWidgets
                is PageCountPlan.SaveFailed -> error("planPageCount does not save")
            }
        } else {
            removedIds = apps.filter { it.page == page }.map { it.id }
            finalApps = renumbered.filter { it.id !in removedIds }
        }
        val original = apps.associateBy { it.id }
        val rewritten = finalApps.filter { original[it.id] != it }
        val widgetMoves = (page + 1 until pageCount).associateWith { it - 1 }
        return PageDeletePlan.Apply(newCount, removedIds, rewritten, widgetMoves)
    }

    /** New page id of a widget on [pageId] after [moves] (old index to new), or null when it does not move. */
    fun movedWidgetPageId(pageId: String, moves: Map<Int, Int>): String? =
        SystemWidgetPlacement.pageIndexOf(pageId)?.let { moves[it] }?.let(SystemWidgetPlacement::pageIdFor)
}
