package com.phasma.launcher.wallpaper

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wrapper around TFLite for MiDaS depth estimation.
 *
 * Input:  RGB image resized to 256x256
 * Output: Float array 256x256 — normalized depth map [0.0–1.0]
 *
 * Inference runs on Dispatchers.IO; result delivered on Main.
 * Uses GPU Delegate when available (1-3s vs 10-30s on CPU).
 */
@Singleton
class DepthEstimator @Inject constructor(
    private val modelDownloadManager: ModelDownloadManager
) {

    companion object {
        private const val INPUT_SIZE = 256
    }

    private var isInitialized = false

    /**
     * Initialize the TFLite interpreter with the MiDaS model.
     * Must be called after the model is downloaded.
     */
    suspend fun initialize() {
        val modelPath = modelDownloadManager.getModelPath()
            ?: throw IllegalStateException("MiDaS model not available. Download it first.")

        withContext(Dispatchers.IO) {
            // TODO: Initialize TFLite Interpreter with GPU Delegate
            //  val options = Interpreter.Options()
            //  options.addDelegate(GpuDelegate())
            //  interpreter = Interpreter(File(modelPath), options)
            isInitialized = true
        }
    }

    /**
     * Estimate depth from a bitmap.
     * Returns a 256x256 float array with normalized depth values.
     */
    suspend fun estimateDepth(bitmap: Bitmap): FloatArray {
        check(isInitialized) { "DepthEstimator not initialized" }

        return withContext(Dispatchers.IO) {
            // TODO: Implement TFLite inference
            //  1. Resize bitmap to 256x256
            //  2. Convert to float array (RGB)
            //  3. Run inference
            //  4. Normalize output to [0.0, 1.0]
            FloatArray(INPUT_SIZE * INPUT_SIZE) // Placeholder
        }
    }
}
