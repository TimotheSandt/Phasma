package com.phasma.launcher.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.phasma.launcher.core.theme.PhasmaIcons
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.lockscreen.LockScreenMode

/**
 * The groups of the settings (T-115, choice RE1 of Q-52, point P2-12 of the UI audit): six rounded
 * sections, each with its icon and a summary of what is set now, then « À propos ».
 */
enum class SettingsGroup(val title: String) {
    APPEARANCE("Apparence"),
    HOME("Accueil"),
    WALLPAPER("Fond d'écran"),
    WIDGETS("Widgets et comptes"),
    STATES("Screen States"),
    LOCK("Verrouillage et AOD"),
    SOUND("Son par application"),
    ABOUT("À propos"),
}

/** One-line summaries of the groups (T-115, RE1). Pure, tested on the JVM. */
object SettingsSummaries {

    fun appearance(theme: PhasmaThemeSettings): String =
        listOf(theme.style.label, theme.effectiveTypeface.label, theme.effectiveIconStyle.label, theme.effectiveMotion.label)
            .joinToString(" · ")

    fun home(homeLayout: String?, drawerLayout: String?): String =
        listOfNotNull(homeLayout, drawerLayout?.let { "tiroir : ${it.replaceFirstChar(Char::lowercase)}" }).joinToString(" · ")
            .ifEmpty { "Disposition, dossiers, tiroir" }

    /** [depthReady]: the depth model is there; [downloadPercent]: being downloaded. */
    fun wallpaper(depthReady: Boolean, downloadPercent: Int?, parallax: Boolean): String {
        val depth = when {
            depthReady -> "Profondeur 3D prête"
            downloadPercent != null -> "Profondeur 3D : $downloadPercent %"
            else -> "Sans profondeur 3D"
        }
        return "$depth · parallax ${if (parallax) "activé" else "coupé"}"
    }

    fun widgets(tokens: Int?): String = when (tokens) {
        null -> "Rafraîchissement, tokens, F1 TV, Health Connect"
        0 -> "Aucun token · F1 TV, Health Connect"
        1 -> "1 token · F1 TV, Health Connect"
        else -> "$tokens tokens · F1 TV, Health Connect"
    }

    fun states(count: Int?): String = when (count) {
        null -> "Créer et modifier les états"
        0 -> "Aucun état"
        1 -> "1 état"
        else -> "$count états"
    }

    fun lock(mode: LockScreenMode?, layout: com.phasma.launcher.core.theme.LockLayout? = null, aod: com.phasma.launcher.core.theme.AodLayout? = null): String {
        val drawing = when (mode) {
            LockScreenMode.ACTIVITY -> "Écran plein"
            LockScreenMode.OVERLAY -> "Superposition"
            null -> return "Écran de verrouillage PHASMA, AOD"
        }
        return listOfNotNull(drawing, layout?.label?.replaceFirstChar(Char::lowercase), aod?.let { "AOD : ${it.label.replaceFirstChar(Char::lowercase)}" })
            .joinToString(" · ")
    }
}

internal fun SettingsGroup.icon(): ImageVector = when (this) {
    SettingsGroup.APPEARANCE -> Icons.Filled.Star
    SettingsGroup.HOME -> Icons.Filled.Home
    SettingsGroup.WALLPAPER -> PhasmaIcons.Wallpaper
    SettingsGroup.WIDGETS -> PhasmaIcons.Widgets
    SettingsGroup.STATES -> PhasmaIcons.Layers
    SettingsGroup.LOCK -> Icons.Filled.Lock
    SettingsGroup.SOUND -> PhasmaIcons.Sound
    SettingsGroup.ABOUT -> Icons.Filled.Info
}

/** The list of the groups (RE1): rounded cards, icon in a disc of the accent, title, summary. */
@Composable
internal fun SettingsGroupList(summaries: Map<SettingsGroup, String>, onOpen: (SettingsGroup) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsGroup.entries.forEach { group ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(role = Role.Button, onClickLabel = "Ouvrir") { onOpen(group) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                    ) {
                        Icon(group.icon(), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.padding(start = 16.dp).weight(1f)) {
                        Text(group.title, style = MaterialTheme.typography.titleMedium)
                        summaries[group]?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
