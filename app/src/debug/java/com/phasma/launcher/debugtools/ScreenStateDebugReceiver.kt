package com.phasma.launcher.debugtools

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.phasma.launcher.screenstates.DeactivationReason
import com.phasma.launcher.screenstates.EngineCommand
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.ScreenStateRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Debug build only: drives the Screen State engine from adb until the editor exists (R-24).
 *
 * ```
 * C=com.phasma.launcher.debug/com.phasma.launcher.debugtools.ScreenStateDebugReceiver
 * adb shell am broadcast -n $C --es cmd create --es id test --es name "Test" [--es widgets w1,w2] [--el accent 4294924066]   # accent = 0xFFFF5722 in decimal
 * adb shell am broadcast -n $C --es cmd activate --es id test
 * adb shell am broadcast -n $C --es cmd suspend
 * adb shell am broadcast -n $C --es cmd event --es id test --ez active false   # then true: badge
 * adb shell am broadcast -n $C --es cmd quit
 * adb shell am broadcast -n $C --es cmd dismiss --es id test               # closes its left page
 * adb shell am broadcast -n $C --es cmd delete --es id test                # quit / dismiss it first
 * ```
 * Created states have a manual trigger, so the evaluator never changes them. Results go to
 * `adb logcat -s ScreenStateDebug`.
 */
class ScreenStateDebugReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun manager(): ScreenStateManager
        fun repository(): ScreenStateRepository
    }

    override fun onReceive(context: Context, intent: Intent) {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        val pending = goAsync()
        scope.launch {
            try {
                Log.i(TAG, run(deps, intent))
            } catch (e: Exception) {
                Log.e(TAG, "Command failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun run(deps: Deps, intent: Intent): String {
        val id = intent.getStringExtra("id").orEmpty()
        val manager = deps.manager()
        return when (val cmd = intent.getStringExtra("cmd")) {
            "create" -> {
                require(id.isNotBlank()) { "id is required" }
                val state = ScreenState(
                    id = id,
                    name = intent.getStringExtra("name") ?: id,
                    accentColor = intent.getLongExtra("accent", ScreenState("", "").accentColor),
                    widgetIds = intent.getStringExtra("widgets")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                )
                deps.repository().save(state)
                "created $state"
            }
            "activate" -> "activate $id: ${manager.activate(id)}"
            "suspend" -> "suspend: ${manager.suspendActive()}"
            "quit" -> "quit: ${manager.deactivate(DeactivationReason.MANUAL)}"
            "event" -> {
                val active = intent.getBooleanExtra("active", true)
                "event $id=$active: ${manager.command(EngineCommand.SetEventStillActive(id, active))}"
            }
            "dismiss" -> "dismiss $id: ${manager.dismissSuspended(id)}"
            "delete" -> {
                deps.repository().delete(id)
                "deleted $id"
            }
            else -> "unknown cmd: $cmd"
        }
    }

    private companion object {
        const val TAG = "ScreenStateDebug"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
