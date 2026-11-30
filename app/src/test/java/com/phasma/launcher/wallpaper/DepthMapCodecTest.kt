package com.phasma.launcher.wallpaper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class DepthMapCodecTest {

    private val sample = floatArrayOf(0f, 0.25f, 0.5f, 0.999f, 1f, 0.123456f)

    @Test
    fun `write emits four bytes per float`() {
        val out = ByteArrayOutputStream()
        DepthMapCodec.write(sample, out)
        assertEquals(sample.size * Float.SIZE_BYTES, out.size())
    }

    @Test
    fun `read returns exactly what write wrote`() {
        val out = ByteArrayOutputStream()
        DepthMapCodec.write(sample, out)
        val back = DepthMapCodec.read(ByteArrayInputStream(out.toByteArray()))
        assertArrayEquals(sample, back, 0f)
    }

    @Test
    fun `bytes are little-endian`() {
        val out = ByteArrayOutputStream()
        DepthMapCodec.write(floatArrayOf(1f), out) // 1f = 0x3F800000
        assertArrayEquals(byteArrayOf(0x00, 0x00, 0x80.toByte(), 0x3F), out.toByteArray())
    }

    @Test
    fun `full MiDaS map round-trips`() {
        val map = FloatArray(256 * 256) { it / 65535f }
        val out = ByteArrayOutputStream()
        DepthMapCodec.write(map, out)
        assertArrayEquals(map, DepthMapCodec.read(ByteArrayInputStream(out.toByteArray())), 0f)
    }
}
