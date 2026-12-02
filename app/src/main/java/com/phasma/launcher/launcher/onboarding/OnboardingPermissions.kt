package com.phasma.launcher.launcher.onboarding

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.phasma.launcher.wallpaper.ModelDownloadManager
import com.phasma.launcher.widgets.WidgetHostManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Network seen by the depth model step: the download is advised on Wi-Fi (unmetered). */
enum class NetworkKind { NONE, UNMETERED, METERED }

/**
 * Android side of the onboarding (T-63): which steps are granted right now, and the system screens
 * that grant them. Read again each time the onboarding comes back to the foreground.
 */
@Singleton
class OnboardingPermissions @Inject constructor(
    @ApplicationContext private val context: Context,
    private val widgetHostManager: WidgetHostManager,
    private val modelDownloadManager: ModelDownloadManager,
) {

    /** Steps granted now. Binder and file calls: call it off the main thread. */
    fun granted(): Set<OnboardingStep> = buildSet {
        if (isDefaultLauncher()) add(OnboardingStep.DEFAULT_LAUNCHER)
        if (Settings.canDrawOverlays(context)) add(OnboardingStep.OVERLAY)
        if (widgetHostManager.hasBoundWidget()) add(OnboardingStep.WIDGETS)
        if (modelDownloadManager.isModelAvailable()) add(OnboardingStep.DEPTH_MODEL)
    }

    /** PHASMA answers the HOME intent by default (no chooser, no other launcher). */
    fun isDefaultLauncher(): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    /**
     * The system dialog that makes PHASMA the home app (RoleManager, API 29+), or null where it does
     * not exist: then [homeSettingsIntent].
     */
    fun defaultLauncherRequest(): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val roles = context.getSystemService(RoleManager::class.java) ?: return null
        return if (roles.isRoleAvailable(RoleManager.ROLE_HOME)) roles.createRequestRoleIntent(RoleManager.ROLE_HOME) else null
    }

    /** "Appli d'écran d'accueil" in the system settings (fallback, and after a refused dialog). */
    fun homeSettingsIntent(): Intent = Intent(Settings.ACTION_HOME_SETTINGS)

    /** "Afficher par-dessus les autres applis" for PHASMA. */
    fun overlayIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    fun network(): NetworkKind {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return NetworkKind.NONE
        if (connectivity.activeNetwork == null) return NetworkKind.NONE
        return if (connectivity.isActiveNetworkMetered) NetworkKind.METERED else NetworkKind.UNMETERED
    }
}
