package com.phasma.launcher.screenstates

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scroll of the pager to [axisIndex], to convert with the axis whose left stack is [suspendedIds]
 * (the stack after the transition that asked for it, which the UI may not show yet).
 */
data class ScrollRequest(val axisIndex: Int, val suspendedIds: List<String>)

/**
 * Unified horizontal navigation axis (T-43), on top of [ScreenStateManager].
 *
 * ```
 * [SS_Bourse] <- [SS_F1] <- [Home] -> [Page 2] -> [Page 3] (-> [+] in edit mode)
 *   index -2     index -1   index 0    index 1     index 2
 * ```
 * The left stack is the manager's `engineState.suspended` (the only writer of `suspended_states`);
 * the pager mapping is [NavigationAxis]. This class adds what the UI needs on top: the scroll
 * requests after a transition, the page on screen and the badges of the left pages (T-48).
 */
@Singleton
class NavigationEngine @Inject constructor(
    private val manager: ScreenStateManager,
    private val repository: ScreenStateRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val lock = Any()
    private var lastStack: List<SuspendedScreenState>? = null
    private var visibleStateId: String? = null

    /** Left stack, oldest first (the last one is index -1). */
    val suspendedPages: StateFlow<List<SuspendedScreenState>> get() = _suspendedPages
    private val _suspendedPages = MutableStateFlow(manager.engineState.value.suspended)

    private val _badges = MutableStateFlow<Set<String>>(emptySet())

    /** Suspended states whose event resumed and whose page has not been shown since (T-48). */
    val badges: StateFlow<Set<String>> = _badges.asStateFlow()

    private val _badgeRaised = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** One event per badge that appears: the UI vibrates once (EFFECT_CLICK). */
    val badgeRaised: SharedFlow<String> = _badgeRaised.asSharedFlow()

    private val _scrollRequests = MutableSharedFlow<ScrollRequest>(extraBufferCapacity = 1)

    /** Where the pager should scroll to (animated), e.g. home after a suspension. */
    val scrollRequests: SharedFlow<ScrollRequest> = _scrollRequests.asSharedFlow()

    private val _currentPageIndex = MutableStateFlow(NavigationAxis.HOME)

    /** Axis index of the page on screen, as reported by the UI. */
    val currentPageIndex: StateFlow<Int> = _currentPageIndex.asStateFlow()

    /** Follows the engine (loads the persisted stack first). Idempotent, returns immediately. */
    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            manager.initialize()
            val restored = restoreBadges()
            launch { persistBadges(restored) }
            manager.engineState.collect(::onEngineState)
        }
    }

    /** Badges not seen before the last restart (`suspended_states.badgePending`, schema v5). */
    private suspend fun restoreBadges(): Set<String> {
        val pending = try {
            repository.loadPendingBadges()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Pending badges not read", e)
            emptySet()
        }
        synchronized(lock) { _badges.value = _badges.value + pending }
        return pending
    }

    /** Writes each badge change to Room, so an unseen badge survives a restart. */
    private suspend fun persistBadges(initial: Set<String>) {
        var saved = initial
        badges.collect { now ->
            try {
                (now - saved).forEach { repository.setBadgePending(it, true) }
                (saved - now).forEach { repository.setBadgePending(it, false) }
                saved = now
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Kept in memory; written again with the next change.
                Log.w(TAG, "Badge not saved", e)
            }
        }
    }

    /** One new engine state: left stack and badges. Called by [start]; public for tests. */
    fun onEngineState(state: EngineState) {
        val raised = synchronized(lock) {
            val update = SuspendedBadges.update(lastStack, state.suspended, _badges.value, visibleStateId)
            lastStack = state.suspended
            _badges.value = update.badges
            _suspendedPages.value = state.suspended
            update.raised
        }
        raised.forEach { _badgeRaised.tryEmit(it) }
    }

    /**
     * The pager settled on [axisIndex]; [stateId] is the suspended state shown there, if any.
     * Showing a left page removes its badge.
     */
    fun onPageShown(axisIndex: Int, stateId: String?) = synchronized(lock) {
        _currentPageIndex.value = axisIndex
        visibleStateId = stateId
        if (stateId != null) _badges.value = SuspendedBadges.seen(_badges.value, stateId)
    }

    /** "Suspendre" the active state: its page goes to index -1, the user stays on home. */
    suspend fun suspendActive(): TransitionResult = manager.suspendActive().alsoGoHome()

    /** "Quitter" the active state (deactivate permanently). */
    suspend fun quitActive(): TransitionResult = manager.deactivate(DeactivationReason.MANUAL).alsoGoHome()

    /** "Réactiver" from a left page: the state becomes active on home, its left page disappears. */
    suspend fun reactivate(stateId: String): TransitionResult = manager.resume(stateId).alsoGoHome()

    /** "Fermer" a left page (deactivate permanently). */
    suspend fun dismiss(stateId: String): TransitionResult = manager.dismissSuspended(stateId)

    /** Scrolls to home (axis index 0). */
    /** "Changer d'état" on the name page (T-81): [stateId] becomes the active state (the current one is replaced). */
    suspend fun activate(stateId: String): TransitionResult = manager.activate(stateId).alsoGoHome()

    fun goHome() = scrollTo(NavigationAxis.HOME)

    /** Asks the pager to scroll to [axisIndex] (animated), on the current left stack. */
    fun scrollTo(axisIndex: Int) {
        _scrollRequests.tryEmit(ScrollRequest(axisIndex, _suspendedPages.value.map { it.stateId }))
    }

    /**
     * After an applied transition: the new stack is taken first (without waiting for [start]'s
     * collector), so the home request carries the stack it must be converted with.
     */
    private fun TransitionResult.alsoGoHome(): TransitionResult = also {
        if (it is TransitionResult.Applied) {
            onEngineState(manager.engineState.value)
            goHome()
        }
    }

    /**
     * Replace right-side pages with a new Default State's pages.
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun applyDefaultState(stateId: String) {
        // TODO: Load page definitions from DefaultStateRepository
        //  (right pages of a Default State: Default States lot, docs/GAPS.md)
    }

    private companion object {
        const val TAG = "Navigation"
    }
}
