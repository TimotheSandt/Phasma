package com.phasma.launcher.settings

import com.phasma.launcher.core.theme.HomeMirror
import com.phasma.launcher.core.theme.LockLayout
import com.phasma.launcher.lockscreen.LockScreenActivity
import com.phasma.launcher.core.theme.LockClockSize
import com.phasma.launcher.core.theme.LockLook
import java.io.File
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import com.phasma.launcher.core.theme.AodLayout
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.BuildConfig
import com.phasma.launcher.R
import com.phasma.launcher.lockscreen.LockScreenMode
import com.phasma.launcher.screenstates.editor.ScreenStatesEditorDialog
import com.phasma.launcher.wallpaper.DownloadState
import com.phasma.launcher.wallpaper.LamaModel
import com.phasma.launcher.wallpaper.ParallaxPreferences
import com.phasma.launcher.widgets.ApiPollingManager
import com.phasma.volume.reglages.EcranVolume

/**
 * Settings screen (T-64): Apparence (theme, T-71), Accueil, Fond d'écran, Widgets, Screen States,
 * Écran de verrouillage et AOD, À propos. Every entry changes something real or opens a real
 * screen; what is not configurable yet is listed in docs/GAPS.md.
 * T-115 (RE1, RE2): the first page lists the groups in rounded cards with a summary of each
 * ([SettingsGroupList]); a group opens on its own page, Back returns to the list. The page
 * « Apparence » keeps a mirror of the home at its top while the settings scroll under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Group shown first, when the screen is opened for it (volume panel, T-141). */
    initialGroup: SettingsGroup? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val backdrop by viewModel.backdrop.collectAsStateWithLifecycle()
    var group by rememberSaveable { mutableStateOf(initialGroup) }
    BackHandler(enabled = group != null) { group = null }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                // Dotted heading in "Matrice" (T-106): headlineSmall follows the theme's typography.
                title = { Text(group?.title ?: stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = { if (group != null) group = null else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
        modifier = modifier,
    ) { paddingValues ->
        when (val open = group) {
            null -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                SettingsGroupList(summaries = rememberGroupSummaries(theme, viewModel), onOpen = { group = it })
            }
            SettingsGroup.APPEARANCE -> Column(Modifier.fillMaxSize().padding(paddingValues)) {
                // RE2: the mirror stays at the top, the settings scroll under it.
                // The radius slider moves the mirror at once; the radius is saved when the finger is lifted.
                var previewRadius by remember(theme.cornerRadiusDp) { mutableIntStateOf(theme.cornerRadiusDp) }
                HomeMirror(
                    theme = theme.copy(cornerRadiusDp = previewRadius),
                    backdrop = backdrop,
                    description = "Miroir de l'accueil : ${SettingsSummaries.appearance(theme)}",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                    CompositionLocalProvider(LocalSingleSectionPage provides true) {
                        AppearanceSection(theme, viewModel, onRadiusPreview = { previewRadius = it })
                    }
                }
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                CompositionLocalProvider(LocalSingleSectionPage provides (open != SettingsGroup.WIDGETS)) {
                    when (open) {
                        SettingsGroup.HOME -> HomeSection(viewModel)
                        SettingsGroup.WALLPAPER -> WallpaperSection(viewModel)
                        SettingsGroup.WIDGETS -> {
                            WidgetsSection(viewModel)
                            AccountsSection()
                        }
                        SettingsGroup.STATES -> ScreenStatesSection(viewModel)
                        SettingsGroup.LOCK -> LockAndAodSection(context, viewModel)
                        // Shared with the standalone PHASMA Volume app (T-141, docs/VOLUME.md).
                        SettingsGroup.SOUND -> EcranVolume(
                            installerShizuku = { openWebPage(context, SHIZUKU_URL) },
                            modifier = Modifier.padding(16.dp),
                        )
                        SettingsGroup.ABOUT -> AboutSection(context, viewModel)
                        SettingsGroup.APPEARANCE -> Unit
                    }
                }
            }
        }
    }
}

private const val SHIZUKU_URL = "https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0"

private fun openWebPage(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { Toast.makeText(context, "Aucun navigateur pour ouvrir $url", Toast.LENGTH_LONG).show() }
}

/** What each group shows on the first page (RE1), from the settings as they are now. */
@Composable
private fun rememberGroupSummaries(theme: com.phasma.launcher.core.theme.PhasmaThemeSettings, viewModel: SettingsViewModel): Map<SettingsGroup, String> {
    val homeLayout by viewModel.homeLayout.collectAsStateWithLifecycle()
    val drawerLayout by viewModel.drawerLayout.collectAsStateWithLifecycle()
    val depth by viewModel.depthModelState.collectAsStateWithLifecycle()
    val parallax by viewModel.parallax.collectAsStateWithLifecycle()
    val tokens by viewModel.tokens.collectAsStateWithLifecycle()
    val count by viewModel.screenStateCount.collectAsStateWithLifecycle()
    val mode by viewModel.lockScreenMode.collectAsStateWithLifecycle()
    val lockLayout by viewModel.lockLayout.collectAsStateWithLifecycle()
    val aodLayout by viewModel.aodLayout.collectAsStateWithLifecycle()
    return mapOf(
        SettingsGroup.APPEARANCE to SettingsSummaries.appearance(theme),
        SettingsGroup.HOME to SettingsSummaries.home(
            viewModel.homeLayoutChoices.firstOrNull { it.id == homeLayout }?.label,
            viewModel.drawerLayoutChoices.firstOrNull { it.id == drawerLayout }?.label,
        ),
        SettingsGroup.WALLPAPER to SettingsSummaries.wallpaper(
            depthReady = depth is DownloadState.Completed,
            downloadPercent = (depth as? DownloadState.Downloading)?.let { (it.progress * 100).toInt() },
            parallax = parallax.enabled,
        ),
        SettingsGroup.WIDGETS to SettingsSummaries.widgets(tokens?.size),
        SettingsGroup.STATES to SettingsSummaries.states(count),
        SettingsGroup.LOCK to SettingsSummaries.lock(mode, lockLayout, aodLayout),
        SettingsGroup.SOUND to "Panneau de volume, volume par appli, sons simultanés",
        SettingsGroup.ABOUT to "Version ${BuildConfig.VERSION_NAME}, licences, relancer l'accueil",
    )
}

@Composable
private fun HomeSection(viewModel: SettingsViewModel) {
    val hideAppLabels by viewModel.hideAppLabels.collectAsStateWithLifecycle()
    val transition by viewModel.pageTransition.collectAsStateWithLifecycle()
    val indicator by viewModel.bottomZoneIndicator.collectAsStateWithLifecycle()
    var showTransitions by remember { mutableStateOf(false) }
    val drawerLayout by viewModel.drawerLayout.collectAsStateWithLifecycle()
    var showDrawerLayouts by remember { mutableStateOf(false) }
    val homeLayout by viewModel.homeLayout.collectAsStateWithLifecycle()
    var showHomeLayouts by remember { mutableStateOf(false) }
    val folderLayout by viewModel.folderLayout.collectAsStateWithLifecycle()
    var showFolderLayouts by remember { mutableStateOf(false) }

    SectionHeader("Accueil")
    SwitchRow(
        title = "Masquer le nom des apps",
        summary = "Sur l'accueil et le dock. Le tiroir garde les noms.",
        checked = hideAppLabels,
        onChange = viewModel::setHideAppLabels,
    )
    ActionRow(
        title = "Transition des pages",
        summary = viewModel.pageTransitionChoices.firstOrNull { it.id == transition }?.label,
    ) { showTransitions = true }
    // T-113 (AC1, AC3; DO1, DO2; TI1 to TI3).
    ActionRow(
        title = "Disposition de l'accueil",
        summary = viewModel.homeLayoutChoices.firstOrNull { it.id == homeLayout }?.label,
    ) { showHomeLayouts = true }
    ActionRow(
        title = "Ouverture des dossiers",
        summary = viewModel.folderLayoutChoices.firstOrNull { it.id == folderLayout }?.label,
    ) { showFolderLayouts = true }
    ActionRow(
        title = "Tiroir d'apps",
        summary = viewModel.drawerLayoutChoices.firstOrNull { it.id == drawerLayout }?.label,
    ) { showDrawerLayouts = true }
    InfoRow("Grille", "4 colonnes, lignes selon la hauteur de l'écran (pas encore réglable)")
    Text(
        "Indicateur de la zone basse",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
    Text(
        "Affiché en bas de l'accueil quand un Screen State est actif ; le toucher ouvre le menu de l'état.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    RadioGroup(
        choices = BottomZoneIndicator.entries,
        selected = indicator,
        label = { it.label },
        summary = { it.description },
        onSelect = viewModel::setBottomZoneIndicator,
    )

    if (showTransitions) {
        ChoiceDialog(
            title = "Transition des pages",
            choices = viewModel.pageTransitionChoices,
            selectedId = transition,
            onChoose = {
                showTransitions = false
                viewModel.setPageTransition(it)
            },
            onDismiss = { showTransitions = false },
        )
    }
    if (showHomeLayouts) {
        ChoiceDialog(
            title = "Disposition de l'accueil",
            choices = viewModel.homeLayoutChoices,
            selectedId = homeLayout,
            onChoose = {
                showHomeLayouts = false
                viewModel.setHomeLayout(it)
            },
            onDismiss = { showHomeLayouts = false },
        )
    }
    if (showFolderLayouts) {
        ChoiceDialog(
            title = "Ouverture des dossiers",
            choices = viewModel.folderLayoutChoices,
            selectedId = folderLayout,
            onChoose = {
                showFolderLayouts = false
                viewModel.setFolderLayout(it)
            },
            onDismiss = { showFolderLayouts = false },
        )
    }
    if (showDrawerLayouts) {
        ChoiceDialog(
            title = "Tiroir d'apps",
            choices = viewModel.drawerLayoutChoices,
            selectedId = drawerLayout,
            onChoose = {
                showDrawerLayouts = false
                viewModel.setDrawerLayout(it)
            },
            onDismiss = { showDrawerLayouts = false },
        )
    }
}

/**
 * LaMa, optional (T-127): rebuilds what the nearer layers hide, with its textures, instead of the
 * quick blend of colours. Downloaded only on a tap here (~170 MB).
 */
@Composable
private fun LamaRows(viewModel: SettingsViewModel, depthReady: Boolean) {
    val state by viewModel.lamaState.collectAsStateWithLifecycle()
    val broken by viewModel.lamaBroken.collectAsStateWithLifecycle()
    val recutting by viewModel.recutting.collectAsStateWithLifecycle()
    val title = "Arrière-plan détaillé (LaMa)"
    when (val current = state) {
        is DownloadState.Completed -> {
            if (broken) {
                ActionRow(title, "A échoué deux fois de suite : le remplissage rapide le remplace. Toucher pour réessayer", onClick = viewModel::retryLama)
            } else {
                InfoRow(title, "Installé : ce que cachent les couches proches est reconstruit sur les nouveaux fonds")
            }
            if (depthReady && !broken) {
                ActionRow(
                    "Redécouper les fonds en place",
                    if (recutting) "Découpe en cours…" else "Refaire les couches du fond de l'accueil et du verrouillage avec LaMa",
                    enabled = !recutting,
                    onClick = viewModel::recutWallpapers,
                )
            }
            ActionRow("Supprimer LaMa", "Libère ~${LamaModel.INSTALLED_SIZE_BYTES / 1_000_000} Mo ; le remplissage rapide revient", onClick = viewModel::removeLama)
        }
        is DownloadState.Downloading -> InfoRow(title, "Téléchargement… ${(current.progress * 100).toInt()} %")
        is DownloadState.Error -> ActionRow(title, "Échec : ${current.message}. Toucher pour réessayer (~${LamaModel.DOWNLOAD_MEGABYTES} Mo)", onClick = viewModel::downloadLama)
        is DownloadState.NotStarted -> when {
            !viewModel.lamaFits() -> InfoRow(title, "Indisponible : il faut au moins 4 Go de mémoire")
            else -> ActionRow(
                title,
                "Facultatif. Reconstruit ce que cachent les couches proches, avec ses textures, au lieu d'un fondu des couleurs. Toucher pour télécharger (~${LamaModel.DOWNLOAD_MEGABYTES} Mo)",
                onClick = viewModel::downloadLama,
            )
        }
    }
}

@Composable
private fun WallpaperSection(viewModel: SettingsViewModel) {
    val depth by viewModel.depthModelState.collectAsStateWithLifecycle()
    val parallax by viewModel.parallax.collectAsStateWithLifecycle()

    SectionHeader("Fond d'écran")
    val model by viewModel.depthModel.collectAsStateWithLifecycle()
    val upgrade by viewModel.depthUpgrade.collectAsStateWithLifecycle()
    val upgradeError by viewModel.depthUpgradeError.collectAsStateWithLifecycle()
    val title = "Profondeur 3D" + (model?.let { " (${it.label})" } ?: "")
    val megabytes = upgrade?.downloadMegabytes ?: viewModel.depthDownloadMegabytes()
    when (val state = depth) {
        is DownloadState.Completed -> {
            val better = upgrade
            if (better != null) {
                // T-118: MiDaS in use, Depth Anything can be fetched.
                val failed = upgradeError?.let { "Échec : $it. " }.orEmpty()
                ActionRow(title, "${failed}Toucher pour passer à ${better.label}, plus précis (~${better.downloadMegabytes} Mo)", onClick = viewModel::downloadDepthModel)
            } else {
                InfoRow(title, "Modèle téléchargé : les nouveaux fonds sont découpés en couches")
            }
        }
        is DownloadState.Downloading -> InfoRow(title, "Téléchargement… ${(state.progress * 100).toInt()} %")
        is DownloadState.Error -> ActionRow(title, "Échec : ${state.message}. Toucher pour réessayer (~$megabytes Mo)", onClick = viewModel::downloadDepthModel)
        is DownloadState.NotStarted -> ActionRow(title, "Désactivée. Toucher pour télécharger le modèle (~$megabytes Mo)", onClick = viewModel::downloadDepthModel)
    }
    LamaRows(viewModel, depthReady = depth is DownloadState.Completed)
    SwitchRow(
        title = "Parallax",
        summary = "Les couches du fond suivent l'inclinaison du téléphone",
        checked = parallax.enabled,
        onChange = viewModel::setParallaxEnabled,
    )
    IntSliderRow(
        title = "Amplitude",
        value = parallax.amplitudeDp,
        range = ParallaxPreferences.MIN_AMPLITUDE_DP..ParallaxPreferences.MAX_AMPLITUDE_DP,
        unit = "dp",
        enabled = parallax.enabled,
        onCommit = viewModel::setParallaxAmplitude,
    )
    SwitchRow(
        title = "Couches qui glissent entre les pages",
        summary = "En changeant de page, chaque couche du fond glisse dans le même sens, à sa propre vitesse (coupé si les animations sont supprimées)",
        checked = parallax.pageGlide,
        enabled = parallax.enabled,
        onChange = viewModel::setParallaxPageGlide,
    )
}

@Composable
private fun WidgetsSection(viewModel: SettingsViewModel) {
    val tokens by viewModel.tokens.collectAsStateWithLifecycle()
    var tokenToRemove by remember { mutableStateOf<String?>(null) }

    SectionHeader("Widgets")
    InfoRow(
        "Rafraîchissement",
        "En veille : toutes les ${ApiPollingManager.STANDBY_INTERVAL_MINUTES} min au plus souvent (minimum d'Android), " +
            "selon l'intervalle de chaque widget. Pendant un Screen State : l'intervalle « événement » du widget.",
    )
    ActionRow("Actualiser les widgets maintenant", "Dès que le réseau est disponible", onClick = viewModel::refreshWidgetsNow)
    Text(
        "Tokens enregistrés",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
    when {
        tokens == null -> InfoRow("Lecture…", "")
        tokens!!.isEmpty() -> Text(
            "Aucun token. Ils sont demandés à l'import d'un widget JSON qui en utilise.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        else -> tokens!!.forEach { token ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(token.key)
                    Text(
                        if (token.origins.isEmpty()) "Envoyé nulle part (aucune origine)" else "Envoyé à ${token.origins.joinToString()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { tokenToRemove = token.key }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Supprimer le token ${token.key}")
                }
            }
        }
    }

    tokenToRemove?.let { key ->
        AlertDialog(
            onDismissRequest = { tokenToRemove = null },
            title = { Text("Supprimer le token $key ?") },
            text = { Text("Les widgets qui l'utilisent n'enverront plus ce token. Il faudra réimporter le widget pour le saisir de nouveau.") },
            confirmButton = {
                TextButton(onClick = {
                    tokenToRemove = null
                    viewModel.removeToken(key)
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { tokenToRemove = null }) { Text("Annuler") } },
        )
    }
}

/**
 * Accounts of the official widgets (T-105): F1 TV for the live F1 widgets, Health Connect for the
 * health widgets. Each opens its own screen; nothing is shown about the tokens themselves.
 */
@Composable
private fun AccountsSection() {
    val context = LocalContext.current
    SectionHeader("Comptes des widgets")
    ActionRow("Compte F1 TV", "Connexion, test du direct et déconnexion pour les widgets F1 TV") {
        context.startActivity(Intent(context, com.phasma.launcher.widgets.official.f1live.F1AccountActivity::class.java))
    }
    ActionRow("Health Connect", "Données de santé partagées par OHealth, Samsung Health, Google…") {
        val intent = Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS")
        try {
            context.startActivity(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(context, "Health Connect n'est pas installé", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun ScreenStatesSection(viewModel: SettingsViewModel) {
    val count by viewModel.screenStateCount.collectAsStateWithLifecycle()
    var showEditor by remember { mutableStateOf(false) }

    SectionHeader("Screen States")
    ActionRow(
        title = "Gérer les Screen States",
        summary = when (val n = count) {
            null -> null
            0 -> "Aucun état"
            1 -> "1 état"
            else -> "$n états"
        },
    ) { showEditor = true }
    if (showEditor) ScreenStatesEditorDialog(onDismiss = { showEditor = false })
}

@Composable
private fun LockAndAodSection(context: Context, viewModel: SettingsViewModel) {
    val mode by viewModel.lockScreenMode.collectAsStateWithLifecycle()
    // Re-read when coming back from the system screen.
    var canDrawOverlays by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleResumeEffect(context) {
        canDrawOverlays = Settings.canDrawOverlays(context)
        onPauseOrDispose { }
    }

    SectionHeader("Écran de verrouillage et AOD")
    Text(
        "Écran de verrouillage PHASMA",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
    RadioGroup(
        choices = LockScreenMode.entries,
        selected = mode,
        label = {
            when (it) {
                LockScreenMode.ACTIVITY -> "Écran plein (recommandé)"
                LockScreenMode.OVERLAY -> "Superposition"
            }
        },
        summary = {
            when (it) {
                LockScreenMode.ACTIVITY -> "Affiché à l'extinction, par-dessus l'écran de verrouillage d'Android"
                LockScreenMode.OVERLAY ->
                    if (canDrawOverlays) "Une fenêtre par-dessus les apps ; Android peut la masquer sur l'écran verrouillé"
                    else "Demande l'autorisation ci-dessous ; sans elle, rien ne s'affiche"
            }
        },
        onSelect = viewModel::setLockScreenMode,
    )
    ActionRow(
        title = "Affichage par-dessus les autres apps",
        summary = if (canDrawOverlays) "Autorisé" else "Non autorisé : nécessaire au mode Superposition. Toucher pour l'autoriser",
    ) {
        openSystemScreen(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
    }
    // T-115 (VE1): where the clock sits.
    val lockLayout by viewModel.lockLayout.collectAsStateWithLifecycle()
    Text(
        "Disposition",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
    RadioGroup(
        choices = LockLayout.entries,
        selected = lockLayout,
        label = { it.label },
        summary = { it.summary },
        onSelect = viewModel::setLockLayout,
    )
    LockLookSettingsRows(context, viewModel)
    ActionRow(
        title = "Économiseur d'écran (AOD)",
        summary = "Réglages Android : choisir « PHASMA AOD » et quand il démarre",
    ) {
        openSystemScreen(context, Intent(Settings.ACTION_DREAM_SETTINGS))
    }
    // T-115 (VE2).
    val aodLayout by viewModel.aodLayout.collectAsStateWithLifecycle()
    Text(
        "Style de l'AOD",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
    RadioGroup(
        choices = AodLayout.entries,
        selected = aodLayout,
        label = { it.label },
        summary = { it.summary },
        onSelect = viewModel::setAodLayout,
    )
}

/**
 * T-128 (Timothe's test of 2026-12-05: « il faut pouvoir modifier la page de verrouillage aussi,
 * avoir un fond d'écran différent et tout »): its own wallpaper, the veil, the clock's size, the
 * date, the pills, the hint, and a button to see it.
 */
@Composable
private fun LockLookSettingsRows(context: Context, viewModel: SettingsViewModel) {
    val shared by viewModel.lockWallpaperShared.collectAsStateWithLifecycle()
    val path by viewModel.lockWallpaperPath.collectAsStateWithLifecycle()
    val look by viewModel.lockLookValue.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let(viewModel::onLockWallpaperPicked)
    }
    Text(
        "Fond d'écran du verrouillage",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
    RadioGroup(
        choices = listOf(true, false),
        selected = shared,
        label = { if (it) "Le même que l'accueil" else "Un fond à part" },
        summary = { if (it) null else path?.let { p -> "Image : ${File(p).name}" } ?: "Aucune image choisie : celui de l'accueil en attendant" },
        onSelect = viewModel::setLockWallpaperShared,
    )
    if (!shared) {
        ActionRow("Choisir l'image du verrouillage", "Dans la galerie ; découpée en couches comme celle de l'accueil") { picker.launch("image/*") }
    }
    IntSliderRow(
        title = "Assombrissement du fond",
        value = look.veilPercent,
        range = 0..LockLook.MAX_VEIL,
        unit = "%",
        onCommit = { viewModel.updateLockLook { l -> l.copy(veilPercent = it) } },
    )
    Text(
        "Taille de l'horloge",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
    RadioGroup(
        choices = LockClockSize.entries,
        selected = look.clockSize,
        label = { it.label },
        onSelect = { viewModel.updateLockLook { l -> l.copy(clockSize = it) } },
    )
    SwitchRow("Date", null, look.showDate) { viewModel.updateLockLook { l -> l.copy(showDate = it) } }
    SwitchRow("Pastilles batterie, réveil et état", "Avec « Horloge derrière le sujet »", look.showPills) {
        viewModel.updateLockLook { l -> l.copy(showPills = it) }
    }
    SwitchRow("« Glisser pour déverrouiller »", null, look.showHint) { viewModel.updateLockLook { l -> l.copy(showHint = it) } }
    ActionRow("Voir l'écran de verrouillage", "Glisser vers le haut pour revenir") {
        openSystemScreen(context, Intent(context, LockScreenActivity::class.java))
    }
}

@Composable
private fun AboutSection(context: Context, viewModel: SettingsViewModel) {
    SectionHeader("À propos")
    ActionRow("Relancer l'accueil de PHASMA", "Revoir les étapes du premier lancement (accueil par défaut, autorisations, profondeur 3D)") {
        viewModel.restartOnboarding {
            // Back to the home, where the onboarding shows (also when opened from Android's app info).
            openSystemScreen(context, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(context.packageName))
        }
    }
    InfoRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})${if (BuildConfig.DEBUG) ", debug" else ""}")
    ActionRow("Infos de l'app et autorisations", "Réglages Android de PHASMA") {
        openSystemScreen(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }
    // T-106: the OFL text of the fonts, shipped with them.
    var licenses by remember { mutableStateOf(false) }
    ActionRow("Licences des polices", "Doto et Space Mono, SIL Open Font License 1.1") { licenses = true }
    if (licenses) FontLicensesDialog(onDismiss = { licenses = false })
}

/** Opens a system settings screen; some devices lack one (a message says so). */
private fun openSystemScreen(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Écran indisponible sur cet appareil", Toast.LENGTH_LONG).show()
    }
}
