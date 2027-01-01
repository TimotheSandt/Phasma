package com.phasma.launcher.settings

import android.content.Context
import android.os.Build
import com.phasma.launcher.core.AppStartupTask
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.core.theme.ThemeSettingsRepository
import com.phasma.volume.moteur.MoteurVolume
import com.phasma.volume.style.Apparence
import com.phasma.volume.style.PoliceStyle
import com.phasma.volume.style.StylePhasma
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * T-144: the volume panel (`:volume`, which knows nothing of PHASMA) wears the launcher's style:
 * same style, accent, rounding and typeface, updated when they change.
 */
@Module
@InstallIn(SingletonComponent::class)
object VolumePanelStyle {

    @Provides
    @IntoSet
    fun startup(@ApplicationContext context: Context, theme: ThemeSettingsRepository): AppStartupTask = AppStartupTask {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            theme.settings.collect { MoteurVolume.suivreStyle(of(it, systemAccent(context))) }
        }
    }

    /** The style names and typefaces are the same on both sides (`VolumePanelStyleTest`). */
    fun of(settings: PhasmaThemeSettings, systemAccent: Int): Apparence = Apparence(
        style = StylePhasma.valueOf(settings.style.name),
        accent = settings.accentArgb ?: systemAccent,
        rayonDp = settings.cornerRadiusDp,
        police = PoliceStyle.valueOf(settings.effectiveTypeface.name),
    )

    /** "Couleurs du système" (Material You), or the violet of the launcher before Android 12. */
    private fun systemAccent(context: Context): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getColor(android.R.color.system_accent1_200) else 0xFFBB86FC.toInt()
}
