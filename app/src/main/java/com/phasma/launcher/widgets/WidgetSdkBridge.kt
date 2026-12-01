package com.phasma.launcher.widgets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import android.widget.RemoteViews
import androidx.core.os.BundleCompat
import androidx.core.os.bundleOf
import com.phasma.launcher.widgets.sdk.SdkAction
import com.phasma.launcher.widgets.sdk.SdkAllowlistRepository
import com.phasma.launcher.widgets.sdk.SdkBindingMachine
import com.phasma.launcher.widgets.sdk.SdkConnectionState
import com.phasma.launcher.widgets.sdk.SdkEvent
import com.phasma.launcher.widgets.sdk.SdkPackageInspector
import com.phasma.launcher.widgets.sdk.SdkRenderRequest
import com.phasma.launcher.widgets.sdk.SdkReplyFields
import com.phasma.launcher.widgets.sdk.SdkServiceRef
import com.phasma.launcher.widgets.sdk.SdkSignaturePolicy
import com.phasma.launcher.widgets.sdk.SdkWidgetContract
import com.phasma.launcher.widgets.sdk.SignatureDecision
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Last reply of an SDK widget instance (protocol v1, docs/SDK_WIDGETS.md). */
data class SdkRenderResult(
    val widgetId: String,
    val remoteViews: RemoteViews? = null,
    val fields: Map<String, String> = emptyMap(),
    val error: String? = null,
)

/**
 * Bridge for SDK widgets (external APKs, T-39).
 *
 * Before every bind (first one and each reconnection) the package must be installed and signed by
 * a key of [SdkAllowlistRepository] ([SdkSignaturePolicy]). The service is bound with an explicit
 * intent (package + [SdkWidgetContract.ACTION_BIND_WIDGET]) and spoken to through a `Messenger`.
 * Replies are only accepted from the uid of the verified package.
 *
 * State changes run on the main thread (binder callbacks arrive there too); PackageManager and
 * DataStore reads run on IO. The transitions live in the pure [SdkBindingMachine].
 */
@Singleton
class WidgetSdkBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val inspector: SdkPackageInspector,
    private val allowlist: SdkAllowlistRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val bindings = ConcurrentHashMap<String, Binding>()

    /** Connection state of [packageName] (Disconnected until [connect] is called). */
    fun state(packageName: String): StateFlow<SdkConnectionState> = binding(packageName).state

    /** Last reply per widget id for [packageName]. */
    fun renders(packageName: String): StateFlow<Map<String, SdkRenderResult>> =
        binding(packageName).renders

    /** Verifies the signature, then binds. No-op while already connecting or connected. */
    fun connect(packageName: String): StateFlow<SdkConnectionState> {
        val b = binding(packageName)
        scope.launch { b.dispatch(SdkEvent.ConnectRequested) }
        return b.state
    }

    fun disconnect(packageName: String) {
        val b = bindings[packageName] ?: return
        scope.launch { b.dispatch(SdkEvent.DisconnectRequested) }
    }

    /** Sends a render request; false when not connected or the SDK process is gone. */
    fun requestRender(packageName: String, request: SdkRenderRequest): Boolean {
        val b = bindings[packageName] ?: return false
        val target = b.service ?: return false
        val msg = Message.obtain(null, SdkWidgetContract.MSG_RENDER).apply {
            replyTo = b.replyMessenger
            data = bundleOf(
                SdkWidgetContract.KEY_PROTOCOL_VERSION to SdkWidgetContract.PROTOCOL_VERSION,
                SdkWidgetContract.KEY_WIDGET_ID to request.widgetId,
                SdkWidgetContract.KEY_DEPTH_LAYER_INDEX to request.depthLayerIndex,
                SdkWidgetContract.KEY_SCREEN_STATE_ID to request.screenStateId,
                SdkWidgetContract.KEY_DARK_THEME to request.darkTheme,
                SdkWidgetContract.KEY_WIDTH_DP to request.widthDp,
                SdkWidgetContract.KEY_HEIGHT_DP to request.heightDp,
            )
        }
        return try {
            target.send(msg)
            true
        } catch (e: RemoteException) {
            Log.w(TAG, "Render request to $packageName failed", e)
            false
        }
    }

    private fun binding(packageName: String): Binding =
        bindings.computeIfAbsent(packageName) { Binding(it) }

    private inner class Binding(val packageName: String) {
        private val machine = SdkBindingMachine()
        private val _state = MutableStateFlow<SdkConnectionState>(SdkConnectionState.Disconnected)
        val state: StateFlow<SdkConnectionState> = _state.asStateFlow()
        private val _renders = MutableStateFlow<Map<String, SdkRenderResult>>(emptyMap())
        val renders: StateFlow<Map<String, SdkRenderResult>> = _renders.asStateFlow()

        @Volatile var service: Messenger? = null
            private set
        @Volatile private var expectedUid: Int = -1
        private var connection: ServiceConnection? = null
        private var checkJob: Job? = null
        private var retryJob: Job? = null

        val replyMessenger = Messenger(Handler(Looper.getMainLooper(), ::onReply))

        /** Main thread only. */
        fun dispatch(event: SdkEvent) {
            val actions = machine.on(event)
            _state.value = machine.state
            actions.forEach(::perform)
        }

        private fun perform(action: SdkAction) {
            when (action) {
                SdkAction.CheckAndResolve -> checkJob = scope.launch { check() }
                is SdkAction.Bind -> bind(action.service)
                SdkAction.Unbind -> unbind()
                is SdkAction.ScheduleRetry -> retryJob = scope.launch {
                    delay(action.delayMs)
                    dispatch(SdkEvent.RetryDue)
                }
                SdkAction.CancelRetry -> {
                    retryJob?.cancel()
                    checkJob?.cancel()
                }
            }
        }

        private suspend fun check() {
            val event = withContext(Dispatchers.IO) {
                val signers = inspector.readSigners(packageName)
                val decision = SdkSignaturePolicy.decide(signers, allowlist.current())
                if (decision is SignatureDecision.Allowed && signers != null) {
                    expectedUid = signers.uid
                    if (decision.viaRotation) Log.i(TAG, "$packageName allowed through key rotation")
                    SdkEvent.Checked(decision, inspector.resolveService(packageName))
                } else {
                    SdkEvent.Checked(decision, null)
                }
            }
            val decision = event.decision
            if (decision is SignatureDecision.Refused) {
                Log.w(TAG, "$packageName refused: ${decision.reason}")
            }
            dispatch(event)
        }

        private fun bind(ref: SdkServiceRef) {
            val conn = newConnection()
            connection = conn
            val intent = Intent(SdkWidgetContract.ACTION_BIND_WIDGET)
                .setComponent(ComponentName(ref.packageName, ref.className))
            val accepted = try {
                context.bindService(intent, conn, Context.BIND_AUTO_CREATE)
            } catch (e: SecurityException) {
                Log.w(TAG, "bindService refused for $packageName", e)
                false
            }
            dispatch(SdkEvent.BindReturned(accepted))
        }

        private fun unbind() {
            val conn = connection ?: return
            connection = null
            service = null
            try {
                context.unbindService(conn)
            } catch (_: IllegalArgumentException) {
                // Not registered (bindService threw): nothing to release.
            }
        }

        private fun newConnection() = object : ServiceConnection {
            private fun isCurrent() = connection === this

            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (!isCurrent() || binder == null) return
                service = Messenger(binder)
                dispatch(SdkEvent.ServiceConnected(SystemClock.elapsedRealtime()))
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!isCurrent()) return
                service = null
                dispatch(SdkEvent.ServiceDisconnected)
            }

            override fun onBindingDied(name: ComponentName?) {
                if (!isCurrent()) return
                service = null
                dispatch(SdkEvent.BindingDied(SystemClock.elapsedRealtime()))
            }

            override fun onNullBinding(name: ComponentName?) {
                if (!isCurrent()) return
                dispatch(SdkEvent.NullBinding)
            }
        }

        private fun onReply(msg: Message): Boolean {
            if (msg.sendingUid != expectedUid) {
                Log.w(TAG, "Ignored reply from uid ${msg.sendingUid} (expected $packageName)")
                return true
            }
            val data = msg.peekData() ?: return true
            val result = try {
                parse(msg.what, data)
            } catch (e: RuntimeException) {
                // Malformed parcel (BadParcelableException…): never crash the launcher.
                Log.w(TAG, "Malformed reply from $packageName", e)
                null
            } ?: return true
            _renders.update { it + (result.widgetId to result) }
            return true
        }

        private fun parse(what: Int, data: Bundle): SdkRenderResult? {
            data.classLoader = RemoteViews::class.java.classLoader
            val widgetId = data.getString(SdkWidgetContract.KEY_WIDGET_ID) ?: return null
            return when (what) {
                SdkWidgetContract.MSG_RENDER_RESULT -> {
                    val fields = data.getBundle(SdkWidgetContract.KEY_FIELDS)?.let { b ->
                        b.keySet().associateWith { key -> b.getString(key) }
                    }.orEmpty()
                    SdkRenderResult(
                        widgetId = widgetId,
                        remoteViews = BundleCompat.getParcelable(
                            data, SdkWidgetContract.KEY_REMOTE_VIEWS, RemoteViews::class.java,
                        ),
                        fields = SdkReplyFields.sanitize(fields),
                    )
                }
                SdkWidgetContract.MSG_ERROR -> SdkRenderResult(
                    widgetId = widgetId,
                    error = (data.getString(SdkWidgetContract.KEY_ERROR_MESSAGE) ?: "Unknown error")
                        .take(SdkWidgetContract.MAX_VALUE_LENGTH),
                )
                else -> null
            }
        }
    }

    private companion object {
        const val TAG = "WidgetSdkBridge"
    }
}
