package com.phasma.launcher.screenstates.ui

import com.phasma.launcher.screenstates.ScreenState

/** Entries of the menu of the active state (T-47), opened by "Menu de l'état" on its page (Q-21). */
enum class ScreenStateMenuAction(val label: String) {
    /** "Désactiver temporairement": the state goes to the left stack. */
    SUSPEND("Suspendre"),

    /** "Désactiver définitivement". */
    QUIT("Quitter"),

    /** Scrolls back to axis index 0 (the page of the active state). */
    GO_HOME("Aller à l'accueil"),
}

/** Pure rule of the bottom-zone menu (T-47). */
object ScreenStateMenu {
    /** No entry (the menu does not open) without an active state; otherwise every entry, in order. */
    fun actionsFor(active: ScreenState?): List<ScreenStateMenuAction> =
        if (active == null) emptyList() else ScreenStateMenuAction.entries

    /**
     * Entries shown while the menu was opened by a gesture on the state [openFor] (null = closed)
     * and [active] is the current active state.
     */
    fun visibleActions(openFor: String?, active: ScreenState?): List<ScreenStateMenuAction> =
        if (openFor != null && active?.id == openFor) actionsFor(active) else emptyList()
}
