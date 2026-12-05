package com.phasma.launcher.settings

import com.phasma.launcher.core.theme.LockLookSettings
import com.phasma.launcher.core.theme.LockLayout
import com.phasma.launcher.core.theme.LockLook
import com.phasma.launcher.core.theme.AodLayout
import android.graphics.Bitmap
import android.util.Log
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.theme.LauncherStyle
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.core.theme.PhasmaTypeface
import com.phasma.launcher.core.theme.ThemeSettingsRepository
import com.phasma.launcher.core.theme.WidgetCardStyle
import com.phasma.launcher.core.theme.AppIconStyle
import com.phasma.launcher.lockscreen.LockScreenManager
import com.phasma.launcher.lockscreen.LockScreenMode
import com.phasma.launcher.screenstates.ScreenStateRepository
import com.phasma.launcher.wallpaper.DownloadState
import com.phasma.launcher.wallpaper.DepthModel
import com.phasma.launcher.wallpaper.LamaInpainter
import com.phasma.launcher.wallpaper.ModelDownloadManager
import com.phasma.launcher.wallpaper.ParallaxPreferences
import com.phasma.launcher.wallpaper.ParallaxSettings
import com.phasma.launcher.wallpaper.WallpaperRepository
import com.phasma.launcher.widgets.ApiPollingManager
import com.phasma.launcher.widgets.TokenRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject

/**
 * Settings screen (T-64). Every value comes from where the app reads it (DataStore, model file,
 * SecretStore); every change is written there, and a failed write is reported in [messages].
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val themeSettings: ThemeSettingsRepository,
    private val homePreferences: HomePreferences,
    private val bottomZoneIndicatorSettings: BottomZoneIndicatorSettings,
    private val parallaxSettings: ParallaxSettings,
    private val modelDownloadManager: ModelDownloadManager,
    private val apiPollingManager: ApiPollingManager,
    private val tokenRepository: TokenRepository,
    private val storedTokens: StoredTokensReader,
    private val lockScreenManager: LockScreenManager,
    private val onboardingRestarter: OnboardingRestarter,
    private val lockLook: LockLookSettings,
    screenStateRepository: ScreenStateRepository,
    private val wallpaperRepository: WallpaperRepository,
    private val lamaInpainter: LamaInpainter,
) : ViewModel() {

    val theme: StateFlow<PhasmaThemeSettings> = themeSettings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, PhasmaThemeSettings.DEFAULT)

    /** Wallpaper drawn (blurred) behind the theme preview. */
    val backdrop: StateFlow<Bitmap?> = wallpaperRepository.activeBackdrop
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val hideAppLabels: StateFlow<Boolean> = homePreferences.hideAppLabels
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val pageTransitionChoices: List<SettingChoice> = homePreferences.pageTransitionChoices

    val pageTransition: StateFlow<String?> = homePreferences.pageTransition
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val drawerLayoutChoices: List<SettingChoice> = homePreferences.drawerLayoutChoices

    val drawerLayout: StateFlow<String?> = homePreferences.drawerLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val homeLayoutChoices: List<SettingChoice> = homePreferences.homeLayoutChoices

    val homeLayout: StateFlow<String?> = homePreferences.homeLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val folderLayoutChoices: List<SettingChoice> = homePreferences.folderLayoutChoices

    val folderLayout: StateFlow<String?> = homePreferences.folderLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val bottomZoneIndicator: StateFlow<BottomZoneIndicator> = bottomZoneIndicatorSettings.mode
        .stateIn(viewModelScope, SharingStarted.Eagerly, BottomZoneIndicator.DEFAULT)

    val parallax: StateFlow<ParallaxPreferences> = parallaxSettings.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, ParallaxPreferences())

    val depthModelState: StateFlow<DownloadState> = modelDownloadManager.downloadState

    /** Depth model in use (T-118); null without any. */
    val depthModel: StateFlow<DepthModel?> = modelDownloadManager.activeModel

    /** A better depth model that can be fetched (Depth Anything over MiDaS, T-118); null otherwise. */
    val depthUpgrade: StateFlow<DepthModel?> = combine(modelDownloadManager.activeModel, modelDownloadManager.downloadState) { _, _ ->
        modelDownloadManager.preferredModel().takeIf { modelDownloadManager.canUpgrade() }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Why fetching the better model failed while the other stayed in use. */
    val depthUpgradeError: StateFlow<String?> = modelDownloadManager.upgradeError

    /** Megabytes of the next model download. */
    fun depthDownloadMegabytes(): Int = modelDownloadManager.downloadMegabytes()

    val screenStateCount: StateFlow<Int?> = screenStateRepository.observeAll().map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Drawing mode of the PHASMA lock screen (T-62, Q-32); Device Admin is not offered. */
    val lockScreenMode: StateFlow<LockScreenMode?> = lockScreenManager.mode
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Layout of the lock screen and look of the AOD (T-115, VE1 and VE2). */
    val lockLayout: StateFlow<LockLayout> = lockLook.lockLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, LockLayout.DEFAULT)
    val aodLayout: StateFlow<AodLayout> = lockLook.aodLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, AodLayout.DEFAULT)

    fun setLockLayout(layout: LockLayout) = save { lockLook.setLockLayout(layout) }
    fun setAodLayout(layout: AodLayout) = save { lockLook.setAodLayout(layout) }

    /** T-128: veil, clock size, date, pills and hint of the lock screen. */
    val lockLookValue: StateFlow<LockLook> = lockLook.lockLook
        .stateIn(viewModelScope, SharingStarted.Eagerly, LockLook.DEFAULT)

    fun updateLockLook(change: (LockLook) -> LockLook) = save { lockLook.updateLockLook(change) }

    /** T-128: whether the lock screen shows the home's wallpaper, and the one it shows. */
    val lockWallpaperShared: StateFlow<Boolean> = wallpaperRepository.isLockScreenWallpaperShared
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val lockWallpaperPath: StateFlow<String?> = wallpaperRepository.lockWallpaper.map { it?.originalImagePath }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setLockWallpaperShared(shared: Boolean) {
        viewModelScope.launch { wallpaperRepository.setLockScreenShared(shared) }
    }

    /** Picks for the lock screen, one import at a time; only the latest is kept (review #148). */
    private val lockImportLock = Mutex()
    private var lockPicks = 0

    /**
     * T-128: an image picked for the lock screen only. It becomes its own wallpaper; its depth
     * layers (for « Horloge derrière le sujet ») are computed by the home, as for its own
     * (`HomeViewModel`), so that leaving the settings does not stop them (review #148).
     * Not cancellable once started: an image copied is always either used or deleted.
     */
    fun onLockWallpaperPicked(uri: Uri) {
        val pick = ++lockPicks
        viewModelScope.launch {
            withContext(NonCancellable) {
                lockImportLock.withLock {
                    if (pick != lockPicks) return@withLock // a newer pick came meanwhile
                    val entity = wallpaperRepository.importFromUri(uri)
                    when {
                        entity == null -> _messages.tryEmit("Image illisible : choisissez-en une autre")
                        pick != lockPicks -> wallpaperRepository.delete(entity)
                        else -> wallpaperRepository.setLockWallpaper(entity.id)
                    }
                }
            }
        }
    }

    private val _tokens = MutableStateFlow<List<StoredToken>?>(null)

    /** Stored widget tokens, sorted by name; null until read. */
    val tokens: StateFlow<List<StoredToken>?> = _tokens.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        reloadTokens()
    }

    /** T-109: the style comes with its own accent, rounding and typeface. */
    fun setStyle(style: LauncherStyle) = save { themeSettings.setStyle(style, applyLook = true) }

    fun setCornerRadius(dp: Int) = save { themeSettings.setCornerRadius(dp) }

    fun setAccent(argb: Int?) = save { themeSettings.setAccent(argb) }

    fun useStyleAccent() = save { themeSettings.useStyleAccent() }

    /** T-111: null, the style's own face; [PhasmaTypeface.SYSTEM], the system's. */
    fun setTypeface(typeface: PhasmaTypeface?) = save { themeSettings.setTypeface(typeface) }

    /** T-112: null, the style's own widget look. */
    fun setWidgetStyle(style: WidgetCardStyle?) = save { themeSettings.setWidgetStyle(style) }
    fun setMotion(motion: com.phasma.launcher.core.theme.MotionStyle?) = save { themeSettings.setMotion(motion) }
    fun setTransition(transition: com.phasma.launcher.core.theme.StateChangeStyle?) = save { themeSettings.setTransition(transition) }

    fun setIconStyle(style: AppIconStyle?) = save { themeSettings.setIconStyle(style) }

    fun resetTheme() = save { themeSettings.reset() }

    fun setHideAppLabels(hide: Boolean) = save { homePreferences.setHideAppLabels(hide) }

    fun setPageTransition(id: String) = save { homePreferences.setPageTransition(id) }

    fun setDrawerLayout(id: String) = save { homePreferences.setDrawerLayout(id) }

    fun setHomeLayout(id: String) = save { homePreferences.setHomeLayout(id) }

    fun setFolderLayout(id: String) = save { homePreferences.setFolderLayout(id) }

    fun setBottomZoneIndicator(mode: BottomZoneIndicator) = save { bottomZoneIndicatorSettings.setMode(mode) }

    fun setParallaxEnabled(enabled: Boolean) = save { parallaxSettings.setEnabled(enabled) }

    fun setParallaxAmplitude(dp: Int) = save { parallaxSettings.setAmplitude(dp) }

    fun setParallaxPageGlide(enabled: Boolean) = save { parallaxSettings.setPageGlide(enabled) }

    /** Saves [mode] and turns the PHASMA lock screen on (the overlay service follows the mode). */
    fun setLockScreenMode(mode: LockScreenMode) {
        viewModelScope.launch {
            try {
                lockScreenManager.setMode(mode)
                lockScreenManager.enable()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Lock screen mode not saved", e)
                _messages.tryEmit("Réglage non enregistré (erreur de stockage) : réessayez")
            }
        }
    }

    /** Resets the onboarding; [onDone] runs once it is saved (the screen then goes back home). */
    fun restartOnboarding(onDone: () -> Unit) {
        viewModelScope.launch {
            if (onboardingRestarter.restart()) onDone()
            else _messages.tryEmit("Réglage non enregistré (erreur de stockage) : réessayez")
        }
    }

    /** Opt-in download of the depth model (~106 MB, or ~66 MB for MiDaS), kept going after the screen is left. */
    fun downloadDepthModel() = modelDownloadManager.startDownload()

    /** LaMa, optional (T-127): its download, kept going after the screen is left. */
    val lamaState: StateFlow<DownloadState> = lamaInpainter.state

    /** True when LaMa failed twice in a row and is set aside until [retryLama]. */
    val lamaBroken: StateFlow<Boolean> = lamaInpainter.broken

    /** True when this phone has the memory LaMa needs. */
    fun lamaFits(): Boolean = lamaInpainter.fitsThisPhone()

    fun downloadLama() = lamaInpainter.startDownload()

    fun removeLama() = lamaInpainter.remove()

    fun retryLama() = lamaInpainter.retry()

    private val _recutting = MutableStateFlow(false)

    /** True while the wallpapers in use are cut again ([recutWallpapers]). */
    val recutting: StateFlow<Boolean> = _recutting.asStateFlow()

    /** Cuts the home and lock wallpapers again, so that what is hidden is rebuilt by LaMa (T-127). */
    fun recutWallpapers() {
        if (_recutting.value) return
        _recutting.value = true
        viewModelScope.launch {
            try {
                val ids = listOfNotNull(wallpaperRepository.activeWallpaper.first()?.id, wallpaperRepository.lockWallpaper.first()?.id)
                ids.distinct().forEach { wallpaperRepository.recutDepthLayers(it) }
            } finally {
                _recutting.value = false
            }
        }
    }

    /** One refresh round of every JSON widget, as soon as the network allows. */
    fun refreshWidgetsNow() {
        apiPollingManager.refreshNow()
        _messages.tryEmit("Actualisation des widgets demandée")
    }

    /** Removes a token and its origins; the widgets that use it stop sending it. */
    fun removeToken(key: String) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { tokenRepository.removeToken(key) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Token not removed", e) // never the value
                _messages.tryEmit("Token non supprimé : réessayez")
            }
            reloadTokens()
        }
    }

    private fun reloadTokens() {
        viewModelScope.launch {
            _tokens.value = try {
                storedTokens.read()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Tokens not read", e)
                _messages.tryEmit("Tokens illisibles : la liste est vide en attendant")
                emptyList()
            }
        }
    }

    private fun save(write: suspend () -> Boolean) {
        viewModelScope.launch {
            if (!write()) _messages.tryEmit("Réglage non enregistré (erreur de stockage) : réessayez")
        }
    }

    private companion object {
        const val TAG = "Settings"
    }
}
