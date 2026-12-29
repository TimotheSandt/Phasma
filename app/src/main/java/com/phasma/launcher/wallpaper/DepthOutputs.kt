package com.phasma.launcher.wallpaper

/**
 * Names of the files a wallpaper's depth cut writes in `filesDir/wallpapers` (T-127). Pure,
 * unit-tested.
 *
 * A first cut writes `depth_<id>.bin` and `wallpaper_<id>_layer_<n>.png`. A recut
 * ([WallpaperRepository.recutDepthLayers]) writes beside them, with its own tag before the
 * extension, so that the layers in use stay until the new ones are published (review #150).
 */
object DepthOutputs {

    /** Tag of a recut started at [millis]. */
    fun recutTag(millis: Long): String = "_r$millis"

    fun depthName(wallpaperId: Int, tag: String = ""): String = "depth_$wallpaperId$tag.bin"

    fun layerName(wallpaperId: Int, index: Int, tag: String = ""): String = "wallpaper_${wallpaperId}_layer_$index$tag.png"

    /**
     * True when the file [name] is a depth output of [wallpaperId]; with [tag], only one of that
     * recut. Never one of another wallpaper (1 is not 12).
     */
    fun belongsTo(name: String, wallpaperId: Int, tag: String? = null): Boolean {
        val ofWallpaper = name == depthName(wallpaperId) ||
            name.startsWith("depth_${wallpaperId}_") ||
            name.startsWith("wallpaper_${wallpaperId}_layer_")
        if (!ofWallpaper || tag == null) return ofWallpaper
        return name.substringBeforeLast('.').endsWith(tag)
    }

    /** Files of the previous cut ([old]) that the new one ([new]) no longer uses. */
    fun replaced(old: List<String>, new: List<String>): List<String> = old.filterNot { it in new.toSet() }
}
