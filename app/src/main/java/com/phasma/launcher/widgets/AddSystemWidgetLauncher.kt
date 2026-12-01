package com.phasma.launcher.widgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
import androidx.hilt.navigation.compose.hiltViewModel

private const val TAG = "AddSystemWidget"
private const val NO_ID = AppWidgetManager.INVALID_APPWIDGET_ID

/** Starts the "add an Android widget" flow; see [rememberAddSystemWidgetLauncher]. */
fun interface AddSystemWidgetLauncher {
    fun launch()
}

/**
 * Add-widget flow (T-31): ACTION_APPWIDGET_PICK → silent bind or ACTION_APPWIDGET_BIND →
 * provider configuration activity (if any) → persisted on [currentPage]. Any cancellation or
 * failure releases the allocated appWidgetId, also when the page has no free area for it. The pending id survives activity recreation.
 * Step decisions are in [AddWidgetFlow] (unit tested).
 */
@Composable
fun rememberAddSystemWidgetLauncher(
    currentPage: () -> Int,
    viewModel: SystemWidgetsViewModel = hiltViewModel(),
): AddSystemWidgetLauncher {
    val context = LocalContext.current
    val page by rememberUpdatedState(currentPage)
    var pendingId by rememberSaveable { mutableIntStateOf(NO_ID) }
    var pendingPage by rememberSaveable { mutableIntStateOf(0) }

    // Add / remove failures reported by the ViewModel (single collector: this launcher).
    LaunchedEffect(viewModel) {
        viewModel.errors.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    fun reset() {
        pendingId = NO_ID
    }

    fun cancel(id: Int) {
        viewModel.discard(id)
        reset()
    }

    fun commit(id: Int) {
        val info = viewModel.widgetInfo(id)
        if (info == null) { // provider vanished meanwhile
            cancel(id)
            return
        }
        val density = context.resources.displayMetrics.density
        viewModel.commit(id, pendingPage, info.minWidth / density, info.minHeight / density, widgetGridSize(context))
        reset()
    }

    fun needsConfigure(id: Int): Boolean = viewModel.widgetInfo(id)?.configure != null

    val configureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingId
        if (id == NO_ID) return@rememberLauncherForActivityResult
        when (AddWidgetFlow.afterConfigure(result.resultCode == Activity.RESULT_OK)) {
            AddWidgetNext.COMMIT -> commit(id)
            else -> cancel(id)
        }
    }

    fun configureLaunchFailed(id: Int, info: AppWidgetProviderInfo?) {
        when (AddWidgetFlow.afterConfigureLaunchFailed(isConfigurationOptional(info))) {
            AddWidgetNext.COMMIT -> commit(id)
            else -> {
                cancel(id)
                Toast.makeText(context, "Ce widget ne peut pas être configuré par PHASMA", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchConfigure(id: Int) {
        val info: AppWidgetProviderInfo? = viewModel.widgetInfo(id)
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .setComponent(info?.configure)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        try {
            configureLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Configuration activity not found", e)
            configureLaunchFailed(id, info)
        } catch (e: SecurityException) {
            // Non-exported configure activity (only startable by AppWidgetHost's IntentSender).
            Log.w(TAG, "Configuration activity not startable", e)
            configureLaunchFailed(id, info)
        }
    }

    fun proceed(next: AddWidgetNext, id: Int, bind: () -> Unit) = when (next) {
        AddWidgetNext.BIND -> bind()
        AddWidgetNext.CONFIGURE -> launchConfigure(id)
        AddWidgetNext.COMMIT -> commit(id)
        AddWidgetNext.CANCEL -> cancel(id)
    }

    val bindLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingId
        if (id == NO_ID) return@rememberLauncherForActivityResult
        val next = AddWidgetFlow.afterBind(result.resultCode == Activity.RESULT_OK) { needsConfigure(id) }
        proceed(next, id) { cancel(id) }
    }

    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingId
        if (id == NO_ID) return@rememberLauncherForActivityResult
        val provider = result.data?.let {
            IntentCompat.getParcelableExtra(it, AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, ComponentName::class.java)
        }
        val next = AddWidgetFlow.afterPick(
            resultOk = result.resultCode == Activity.RESULT_OK,
            isBound = { viewModel.isBound(id) },
            hasProvider = { provider != null },
            bindIfAllowed = { provider != null && viewModel.bindIfAllowed(id, provider) },
            needsConfigure = { needsConfigure(id) },
        )
        proceed(next, id) {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
            try {
                bindLauncher.launch(intent)
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "No bind dialog on this device", e)
                cancel(id)
            }
        }
    }

    return remember(pickLauncher) {
        AddSystemWidgetLauncher {
            if (pendingId != NO_ID) viewModel.discard(pendingId) // stale flow, never finished
            val id = viewModel.allocateWidgetId()
            pendingId = id
            pendingPage = page()
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                // Some older pickers crash without these (empty) custom lists.
                .putParcelableArrayListExtra(AppWidgetManager.EXTRA_CUSTOM_INFO, ArrayList<AppWidgetProviderInfo>())
                .putParcelableArrayListExtra(AppWidgetManager.EXTRA_CUSTOM_EXTRAS, ArrayList<Bundle>())
            try {
                pickLauncher.launch(intent)
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "No widget picker on this device", e)
                cancel(id)
                Toast.makeText(context, "Aucun sélecteur de widgets sur cet appareil", Toast.LENGTH_LONG).show()
            }
        }
    }
}

/**
 * True when the provider says its configuration step may be skipped. `widgetFeatures` exists
 * since API 28, but WIDGET_FEATURE_CONFIGURATION_OPTIONAL is only defined (and honoured) since
 * API 31, so older devices always answer false.
 */
private fun isConfigurationOptional(info: AppWidgetProviderInfo?): Boolean =
    info != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
