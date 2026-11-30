package com.phasma.launcher.wallpaper

import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wrapper around TFLite for MiDaS depth estimation (T-24).
 *
 * Input:  RGB image resized to the model's input size (256×256 for MiDaS v2.1 small),
 *         float32, normalized with the ImageNet mean / std.
 * Output: Float array of [MidasTensors.OUTPUT_SIZE]² values in [0, 1], **0 = nearest, 1 = farthest**
 *         (the convention LayerSplitter expects; MiDaS itself outputs inverse depth).
 *
 * Inference runs on Dispatchers.Default. GPU delegate when the device supports it, CPU otherwise.
 * The input size is read from the model; the output must be OUTPUT_SIZE² (checked).
 */
@Singleton
class DepthEstimator @Inject constructor(
    private val modelDownloadManager: ModelDownloadManager
) {

    private companion object {
        const val TAG = "DepthEstimator"
    }

    private val lock = Mutex()
    private var interpreter: Interpreter? = null
    private var gpuDelegate: GpuDelegate? = null

    /**
     * Initialize the TFLite interpreter with the MiDaS model.
     * Must be called after the model is downloaded. Idempotent.
     */
    suspend fun initialize() = lock.withLock {
        if (interpreter != null) return@withLock
        val modelPath = modelDownloadManager.getModelPath()
            ?: throw IllegalStateException("MiDaS model not available. Download it first.")

        withContext(Dispatchers.IO) {
            val modelFile = File(modelPath)
            interpreter = createGpuInterpreter(modelFile) ?: Interpreter(
                modelFile,
                Interpreter.Options().setNumThreads(Runtime.getRuntime().availableProcessors().coerceAtMost(4)),
            )
        }
    }

    private fun createGpuInterpreter(modelFile: File): Interpreter? = try {
        val compatibility = CompatibilityList()
        if (!compatibility.isDelegateSupportedOnThisDevice) {
            null
        } else {
            val delegate = GpuDelegate(compatibility.bestOptionsForThisDevice)
            Interpreter(modelFile, Interpreter.Options().addDelegate(delegate)).also { gpuDelegate = delegate }
        }
    } catch (e: Throwable) {
        // Some GPUs/drivers reject the graph at init: fall back to CPU.
        Log.w(TAG, "GPU delegate unavailable, using CPU", e)
        gpuDelegate?.close()
        gpuDelegate = null
        null
    }

    /**
     * Estimate depth from a bitmap.
     * Returns a square float array (side = model output size) with normalized depth, 0 = nearest.
     */
    suspend fun estimateDepth(bitmap: Bitmap): FloatArray = lock.withLock {
        val tflite = checkNotNull(interpreter) { "DepthEstimator not initialized" }

        withContext(Dispatchers.Default) {
            val inputShape = tflite.getInputTensor(0).shape() // [1, H, W, 3]
            val inputHeight = inputShape[1]
            val inputWidth = inputShape[2]
            val outputShape = tflite.getOutputTensor(0).shape() // [1, H, W] or [1, H, W, 1]
            val outputSize = outputShape[1] * outputShape[2]
            // LayerSplitter reads the map as OUTPUT_SIZE × OUTPUT_SIZE.
            check(outputShape[1] == MidasTensors.OUTPUT_SIZE && outputShape[2] == MidasTensors.OUTPUT_SIZE) {
                "Unsupported MiDaS output shape ${outputShape.contentToString()}"
            }

            val scaled = Bitmap.createScaledBitmap(bitmap, inputWidth, inputHeight, true)
            val pixels = IntArray(inputWidth * inputHeight)
            scaled.getPixels(pixels, 0, inputWidth, 0, 0, inputWidth, inputHeight)
            if (scaled !== bitmap) scaled.recycle()

            val input = ByteBuffer.allocateDirect(pixels.size * 3 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
            input.asFloatBuffer().put(MidasTensors.toNormalizedRgb(pixels))
            val output = ByteBuffer.allocateDirect(outputSize * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())

            tflite.run(input, output)

            output.rewind()
            val raw = FloatArray(outputSize).also { output.asFloatBuffer().get(it) }
            MidasTensors.inverseDepthToNormalizedDepth(raw)
        }
    }

    /** Release the interpreter (and GPU delegate). It is recreated by the next [initialize]. */
    suspend fun close() = lock.withLock {
        interpreter?.close()
        interpreter = null
        gpuDelegate?.close()
        gpuDelegate = null
    }
}

/** Pure tensor conversions for MiDaS, kept apart so they are unit-tested on the JVM. */
object MidasTensors {

    /** Output side the rest of the pipeline (LayerSplitter) assumes. */
    const val OUTPUT_SIZE = 256

    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    /** ARGB pixels → interleaved RGB floats, `(channel / 255 - mean) / std` (ImageNet). */
    fun toNormalizedRgb(argbPixels: IntArray): FloatArray {
        val out = FloatArray(argbPixels.size * 3)
        argbPixels.forEachIndexed { i, pixel ->
            val r = (pixel shr 16 and 0xFF) / 255f
            val g = (pixel shr 8 and 0xFF) / 255f
            val b = (pixel and 0xFF) / 255f
            out[i * 3] = (r - MEAN[0]) / STD[0]
            out[i * 3 + 1] = (g - MEAN[1]) / STD[1]
            out[i * 3 + 2] = (b - MEAN[2]) / STD[2]
        }
        return out
    }

    /**
     * MiDaS outputs relative *inverse* depth (bigger = closer). Min-max normalize and flip so that
     * 0 = nearest and 1 = farthest. A flat map (no depth information) becomes all zeros.
     * Non-finite values are treated as the farthest.
     */
    fun inverseDepthToNormalizedDepth(raw: FloatArray): FloatArray {
        var min = Float.POSITIVE_INFINITY
        var max = Float.NEGATIVE_INFINITY
        for (v in raw) if (v.isFinite()) {
            if (v < min) min = v
            if (v > max) max = v
        }
        val range = max - min
        if (!range.isFinite() || range <= 0f) return FloatArray(raw.size)
        return FloatArray(raw.size) { i ->
            val v = raw[i]
            if (v.isFinite()) 1f - (v - min) / range else 1f
        }
    }
}
