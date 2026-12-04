package com.phasma.launcher.widgets.official

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.widgets.OfficialCategory
import com.phasma.launcher.widgets.OfficialWidgetKind
import kotlinx.coroutines.delay

/**
 * Categories the active Screen State is about (its widgets, its calendar trigger): a widget stack
 * puts those first (T-113, AC2). Given by the launcher; empty without an active state.
 */
val LocalStackFocus = compositionLocalOf<Set<OfficialCategory>> { emptySet() }

/**
 * Rules of the widget stack (T-113, choice AC2 of Q-52): one card that scrolls through several
 * official widgets, each with its own settings. Pure, tested on the JVM.
 */
object WidgetStack {

    /** Widgets a stack may hold, and whether a new stack shows them (weather, F1 and agenda: AC2). */
    val CANDIDATES: List<Pair<OfficialWidgetKind, Boolean>> = listOf(
        OfficialWidgetKind.WEATHER to true,
        OfficialWidgetKind.F1_NEXT to true,
        OfficialWidgetKind.AGENDA to true,
        OfficialWidgetKind.NEXT_EVENT to false,
        OfficialWidgetKind.STEPS to false,
        OfficialWidgetKind.GITHUB_INBOX to false,
        OfficialWidgetKind.BATTERY to false,
    )

    const val DEFAULT_ROTATE_SECONDS = 8L
    private val ROTATIONS = setOf(0L, 8L, 15L)

    /** Settings key of the switch of [kind]. */
    fun keyOf(kind: OfficialWidgetKind): String = "stack.${kind.id}"

    /** Widgets shown by a stack with [values], in the order of [CANDIDATES]. */
    fun children(values: Map<String, String>): List<OfficialWidgetKind> = CANDIDATES.mapNotNull { (kind, default) ->
        kind.takeIf { values[keyOf(kind)]?.let { it == "true" } ?: default }
    }

    /** [children] with those of the [focus] categories first, the rest in their order. */
    fun order(children: List<OfficialWidgetKind>, focus: Set<OfficialCategory>): List<OfficialWidgetKind> =
        children.sortedBy { if (it.category in focus) 0 else 1 }

    /** Delay between two widgets, in milliseconds; 0: only by hand. */
    fun rotationMillis(values: Map<String, String>): Long =
        (values[OfficialSettingsSpec.ROTATE]?.toLongOrNull()?.takeIf { it in ROTATIONS } ?: DEFAULT_ROTATE_SECONDS) * 1_000

    /** Settings id of the [kind] widget inside the stack [stackId]: each child keeps its own settings. */
    fun childId(stackId: String, kind: OfficialWidgetKind): String = "$stackId~${kind.id}"
}

/**
 * A stack of widgets (T-113, AC2): a vertical pager of [WidgetStack.children], ordered by
 * [LocalStackFocus], turning by itself every few seconds unless a finger holds it or the home is
 * not in front. Each child is
 * drawn by [OfficialWidgetContent] with its own settings and gear; the stack's gear sits bottom right.
 */
@Composable
internal fun StackWidget(widgetId: String, settings: Map<String, String>, fast: Boolean, openSettings: () -> Unit, modifier: Modifier) {
    val focus = LocalStackFocus.current
    val children = remember(settings, focus) { WidgetStack.order(WidgetStack.children(settings), focus) }
    if (children.isEmpty()) {
        OfficialCard(modifier, onClick = openSettings, clickLabel = "Choisir les widgets de la pile") {
            WidgetMessage("Pile vide : touchez pour choisir ses widgets")
        }
        return
    }
    val rotate = WidgetStack.rotationMillis(settings)
    // A new order (another state) starts again from its first widget.
    key(children) {
        val pager = rememberPagerState { children.size }
        val dragged by pager.interactionSource.collectIsDraggedAsState()
        // Paused while the home is not in front (review #120): no turning pages nobody sees.
        var resumed by remember { mutableStateOf(true) }
        LifecycleResumeEffect(Unit) {
            resumed = true
            onPauseOrDispose { resumed = false }
        }
        LaunchedEffect(pager, rotate, dragged, resumed) {
            if (rotate <= 0L || dragged || !resumed || children.size < 2) return@LaunchedEffect
            while (true) {
                delay(rotate)
                pager.animateScrollToPage((pager.currentPage + 1) % children.size)
            }
        }
        val ink = LocalLauncherTheme.current.cardContent
        Box(
            modifier
                .fillMaxSize()
                .semantics { stateDescription = "${children[pager.currentPage].label}, ${pager.currentPage + 1} sur ${children.size}" },
        ) {
            VerticalPager(pager, Modifier.fillMaxSize(), key = { children[it].id }) { page ->
                val kind = children[page]
                OfficialWidgetContent(kind, WidgetStack.childId(widgetId, kind), fast, Modifier.fillMaxSize())
            }
            if (children.size > 1) {
                Column(
                    Modifier.align(Alignment.CenterEnd).padding(end = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    children.indices.forEach { i ->
                        val current = i == pager.currentPage
                        Box(Modifier.size(if (current) 5.dp else 4.dp).background(ink.copy(alpha = if (current) 0.9f else 0.35f), CircleShape))
                    }
                }
            }
            IconButton(onClick = openSettings, modifier = Modifier.align(Alignment.BottomEnd).size(40.dp)) {
                Icon(Icons.Filled.Settings, contentDescription = "Réglages de la pile", tint = ink.copy(alpha = 0.45f), modifier = Modifier.size(14.dp))
            }
        }
    }
}
