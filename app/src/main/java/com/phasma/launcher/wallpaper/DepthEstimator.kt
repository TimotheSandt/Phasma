package com.phasma.launcher.wallpaper

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wrapper around TFLite for depth estimation (T-24, T-118): Depth Anything 3 Small, else MiDaS
 * v2.1 small ([DepthModel]), whichever [ModelDownloadManager.usableModel] gives.
 *
 * Input:  RGB image resized to the model's input size (read from the model), float32, normalized
 *         as the model wants ([DepthModel.input]).
 * Output: Float array of [MidasTensors.OUTPUT_SIZE]² values in [0, 1], **0 = nearest, 1 = farthest**
 *         (the convention LayerSplitter expects), resampled from the model's own output size.
 *
 * All TFLite work (creation, inference, close) runs on one dedicated thread: the GPU delegate binds
 * its EGL context to the thread that created it. GPU delegate when supported, CPU otherwise.
 * A Depth Anything that cannot be built or run here, even on the CPU, is reported to the manager
 * ([ModelDownloadManager.markBroken]), which falls back to MiDaS.
 */
@Singleton
class DepthEstimator @Inject constructor(
    private val modelDownloadManager: ModelDownloadManager
) {

    private companion object {
        const val TAG = "DepthEstimator"
    }

    private val lock = Mutex()

    /** Single thread shared by every TFLite call (see class doc). Lives as long as this singleton. */
    private val tfliteThread = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "phasma-tflite").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private var interpreter: Interpreter? = null
    private var model: DepthModel? = null
    private var modelFile: File? = null
    private var gpuDelegate: GpuDelegate? = null

    /** Duration of the last inference itself (lock wait excluded), in ms; null before the first one. */
    @Volatile
    var lastInferenceDurationMs: Long? = null
        private set

    /** Model of the last inference, to read [lastInferenceDurationMs] against MiDaS. */
    @Volatile
    var lastModel: DepthModel? = null
        private set

    /**
     * Initialize the TFLite interpreter with the best usable model.
     * Must be called after a model is downloaded. Idempotent while that model stays the best.
     */
    suspend fun initialize() = lock.withLock {
        val (wanted, path) = modelDownloadManager.usableModel()
            ?: throw IllegalStateException("No depth model available. Download it first.")
        if (interpreter != null && model == wanted) return@withLock
        withContext(tfliteThread) {
            release()
            val file = File(path)
            try {
                interpreter = createGpuInterpreter(file) ?: createCpuInterpreter(file)
            } catch (e: Throwable) { // OutOfMemoryError included
                giveUp(wanted, e)
            }
            model = wanted
            modelFile = file
        }
    }

    /**
     * [model] failed: the manager counts it and falls back to another model after repeated
     * failures ([DepthFailures]); the caller sees [e]. A cancellation is not a failure.
     */
    private fun giveUp(model: DepthModel, e: Throwable, counted: Boolean = false): Nothing {
        if (e is CancellationException) throw e
        if (model != DepthModel.MIDAS_SMALL) {
            val dropped = modelDownloadManager.recordFailure(model, counted)
            Log.w(TAG, if (dropped) "${model.label} cannot run on this device, falling back" else "${model.label} failed, tried again next time", e)
        }
        throw e
    }

    private fun createCpuInterpreter(file: File) = Interpreter(
        file,
        Interpreter.Options().setNumThreads(Runtime.getRuntime().availableProcessors().coerceAtMost(4)),
    )

    private fun createGpuInterpreter(modelFile: File): Interpreter? {
        var delegate: GpuDelegate? = null
        return try {
            val options = CompatibilityList().use { compatibility ->
                if (!compatibility.isDelegateSupportedOnThisDevice) return null
                compatibility.bestOptionsForThisDevice
            }
            delegate = GpuDelegate(options)
            Interpreter(modelFile, Interpreter.Options().addDelegate(delegate)).also {
                gpuDelegate = delegate // owned only once the interpreter exists
            }
        } catch (e: Throwable) {
            // Some GPUs/drivers reject the graph at init: release the delegate and fall back to CPU.
            Log.w(TAG, "GPU delegate unavailable, using CPU", e)
            delegate?.close()
            null
        }
    }

    /**
     * Estimate depth from a bitmap.
     * Returns a square float array ([MidasTensors.OUTPUT_SIZE]²) with normalized depth, 0 = nearest.
     */
    suspend fun estimateDepth(bitmap: Bitmap): FloatArray = lock.withLock {
        var tflite = checkNotNull(interpreter) { "DepthEstimator not initialized" }
        val current = checkNotNull(model)

        withContext(tfliteThread) {
            val inputShape = tflite.getInputTensor(0).shape() // [1, H, W, 3]
            val inputHeight = inputShape[1]
            val inputWidth = inputShape[2]
            // [1, H, W], [1, H, W, 1] (MiDaS, Depth Anything) or [1, 1, H, W].
            val outputShape = tflite.getOutputTensor(0).shape()
            val (outputHeight, outputWidth) = DepthOutputShape.sideOf(outputShape)
                ?: error("Unsupported depth output shape ${outputShape.contentToString()}")
            val outputSize = outputHeight * outputWidth

            val scaled = Bitmap.createScaledBitmap(bitmap, inputWidth, inputHeight, true)
            val pixels = IntArray(inputWidth * inputHeight)
            scaled.getPixels(pixels, 0, inputWidth, 0, 0, inputWidth, inputHeight)
            if (scaled !== bitmap) scaled.recycle()

            val input = ByteBuffer.allocateDirect(pixels.size * 3 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
            input.asFloatBuffer().put(MidasTensors.toInput(pixels, current.input))
            val output = ByteBuffer.allocateDirect(outputSize * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())

            modelDownloadManager.recordAttempt(current)
            val start = SystemClock.elapsedRealtime()
            try {
                tflite.run(input, output)
            } catch (e: Throwable) { // OutOfMemoryError included
                // A GPU interpreter that initialised fine can still fail at run time (driver):
                // switch to CPU for good and retry once. A CPU failure is not retried.
                if (gpuDelegate == null) {
                    release()
                    giveUp(current, e, counted = true)
                }
                Log.w(TAG, "GPU inference failed, falling back to CPU", e)
                interpreter = null // if the CPU interpreter cannot be built, initialize() rebuilds later
                tflite.close()
                gpuDelegate?.close()
                gpuDelegate = null
                tflite = try {
                    createCpuInterpreter(checkNotNull(modelFile))
                } catch (cpu: Throwable) {
                    giveUp(current, cpu, counted = true)
                }
                interpreter = tflite
                input.rewind()
                output.clear()
                try {
                    tflite.run(input, output)
                } catch (cpu: Throwable) {
                    release()
                    giveUp(current, cpu, counted = true)
                }
            }
            lastInferenceDurationMs = SystemClock.elapsedRealtime() - start
            lastModel = current
            modelDownloadManager.recordSuccess(current)

            output.rewind()
            val raw = FloatArray(outputSize).also { output.asFloatBuffer().get(it) }
            MidasTensors.toNormalizedDepth(MidasTensors.resample(raw, outputWidth, outputHeight), current.inverseOutput)
        }
    }

    /** Closes the interpreter and its delegate; must run on [tfliteThread]. */
    private fun release() {
        interpreter?.close()
        interpreter = null
        gpuDelegate?.close()
        gpuDelegate = null
        model = null
    }

    /** Release the interpreter (and GPU delegate). It is recreated by the next [initialize]. */
    suspend fun close() = lock.withLock {
        withContext(tfliteThread) { release() }
    }
}

/** Height and width of a depth output tensor (T-118). Pure. */
object DepthOutputShape {
    /** `[1, H, W]`, `[1, H, W, 1]` or `[1, 1, H, W]` → (H, W); anything else → null. */
    fun sideOf(shape: IntArray): Pair<Int, Int>? = when {
        shape.size == 3 && shape[0] == 1 -> shape[1] to shape[2]
        shape.size == 4 && shape[0] == 1 && shape[3] == 1 -> shape[1] to shape[2]
        shape.size == 4 && shape[0] == 1 && shape[1] == 1 -> shape[2] to shape[3]
        else -> null
    }?.takeIf { (h, w) -> h > 0 && w > 0 }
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
        if (!range.isFinite() || range <= 0f) {
            return FloatArray(raw.size) { i -> if (raw[i].isFinite()) 0f else 1f }
        }
        return FloatArray(raw.size) { i ->
            val v = raw[i]
            if (v.isFinite()) 1f - (v - min) / range else 1f
        }
    }

    /** ARGB pixels → interleaved RGB floats as [input] wants them (T-118). */
    fun toInput(argbPixels: IntArray, input: DepthInput): FloatArray = when (input) {
        DepthInput.IMAGENET -> toNormalizedRgb(argbPixels)
        DepthInput.UNIT -> FloatArray(argbPixels.size * 3).also { out ->
            argbPixels.forEachIndexed { i, pixel ->
                out[i * 3] = (pixel shr 16 and 0xFF) / 255f
                out[i * 3 + 1] = (pixel shr 8 and 0xFF) / 255f
                out[i * 3 + 2] = (pixel and 0xFF) / 255f
            }
        }
    }

    /**
     * Raw output → 0 = nearest, 1 = farthest: flipped for inverse depth (MiDaS), kept for depth
     * (Depth Anything, T-118). Same handling of flat maps and non-finite values.
     */
    fun toNormalizedDepth(raw: FloatArray, inverse: Boolean): FloatArray {
        if (inverse) return inverseDepthToNormalizedDepth(raw)
        // Depth is inverse depth negated, as far as min-max normalization is concerned.
        return inverseDepthToNormalizedDepth(FloatArray(raw.size) { i -> if (raw[i].isFinite()) -raw[i] else raw[i] })
    }

    /**
     * Bilinear resampling of a [width] × [height] map to [side] × [side] (pixel centres aligned):
     * the rest of the pipeline reads [OUTPUT_SIZE]², whatever the model gives (T-118).
     */
    fun resample(map: FloatArray, width: Int, height: Int, side: Int = OUTPUT_SIZE): FloatArray {
        require(map.size == width * height) { "map is not $width × $height" }
        if (width == side && height == side) return map
        val out = FloatArray(side * side)
        for (y in 0 until side) {
            val sy = ((y + 0.5f) * height / side - 0.5f).coerceIn(0f, (height - 1).toFloat())
            val y0 = sy.toInt()
            val y1 = (y0 + 1).coerceAtMost(height - 1)
            val fy = sy - y0
            for (x in 0 until side) {
                val sx = ((x + 0.5f) * width / side - 0.5f).coerceIn(0f, (width - 1).toFloat())
                val x0 = sx.toInt()
                val x1 = (x0 + 1).coerceAtMost(width - 1)
                val fx = sx - x0
                val top = map[y0 * width + x0] * (1 - fx) + map[y0 * width + x1] * fx
                val bottom = map[y1 * width + x0] * (1 - fx) + map[y1 * width + x1] * fx
                out[y * side + x] = top * (1 - fy) + bottom * fy
            }
        }
        return out
    }
}
