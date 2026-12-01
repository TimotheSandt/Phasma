package com.phasma.launcher.screenstates.ui

import com.phasma.launcher.screenstates.TransitionResult
import kotlinx.coroutines.CancellationException

/** User actions on Screen States (pages, menu): the message to show, if any. */
object ScreenStateActions {

    /**
     * Runs [action] ("Suspendre"…, [label]); returns the message for a refusal or a failure (e.g. the
     * left stack could not be saved), null otherwise. Never throws, except cancellation.
     */
    suspend fun run(label: String, action: suspend () -> TransitionResult?): String? {
        val result = try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return "« $label » a échoué (${e.message ?: e.javaClass.simpleName})"
        }
        return if (result is TransitionResult.Rejected) "« $label » refusé (${result.reason})" else null
    }
}
