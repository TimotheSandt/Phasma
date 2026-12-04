package com.phasma.launcher.wallpaper

/**
 * The depth models PHASMA can use (T-118), best first. Pure, tested on the JVM.
 *
 * Depth Anything 3 Small is the default: sharper edges and steadier depth than MiDaS v2.1 small,
 * which stays as the fallback (less memory, already downloaded by earlier versions, and used when
 * Depth Anything cannot run on the phone).
 */
enum class DepthModel(
    /** Name shown in the settings. */
    val label: String,
    /** File in the app's private storage. */
    val fileName: String,
    val download: ModelDownloader.Spec,
    /** Size of the model once in place, to tell a complete file from a partial one. */
    val installedSizeBytes: Long,
    /** Megabytes to download, as said to the user. */
    val downloadMegabytes: Int,
    val input: DepthInput,
    /** True when the output is inverse depth (bigger = closer), false for depth (bigger = farther). */
    val inverseOutput: Boolean,
    /**
     * Inference time against MiDaS on the same processor, to turn the first inference into the
     * MiDaS-calibrated score of [GpuBenchmark]. Measured on a desktop CPU (LiteRT 2.4.1, 4 threads):
     * MiDaS 142 ms, Depth Anything 3 Small 1 041 ms.
     */
    val costVsMidas: Float,
) {
    /**
     * Depth Anything 3 Small, LiteRT export of Qualcomm AI Hub (release v0.68.0, Apache 2.0 model,
     * BSD-3 export), a zip holding `depth_anything_v3.tflite`: input 518×518 RGB in [0, 1] (NHWC),
     * output 518×518 depth (bigger = farther; checked on landscapes: sky above, ground below).
     * SHA-256 of the zip computed on 2026-12-03.
     */
    DEPTH_ANYTHING_3(
        label = "Depth Anything 3",
        fileName = "depth_anything_v3_small.tflite",
        download = ModelDownloader.Spec(
            url = "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/depth_anything_v3/releases/v0.68.0/depth_anything_v3-tflite-float.zip",
            expectedSizeBytes = 105_656_926L,
            sha256Hex = "51614d4d60808df407a23b062a218a9950ee28f67b813abf25fd6629c3c5a6c3",
            archiveEntry = "depth_anything_v3-tflite-float/depth_anything_v3.tflite",
            entrySizeBytes = 139_465_496L,
        ),
        installedSizeBytes = 139_465_496L,
        downloadMegabytes = 106,
        input = DepthInput.UNIT,
        inverseOutput = false,
        costVsMidas = 7.3f,
    ),

    /**
     * MiDaS v2.1 small, official TFLite export (isl-org/MiDaS release v2_1, MIT licence).
     * 66 338 288 bytes (the spec estimated ~30 MB). Model choice: docs/QUESTIONS.md Q-04.
     * SHA-256 computed from the release asset on 2026-11-30.
     */
    MIDAS_SMALL(
        label = "MiDaS",
        fileName = "midas_v21_small.tflite",
        download = ModelDownloader.Spec(
            url = "https://github.com/isl-org/MiDaS/releases/download/v2_1/model_opt.tflite",
            expectedSizeBytes = 66_338_288L,
            sha256Hex = "93d871071edff1218973ce25ee27ce95ccd20450c70a55e1b89efa3f5a772cdd",
        ),
        installedSizeBytes = 66_338_288L,
        downloadMegabytes = 66,
        input = DepthInput.IMAGENET,
        inverseOutput = true,
        costVsMidas = 1f,
    );

    companion object {
        /** Below this much memory, Depth Anything (about 0.5 GB while it runs) is not tried. */
        const val MIN_MEMORY_FOR_DEPTH_ANYTHING = 3L * 1024 * 1024 * 1024

        /**
         * The model to download: Depth Anything, unless the phone is short of memory or it already
         * failed to run here ([broken]); then MiDaS.
         */
        fun preferred(totalMemoryBytes: Long, lowRamDevice: Boolean, broken: Set<DepthModel>): DepthModel =
            DEPTH_ANYTHING_3.takeIf {
                it !in broken && !lowRamDevice && totalMemoryBytes >= MIN_MEMORY_FOR_DEPTH_ANYTHING
            } ?: MIDAS_SMALL

        /** The model to run: the first one in place that did not fail here, best first. */
        fun usable(installed: Set<DepthModel>, broken: Set<DepthModel>): DepthModel? =
            entries.firstOrNull { it in installed && it !in broken }

        /** Score of [GpuBenchmark] (MiDaS milliseconds) from an inference of [model] lasting [durationMs]. */
        fun midasEquivalentMillis(model: DepthModel, durationMs: Long): Long = (durationMs / model.costVsMidas).toLong()
    }
}

/** How a model wants its pixels. */
enum class DepthInput {
    /** `(channel / 255 - mean) / std` with the ImageNet mean and std (MiDaS). */
    IMAGENET,

    /** `channel / 255`, the model normalizes itself (Depth Anything export). */
    UNIT,
}

/**
 * When a depth model that failed on this phone is given up on (T-118). Pure, tested on the JVM.
 *
 * One failure may be passing (memory short for a moment, a driver hiccup): the model is dropped
 * only after [STRIKES] failures in a row, and only for the version of the app that saw them, so a
 * new version (new LiteRT) tries it again. MiDaS, the last resort, is never dropped.
 */
object DepthFailures {
    /** Failures in a row, with no success in between, before a model is given up. */
    const val STRIKES = 2

    /** True when [model], after [failuresInARow] failures in a row, is not tried again. */
    fun giveUp(model: DepthModel, failuresInARow: Int): Boolean =
        model != DepthModel.MIDAS_SMALL && failuresInARow >= STRIKES

    /**
     * True when a "broken" mark written by app version [markVersion] (null: unreadable) still
     * holds in [currentVersion].
     */
    fun stillBroken(markVersion: Int?, currentVersion: Int): Boolean = markVersion == currentVersion

    /**
     * True when [model] is not used: given up by this version ([markVersion]), or with
     * [failuresInARow] attempts never followed by a success (a crash or a kill of the process
     * counts, the attempt being written before the inference).
     */
    fun isBroken(model: DepthModel, markVersion: Int?, currentVersion: Int, failuresInARow: Int): Boolean =
        stillBroken(markVersion, currentVersion) || giveUp(model, failuresInARow)
}
