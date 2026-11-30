package com.phasma.launcher.wallpaper

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class ModelDownloaderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val downloader = ModelDownloader(OkHttpClient())
    private val payload = ByteArray(300_000) { (it % 251).toByte() }
    private val payloadSha = MessageDigest.getInstance("SHA-256").digest(payload)
        .joinToString("") { "%02x".format(it) }

    private lateinit var target: File

    @Before
    fun setUp() {
        server.start()
        target = File(tmp.root, "model.tflite")
    }

    @After
    fun tearDown() = server.shutdown()

    private fun serve(bytes: ByteArray = payload, code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setBody(Buffer().write(bytes)))

    private fun spec(size: Long? = payload.size.toLong(), sha: String? = payloadSha) =
        ModelDownloader.Spec(server.url("/model").toString(), size, sha)

    @Test
    fun `downloads, verifies and reports progress up to 1`() = runBlocking {
        serve()
        val progress = mutableListOf<Float>()
        downloader.download(spec(), target) { progress += it }

        assertArrayEquals(payload, target.readBytes())
        assertFalse(File(tmp.root, "model.tflite.part").exists())
        assertEquals(1f, progress.last(), 0f)
        assertTrue(progress.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun `checksum mismatch keeps no file`() {
        serve()
        assertThrows(IOException::class.java) {
            runBlocking { downloader.download(spec(sha = "0".repeat(64)), target) }
        }
        assertFalse(target.exists())
        assertFalse(File(tmp.root, "model.tflite.part").exists())
    }

    @Test
    fun `size mismatch keeps no file`() {
        serve(payload.copyOf(1000))
        assertThrows(IOException::class.java) {
            runBlocking { downloader.download(spec(sha = null), target) }
        }
        assertFalse(target.exists())
    }

    @Test
    fun `http error keeps an existing model untouched`() {
        target.writeText("previous")
        serve(code = 404)
        assertThrows(IOException::class.java) {
            runBlocking { downloader.download(spec(), target) }
        }
        assertEquals("previous", target.readText())
    }
}
