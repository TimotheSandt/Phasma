package com.phasma.launcher.screenstates

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Continuously evaluates trigger conditions for Screen States.
 *
 * Trigger types:
 *  - API condition: field reaches a threshold (eq, gt, lt, contains)
 *  - Calendar schedule: time window activation/deactivation
 *  - Combined: schedule opens a window, API confirms activation
 *  - Manual: user-initiated (no evaluation needed)
 *
 * Also monitors suspended states in the left-page stack:
 *  - If a suspended state's condition becomes true again,
 *    sets eventStillActive = true and triggers the animated badge.
 *  - If a suspended state's event ends naturally,
 *    triggers autoDeactivateSuspended().
 */
@Singleton
class ScreenStateTriggerEvaluator @Inject constructor(
    private val screenStateManager: ScreenStateManager,
    private val navigationEngine: NavigationEngine,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Start the evaluation loop.
     */
    fun startEvaluating() {
        scope.launch {
            while (true) {
                evaluateAllTriggers()
                delay(5000) // Check every 5 seconds
            }
        }
    }

    private suspend fun evaluateAllTriggers() {
        // TODO: For each configured Screen State:
        //  1. Check if its trigger condition is met
        //  2. If met and not already active → activate
        //  3. If no longer met and active → deactivate (CONDITION_LOST)
        //
        // For suspended states:
        //  1. Check if the event resumed
        //  2. If resumed → update eventStillActive, trigger badge + haptic
        //  3. If event ended → autoDeactivateSuspended()
    }

    /**
     * Evaluate a single trigger condition.
     */
    fun evaluateCondition(
        operator: String,
        actualValue: String,
        expectedValue: String
    ): Boolean = when (operator) {
        "eq" -> actualValue == expectedValue
        "gt" -> (actualValue.toDoubleOrNull() ?: 0.0) > (expectedValue.toDoubleOrNull() ?: 0.0)
        "lt" -> (actualValue.toDoubleOrNull() ?: 0.0) < (expectedValue.toDoubleOrNull() ?: 0.0)
        "contains" -> actualValue.contains(expectedValue, ignoreCase = true)
        else -> false
    }
}
