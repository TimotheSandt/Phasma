package com.phasma.launcher.wallpaper

import android.content.Context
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
 * Download state for the MiDaS model.
 */
sealed class DownloadState {
    data object NotStarted : DownloadState()
    data class Downloading(val progress: Float) : DownloadState()  // 0.0 to 1.0
    data object Completed : DownloadState()
    data class Error(val message: String) : DownloadState()
}

/**
 * Manages downloading the MiDaS TFLite model (~30MB) at first launch.
 *
 * Flow:
 *  1. Check local cache for existing model
 *  2. If absent, start download with progress reporting
 *  3. Onboarding UI observes the Flow<DownloadState> for progress bar
 *  4. If no network, feature is disabled; user can retry from Settings
 */
@Singleton
class ModelDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient,
) {

    companion object {
        private const val MODEL_FILENAME = "midas_v21_small.tflite"

        /**
         * MiDaS v2.1 small, official TFLite export (isl-org/MiDaS release v2_1, MIT licence).
         * 66 338 288 bytes (the spec estimated ~30 MB). Model choice: docs/QUESTIONS.md Q-04.
         * SHA-256 computed from the release asset on 2026-11-30.
         */
        val MODEL = ModelDownloader.Spec(
            url = "https://github.com/isl-org/MiDaS/releases/download/v2_1/model_opt.tflite",
            expectedSizeBytes = 66_338_288L,
            sha256Hex = "93d871071edff1218973ce25ee27ce95ccd20450c70a55e1b89efa3f5a772cdd",
        )
    }

    // The shared client logs bodies (NetworkModule): never stream a 66 MB model through that.
    private val downloader = ModelDownloader(
        okHttpClient.newBuilder().apply { interceptors().clear() }.build()
    )

    /** One download at a time: concurrent callers would share the same `.part` file. */
    private val downloadMutex = Mutex()

    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.NotStarted)
    val downloadState: StateFlow<DownloadState> = _downloadState.asStateFlow()

    private val modelFile: File
        get() = File(context.filesDir, MODEL_FILENAME)

    init {
        // A model downloaded in a previous session is reported as ready right away.
        if (isModelAvailable()) _downloadState.value = DownloadState.Completed
    }

    /**
     * Check if the model is already cached locally.
     */
    fun isModelAvailable(): Boolean =
        modelFile.exists() && (MODEL.expectedSizeBytes?.let { modelFile.length() == it } ?: (modelFile.length() > 0))

    /**
     * Get the path to the cached model file.
     */
    fun getModelPath(): String? = if (isModelAvailable()) modelFile.absolutePath else null

    /** Downloads outside any screen (settings, T-64): leaving the screen does not cancel it. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Starts [ensureModelDownloaded] in the manager's own scope; progress in [downloadState]. */
    fun startDownload() {
        scope.launch { ensureModelDownloaded() }
    }

    /**
     * Download the model if not already available.
     */
    suspend fun ensureModelDownloaded() = downloadMutex.withLock {
        // Checked under the lock: a second caller reuses the model the first one published.
        if (isModelAvailable()) {
            _downloadState.value = DownloadState.Completed
            return@withLock
        }

        _downloadState.value = DownloadState.Downloading(0f)

        // try/catch around withContext: a cancellation before the IO block even starts
        // must also reset the state, otherwise the UI would stay on "Downloading 0 %".
        try {
            withContext(Dispatchers.IO) {
                downloader.download(MODEL, modelFile) { progress ->
                    if (progress >= 0f) _downloadState.value = DownloadState.Downloading(progress)
                }
            }
            _downloadState.value = DownloadState.Completed
        } catch (e: CancellationException) {
            _downloadState.value = DownloadState.NotStarted
            throw e
        } catch (e: Exception) {
            _downloadState.value = DownloadState.Error(e.message ?: "Unknown error")
        }
    }
}
