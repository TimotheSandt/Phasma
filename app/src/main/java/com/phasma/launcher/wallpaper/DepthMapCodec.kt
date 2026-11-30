package com.phasma.launcher.wallpaper

import java.io.InputStream
import java.io.OutputStream

/**
 * Binary (de)serialization of a depth map (`FloatArray`) to the `depth_<id>.bin` cache file.
 */
object DepthMapCodec {

    fun write(depthMap: FloatArray, output: OutputStream) {
        depthMap.forEach { output.write(it.toRawBits()) }
    }

    fun read(input: InputStream): FloatArray {
        val bytes = input.readBytes()
        return FloatArray(bytes.size / Float.SIZE_BYTES) { i ->
            val o = i * Float.SIZE_BYTES
            Float.fromBits(
                (bytes[o].toInt() and 0xFF shl 24) or
                    (bytes[o + 1].toInt() and 0xFF shl 16) or
                    (bytes[o + 2].toInt() and 0xFF shl 8) or
                    (bytes[o + 3].toInt() and 0xFF),
            )
        }
    }
}
