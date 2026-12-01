package com.phasma.launcher.widgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import com.phasma.launcher.widgets.favorites.WidgetFavoritesViewModel

private const val TAG = "AddSystemWidget"
private const val NO_ID = AppWidgetManager.INVALID_APPWIDGET_ID

/** Starts the "add an Android widget" flow; see [rememberAddSystemWidgetLauncher]. */
fun interface AddSystemWidgetLauncher {
    fun launch()
}

/**
 * Add-widget flow (T-31): PHASMA's picker ([WidgetPickerDialog], Q-23) → silent bind or ACTION_APPWIDGET_BIND →
 * provider configuration activity (if any) → persisted on [currentPage]. Any cancellation or
 * failure releases the allocated appWidgetId, also when the page has no free area for it. The pending id survives activity recreation.
 * Step decisions are in [AddWidgetFlow] (unit tested).
 */
@Composable
fun rememberAddSystemWidgetLauncher(
    currentPage: () -> Int,
    onCreateWidget: ((pageIndex: Int) -> Unit)? = null,
    onImportJson: ((pageIndex: Int) -> Unit)? = null,
    onCreatePageFromGroup: ((groupId: Long) -> Unit)? = null,
    viewModel: SystemWidgetsViewModel = hiltViewModel(),
    favoritesViewModel: WidgetFavoritesViewModel = hiltViewModel(),
): AddSystemWidgetLauncher {
    val context = LocalContext.current
    val page by rememberUpdatedState(currentPage)
    var pendingId by rememberSaveable { mutableIntStateOf(NO_ID) }
    var pendingPage by rememberSaveable { mutableIntStateOf(0) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var pickerPage by rememberSaveable { mutableIntStateOf(0) }

    // Add / remove failures reported by the ViewModel (single collector: this launcher).
    LaunchedEffect(viewModel) {
        viewModel.errors.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    // Favorites and JSON copies (T-72, T-73), also from the "Favori" button of a placed widget.
    LaunchedEffect(favoritesViewModel) {
        favoritesViewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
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
        viewModel.commit(id, pendingPage, info.minWidth / density, info.minHeight / density, homeGridSize(context))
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

    fun choose(info: AppWidgetProviderInfo) {
        if (pendingId != NO_ID) viewModel.discard(pendingId) // stale flow, never finished
        val id = viewModel.allocateWidgetId()
        pendingId = id
        pendingPage = pickerPage
        val next = AddWidgetFlow.afterChoose(
            bindIfAllowed = { viewModel.bindIfAllowed(id, info.provider) },
            needsConfigure = { needsConfigure(id) },
        )
        proceed(next, id) {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            try {
                bindLauncher.launch(intent)
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "No bind dialog on this device", e)
                cancel(id)
            }
        }
    }

    // The picker is a window of its own (Dialog): composed here so the home screen only calls launch().
    if (showPicker) {
        WidgetPickerDialog(
            onDismiss = { showPicker = false },
            onChoose = { info ->
                showPicker = false
                choose(info)
            },
            actions = WidgetPickerActions(
                onCreateWidget = onCreateWidget?.let { create ->
                    {
                        showPicker = false
                        create(pickerPage)
                    }
                },
                // T-74: official PHASMA widgets need no bind nor configuration: placed at once.
                onChooseOfficial = { kind, preferred ->
                    showPicker = false
                    viewModel.addOfficial(kind, pickerPage, homeGridSize(context), preferred)
                },
                onImportJson = onImportJson?.let { import ->
                    {
                        showPicker = false
                        import(pickerPage)
                    }
                },
                // T-72: a copy of an imported JSON widget, its tokens already stored.
                onChooseJson = { template ->
                    showPicker = false
                    favoritesViewModel.addJsonCopy(template, pickerPage, homeGridSize(context))
                },
                onCreatePageFromGroup = onCreatePageFromGroup?.let { create ->
                    { groupId ->
                        showPicker = false
                        create(groupId)
                    }
                },
            ),
        )
    }

    return remember {
        AddSystemWidgetLauncher {
            pickerPage = page()
            showPicker = true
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
