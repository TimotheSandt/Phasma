package com.phasma.launcher.widgets.sdk

/**
 * Host side of the SDK widget protocol, version 1 (docs/SDK_WIDGETS.md, to be validated: Q-11).
 *
 * The SDK APK exports a bound service with an intent-filter on [ACTION_BIND_WIDGET] whose
 * `onBind` returns a `Messenger` binder. The host sends [MSG_RENDER] with `replyTo` set; the SDK
 * answers on `replyTo` with [MSG_RENDER_RESULT] or [MSG_ERROR].
 */
object SdkWidgetContract {
    const val ACTION_BIND_WIDGET = "com.phasma.launcher.sdk.action.BIND_WIDGET"
    const val PROTOCOL_VERSION = 1

    // Host → SDK
    const val MSG_RENDER = 1

    // SDK → host
    const val MSG_RENDER_RESULT = 2
    const val MSG_ERROR = 3

    // Request keys (MSG_RENDER data Bundle)
    const val KEY_PROTOCOL_VERSION = "protocolVersion"
    const val KEY_WIDGET_ID = "widgetId"
    const val KEY_DEPTH_LAYER_INDEX = "depthLayerIndex"
    const val KEY_SCREEN_STATE_ID = "screenStateId"
    const val KEY_DARK_THEME = "darkTheme"
    const val KEY_WIDTH_DP = "widthDp"
    const val KEY_HEIGHT_DP = "heightDp"

    // Reply keys (MSG_RENDER_RESULT / MSG_ERROR data Bundle; KEY_WIDGET_ID is echoed)
    const val KEY_REMOTE_VIEWS = "remoteViews"
    const val KEY_FIELDS = "fields"
    const val KEY_ERROR_MESSAGE = "errorMessage"

    // Limits applied by the host to a reply's fields
    const val MAX_FIELDS = 32
    const val MAX_KEY_LENGTH = 64
    const val MAX_VALUE_LENGTH = 256
}

/** What the host asks an SDK widget to draw. */
data class SdkRenderRequest(
    val widgetId: String,
    val depthLayerIndex: Int = 0,
    val screenStateId: String? = null,
    val darkTheme: Boolean = true,
    val widthDp: Int = 0,
    val heightDp: Int = 0,
)

/** Pure rules applied to a reply's text fields before they reach the UI. */
object SdkReplyFields {
    /** Keeps at most [SdkWidgetContract.MAX_FIELDS] non-blank keys (sorted), truncates keys and values. */
    fun sanitize(raw: Map<String, String?>): Map<String, String> =
        raw.entries
            .filter { it.key.isNotBlank() }
            .sortedBy { it.key }
            .take(SdkWidgetContract.MAX_FIELDS)
            .associate {
                it.key.take(SdkWidgetContract.MAX_KEY_LENGTH) to
                    (it.value ?: "").take(SdkWidgetContract.MAX_VALUE_LENGTH)
            }
}
