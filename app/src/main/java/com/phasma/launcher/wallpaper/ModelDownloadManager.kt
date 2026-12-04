package com.phasma.launcher.wallpaper

import android.app.ActivityManager
import android.content.Context
import com.phasma.launcher.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Download state of the depth model.
 */
sealed class DownloadState {
    data object NotStarted : DownloadState()
    data class Downloading(val progress: Float) : DownloadState()  // 0.0 to 1.0
    data object Completed : DownloadState()
    data class Error(val message: String) : DownloadState()
}

/**
 * Manages the depth models (T-24, T-118): Depth Anything 3 Small (~106 MB) by default, MiDaS v2.1
 * small (~66 MB) as the fallback ([DepthModel]).
 *
 * Flow:
 *  1. A usable model already in place is used (an earlier MiDaS keeps working).
 *  2. If none, the preferred one is downloaded with progress reporting ([downloadState]).
 *  3. The settings can fetch the preferred one when another is in use ([canUpgrade]).
 *  4. A model that fails twice in a row on the phone ([DepthFailures]) is marked broken for this
 *     version of the app: its file is removed and the next one is fetched. Once the best model has worked, the others are removed (storage).
 */
@Singleton
class ModelDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient,
) {

    // The shared client logs bodies (NetworkModule): never stream a 100 MB model through that.
    private val downloader = ModelDownloader(
        okHttpClient.newBuilder().apply { interceptors().clear() }.build()
    )

    /** One download at a time: concurrent callers would share the same `.part` file. */
    private val downloadMutex = Mutex()

    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.NotStarted)
    val downloadState: StateFlow<DownloadState> = _downloadState.asStateFlow()

    private val _activeModel = MutableStateFlow<DepthModel?>(null)

    /** Model the next wallpapers are cut with; null without any. */
    val activeModel: StateFlow<DepthModel?> = _activeModel.asStateFlow()

    private val _upgradeError = MutableStateFlow<String?>(null)

    /** Why the last download of a better model failed while another one stayed in use; null otherwise. */
    val upgradeError: StateFlow<String?> = _upgradeError.asStateFlow()

    private fun fileOf(model: DepthModel) = File(context.filesDir, model.fileName)

    private fun brokenMark(model: DepthModel) = File(context.filesDir, model.fileName + ".broken")

    private fun failureCount(model: DepthModel) = File(context.filesDir, model.fileName + ".failures")

    private fun readNumber(file: File): Int? = file.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull()

    init {
        // A model downloaded in a previous session is reported as ready right away.
        refresh()
    }

    private fun refresh() {
        val usable = usableModel()?.first
        _activeModel.value = usable
        if (usable != null) _downloadState.value = DownloadState.Completed
    }

    /** Models whose complete file is in place. */
    fun installed(): Set<DepthModel> =
        DepthModel.entries.filterTo(HashSet()) { fileOf(it).let { f -> f.exists() && f.length() == it.installedSizeBytes } }

    /** Models given up on this phone by this version of the app ([DepthFailures]), kept across launches. */
    fun broken(): Set<DepthModel> = DepthModel.entries.filterTo(HashSet()) {
        DepthFailures.isBroken(it, readNumber(brokenMark(it)), BuildConfig.VERSION_CODE, readNumber(failureCount(it)) ?: 0)
    }

    /**
     * An inference of [model] starts: it counts as a failure until [recordSuccess], so that an
     * out-of-memory crash or a kill of the process counts too.
     */
    fun recordAttempt(model: DepthModel) {
        if (model == DepthModel.MIDAS_SMALL) return
        failureCount(model).writeText(((readNumber(failureCount(model)) ?: 0) + 1).toString())
    }

    /**
     * [model] failed to load or run; [counted] when [recordAttempt] already counted it. Returns true
     * when it is given up ([DepthFailures.giveUp]): then [markBroken] has run. Otherwise the next
     * wallpaper tries it again.
     */
    fun recordFailure(model: DepthModel, counted: Boolean = false): Boolean {
        val failures = (readNumber(failureCount(model)) ?: 0) + if (counted) 0 else 1
        if (!DepthFailures.giveUp(model, failures)) {
            failureCount(model).writeText(failures.toString())
            return false
        }
        failureCount(model).delete()
        markBroken(model)
        return true
    }

    /** [model] ran: its failures in a row start again from zero. */
    fun recordSuccess(model: DepthModel) {
        failureCount(model).delete()
    }

    /** The model worth downloading on this phone ([DepthModel.preferred]). */
    fun preferredModel(): DepthModel {
        val activity = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo().also { activity?.getMemoryInfo(it) }
        return DepthModel.preferred(memory.totalMem, activity?.isLowRamDevice ?: true, broken())
    }

    /** The model to run and its path, or null. */
    fun usableModel(): Pair<DepthModel, String>? =
        DepthModel.usable(installed(), broken())?.let { it to fileOf(it).absolutePath }

    /**
     * Check if a model is already cached locally.
     */
    fun isModelAvailable(): Boolean = usableModel() != null

    /**
     * Get the path to the cached model file.
     */
    fun getModelPath(): String? = usableModel()?.second

    /** A better model than the one in use can be fetched (offered by the settings). */
    fun canUpgrade(): Boolean = preferredModel().let { it !in installed() && it != _activeModel.value }

    /** Megabytes the next download weighs, for the messages. */
    fun downloadMegabytes(): Int = preferredModel().downloadMegabytes

    /**
     * [model] cannot run on this phone (T-118): it is not used again, its file is removed, and the
     * next model is fetched if none is in place.
     */
    fun markBroken(model: DepthModel) {
        brokenMark(model).writeText(BuildConfig.VERSION_CODE.toString())
        fileOf(model).delete()
        _activeModel.value = usableModel()?.first
        if (_activeModel.value == null) {
            _downloadState.value = DownloadState.NotStarted
            startDownload()
        }
    }

    /** [model] worked: the other models are removed, they would only take room. */
    fun keepOnly(model: DepthModel) {
        if (model != DepthModel.entries.first { it !in broken() }) return // a better one may still come
        DepthModel.entries.filter { it != model }.forEach { fileOf(it).delete() }
    }

    /** Downloads outside any screen (settings, T-64): leaving the screen does not cancel it. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Fetches the preferred model in the manager's own scope (settings button, fallback), even
     * when another one is in place; progress in [downloadState].
     */
    fun startDownload() {
        scope.launch { download(preferredModel()) }
    }

    /**
     * Download a model if none is usable yet.
     */
    suspend fun ensureModelDownloaded() {
        if (isModelAvailable()) {
            _downloadState.value = DownloadState.Completed
            return
        }
        download(preferredModel())
    }

    private suspend fun download(model: DepthModel) = downloadMutex.withLock {
        // Checked under the lock: a second caller reuses the model the first one published.
        if (model in installed()) {
            refresh()
            return@withLock
        }

        _downloadState.value = DownloadState.Downloading(0f)
        _upgradeError.value = null

        // try/catch around withContext: a cancellation before the IO block even starts
        // must also reset the state, otherwise the UI would stay on "Downloading 0 %".
        try {
            withContext(Dispatchers.IO) {
                downloader.download(model.download, fileOf(model)) { progress ->
                    if (progress >= 0f) _downloadState.value = DownloadState.Downloading(progress)
                }
            }
            refresh()
        } catch (e: CancellationException) {
            _downloadState.value = if (isModelAvailable()) DownloadState.Completed else DownloadState.NotStarted
            throw e
        } catch (e: Exception) {
            val message = e.message ?: "Unknown error"
            if (isModelAvailable()) {
                // A failed upgrade leaves the model in use as it was; the settings say why.
                _upgradeError.value = message
                _downloadState.value = DownloadState.Completed
            } else {
                _downloadState.value = DownloadState.Error(message)
            }
        }
    }
}
