package com.phasma.launcher.wallpaper

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import com.phasma.launcher.BuildConfig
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
 * A run that does not come back (the process killed for memory) leaves its attempt mark: the
 * model is then given up for this version of the app, its file removed, and the settings say so.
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
    private val brokenMark get() = File(context.filesDir, LamaModel.FILE_NAME + ".broken")
    private val attemptMark get() = File(context.filesDir, LamaModel.FILE_NAME + ".attempt")

    private val _state = MutableStateFlow<DownloadState>(DownloadState.NotStarted)

    /** Download state of the model; [DownloadState.Completed] once in place. */
    val state: StateFlow<DownloadState> = _state.asStateFlow()

    private val _broken = MutableStateFlow(false)

    /** True when LaMa could not run on this phone with this version of the app. */
    val broken: StateFlow<Boolean> = _broken.asStateFlow()

    private var interpreter: Interpreter? = null

    init {
        // A run that never came back (process killed): give the model up.
        if (attemptMark.exists()) giveUp("previous run did not finish")
        _broken.value = brokenMark.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() == BuildConfig.VERSION_CODE
        if (isInstalled()) _state.value = DownloadState.Completed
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
                    brokenMark.delete()
                    _broken.value = false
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
        attemptMark.writeText(BuildConfig.VERSION_CODE.toString())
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
            attemptMark.delete()
            LamaTensors.composite(pixels, fill, width, crop, painted)
        } catch (e: Throwable) { // OutOfMemoryError included
            Log.w(TAG, "LaMa failed, using the quick fill", e)
            giveUp(e.message ?: e.javaClass.simpleName)
            null
        }
    }

    private fun giveUp(reason: String) {
        Log.w(TAG, "LaMa given up on this phone: $reason")
        interpreter?.close()
        interpreter = null
        attemptMark.delete()
        brokenMark.writeText(BuildConfig.VERSION_CODE.toString())
        file.delete()
        _broken.value = true
        _state.value = DownloadState.NotStarted
    }
}
