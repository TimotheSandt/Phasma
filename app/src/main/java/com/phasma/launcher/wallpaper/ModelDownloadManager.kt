package com.phasma.launcher.wallpaper

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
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
    @ApplicationContext private val context: Context
) {

    companion object {
        private const val MODEL_FILENAME = "midas_v21_small.tflite"
        // TODO: Replace with actual download URL
        private const val MODEL_URL = "https://storage.googleapis.com/phasma-models/midas_v21_small.tflite"
    }

    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.NotStarted)
    val downloadState: Flow<DownloadState> = _downloadState.asStateFlow()

    private val modelFile: File
        get() = File(context.filesDir, MODEL_FILENAME)

    /**
     * Check if the model is already cached locally.
     */
    fun isModelAvailable(): Boolean = modelFile.exists() && modelFile.length() > 0

    /**
     * Get the path to the cached model file.
     */
    fun getModelPath(): String? = if (isModelAvailable()) modelFile.absolutePath else null

    /**
     * Download the model if not already available.
     */
    suspend fun ensureModelDownloaded() {
        if (isModelAvailable()) {
            _downloadState.value = DownloadState.Completed
            return
        }

        _downloadState.value = DownloadState.Downloading(0f)

        withContext(Dispatchers.IO) {
            try {
                // TODO: Implement actual HTTP download with progress tracking
                //  - Use OkHttpClient
                //  - Report progress via _downloadState
                //  - Save to modelFile
                _downloadState.value = DownloadState.Error("Download not yet implemented")
            } catch (e: Exception) {
                _downloadState.value = DownloadState.Error(e.message ?: "Unknown error")
            }
        }
    }
}
