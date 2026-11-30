package com.phasma.launcher.wallpaper

import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Binary (de)serialization of a depth map (`FloatArray`) to the `depth_<id>.bin` cache file.
 * Format: raw IEEE-754 floats, 4 bytes each, little-endian (the order the original
 * `OutputStream.write(bits)` helper aimed for), no header.
 */
object DepthMapCodec {

    fun write(depthMap: FloatArray, output: OutputStream) {
        val buffer = ByteBuffer.allocate(depthMap.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buffer.asFloatBuffer().put(depthMap)
        output.write(buffer.array())
        output.flush()
    }

    fun read(input: InputStream): FloatArray {
        val buffer = ByteBuffer.wrap(input.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(buffer.remaining()).also { buffer.get(it) }
    }
}
