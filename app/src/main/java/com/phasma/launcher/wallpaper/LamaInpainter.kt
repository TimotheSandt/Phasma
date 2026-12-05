package com.phasma.launcher.wallpaper

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LaMa, optional (T-127, Q-05): downloaded only from the settings, then used by
 * [InpaintingEngine] to rebuild what nearer layers hide. Without it, or when it cannot run here,
 * the quick [PyramidFill] does the job as before.
 *
 * A run counts as a failure until it ends well, so that a process killed in the middle counts
 * too. After [LamaModel.STRIKES] failures in a row LaMa is set aside: its file stays, the
 * settings say so and offer to try again (review #150: a launcher is often killed for other
 * reasons, and 170 MB are not downloaded again for that).
 */
@Singleton
class LamaInpainter @Inject constructor(
    @ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient,
) {
    private companion object {
        const val TAG = "LamaInpainter"
    }

    // The shared client logs bodies (NetworkModule): never stream a 170 MB model through that.
    private val downloader = ModelDownloader(okHttpClient.newBuilder().apply { interceptors().clear() }.build())
    private val downloadMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val file get() = File(context.filesDir, LamaModel.FILE_NAME)
    private val failureCount get() = File(context.filesDir, LamaModel.FILE_NAME + ".failures")

    private val _state = MutableStateFlow<DownloadState>(DownloadState.NotStarted)

    /** Download state of the model; [DownloadState.Completed] once in place. */
    val state: StateFlow<DownloadState> = _state.asStateFlow()

    private val _broken = MutableStateFlow(false)

    /** True when LaMa failed [LamaModel.STRIKES] times in a row: set aside until [retry]. */
    val broken: StateFlow<Boolean> = _broken.asStateFlow()

    private var interpreter: Interpreter? = null

    init {
        _broken.value = LamaModel.setAside(failures())
        if (isInstalled()) _state.value = DownloadState.Completed
    }

    private fun failures(): Int = failureCount.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0

    /** Gives LaMa another chance after it was set aside (settings). */
    fun retry() {
        failureCount.delete()
        _broken.value = false
    }

    /** Frees the model's memory (about 0.6 GB) once a wallpaper is cut (review #150). */
    @Synchronized
    fun release() {
        interpreter?.close()
        interpreter = null
    }

    /** True when this phone has the memory LaMa needs (otherwise the settings do not offer it). */
    fun fitsThisPhone(): Boolean {
        val activity = context.getSystemService(ActivityManager::class.java) ?: return false
        val memory = ActivityManager.MemoryInfo().also { activity.getMemoryInfo(it) }
        return LamaModel.fits(memory.totalMem, activity.isLowRamDevice)
    }

    fun isInstalled(): Boolean = file.let { it.exists() && it.length() == LamaModel.INSTALLED_SIZE_BYTES }

    /** True when the next wallpapers are filled by LaMa. */
    fun isUsable(): Boolean = isInstalled() && !_broken.value

    /** Downloads the model in the background (settings button); leaving the screen does not stop it. */
    fun startDownload() {
        scope.launch {
            downloadMutex.withLock {
                if (isInstalled()) {
                    _state.value = DownloadState.Completed
                    return@withLock
                }
                _state.value = DownloadState.Downloading(0f)
                try {
                    downloader.download(LamaModel.download, file) { progress ->
                        if (progress >= 0f) _state.value = DownloadState.Downloading(progress)
                    }
                    retry()
                    _state.value = DownloadState.Completed
                } catch (e: CancellationException) {
                    _state.value = DownloadState.NotStarted
                    throw e
                } catch (e: Exception) {
                    _state.value = DownloadState.Error(e.message ?: "Erreur inconnue")
                }
            }
        }
    }

    /** Removes the model (settings): the quick fill comes back for the next wallpapers. */
    @Synchronized
    fun remove() {
        interpreter?.close()
        interpreter = null
        file.delete()
        retry() // a new download starts with a clean slate (review #150)
        _state.value = DownloadState.NotStarted
    }

    /**
     * [pixels] (ARGB, [width] × [height]) with the pixels of [fill] rebuilt by LaMa from
     * [contextPixels] (the whole image, the layer's surroundings), or null when LaMa is not
     * usable or fails (the caller then uses the quick fill).
     */
    @Synchronized
    fun inpaint(pixels: IntArray, contextPixels: IntArray, width: Int, height: Int, fill: BooleanArray): IntArray? {
        if (!isUsable()) return null
        val crop = LamaTensors.cropAround(fill, width, height) ?: return pixels
        // Counted as a failure until it ends well: a process killed meanwhile counts too.
        val failuresBefore = failures()
        failureCount.writeText((failuresBefore + 1).toString())
        return try {
            val tflite = interpreter ?: Interpreter(
                file,
                Interpreter.Options().setNumThreads(Runtime.getRuntime().availableProcessors().coerceAtMost(4)),
            ).also { interpreter = it }
            val (image, mask) = LamaTensors.toInputs(contextPixels, fill, width, crop)
            val inputs = Array<Any>(tflite.inputTensorCount) { index ->
                // The image has three channels, the mask one (zip's metadata.json).
                val values = if (tflite.getInputTensor(index).shape().last() == 3) image else mask
                ByteBuffer.allocateDirect(values.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
                    .apply { asFloatBuffer().put(values) }
            }
            val output = ByteBuffer.allocateDirect(LamaModel.SIDE * LamaModel.SIDE * 3 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
            tflite.runForMultipleInputsOutputs(inputs, mapOf(0 to output))
            val painted = FloatArray(LamaModel.SIDE * LamaModel.SIDE * 3).also { output.rewind(); output.asFloatBuffer().get(it) }
            failureCount.delete()
            LamaTensors.composite(pixels, fill, width, crop, painted)
        } catch (e: Throwable) { // OutOfMemoryError included
            Log.w(TAG, "LaMa failed (${failuresBefore + 1} in a row), using the quick fill", e)
            release()
            _broken.value = LamaModel.setAside(failuresBefore + 1)
            null
        }
    }
}
