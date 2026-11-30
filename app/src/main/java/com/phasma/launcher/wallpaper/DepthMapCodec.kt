package com.phasma.launcher.wallpaper

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Binary (de)serialization of a depth map (`FloatArray`) to the `depth_<id>.bin` cache file.
 * Format: raw IEEE-754 floats, 4 bytes each, big-endian, no header.
 */
object DepthMapCodec {

    fun write(depthMap: FloatArray, output: OutputStream) {
        val data = DataOutputStream(output)
        depthMap.forEach(data::writeFloat)
        data.flush()
    }

    fun read(input: InputStream): FloatArray {
        val bytes = input.readBytes()
        val data = DataInputStream(bytes.inputStream())
        return FloatArray(bytes.size / Float.SIZE_BYTES) { data.readFloat() }
    }
}
