package com.phasma.launcher.screenstates.ui

import com.phasma.launcher.screenstates.TransitionResult

/** User actions on Screen States (pages, menu): the message to show, if any. */
object ScreenStateActions {

    /** Runs [action] ("Suspendre"…, [label]); returns the message for a refusal, null otherwise. */
    suspend fun run(label: String, action: suspend () -> TransitionResult?): String? {
        val result = action()
        return if (result is TransitionResult.Rejected) "« $label » refusé (${result.reason})" else null
    }
}
