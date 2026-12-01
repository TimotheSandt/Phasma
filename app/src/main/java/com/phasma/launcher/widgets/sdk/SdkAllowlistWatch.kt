package com.phasma.launcher.widgets.sdk

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlin.coroutines.cancellation.CancellationException

/**
 * Signals on which every open SDK channel must be verified again: each change of the allowlist,
 * and each read error. An error never ends the watch: it signals (the re-check reads the allowlist
 * itself and fails closed with [RefusalReason.CHECK_FAILED] if it is still unreadable), then the
 * allowlist is read again after [retryDelayMs].
 */
fun Flow<Set<String>>.recheckSignals(
    retryDelayMs: Long = 5_000,
    onError: (Throwable) -> Unit = {},
): Flow<Unit> = distinctUntilChanged()
    .map { }
    .retryWhen { cause, _ ->
        if (cause is CancellationException) return@retryWhen false
        onError(cause)
        emit(Unit)
        delay(retryDelayMs)
        true
    }
