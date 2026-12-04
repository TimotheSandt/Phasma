package com.phasma.launcher.wallpaper

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import java.util.concurrent.TimeUnit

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

    @Test
    fun `cancelling stops a stalled transfer and keeps the previous model`() = runBlocking {
        target.writeText("previous")
        // 1 KB per second (~5 min in all): without call.cancel() this would outlast the timeout below.
        server.enqueue(
            MockResponse().setBody(Buffer().write(payload)).throttleBody(1024, 1, TimeUnit.SECONDS)
        )
        val download = async(Dispatchers.IO) { downloader.download(spec(), target) }
        delay(300)
        download.cancel()
        val outcome = withTimeout(5_000) { runCatching { download.await() } }

        assertTrue(outcome.exceptionOrNull() is CancellationException)
        assertEquals("previous", target.readText())
        assertFalse(File(tmp.root, "model.tflite.part").exists())
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, data) ->
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    @Test
    fun `a zipped model keeps only its entry (T-118)`() = runBlocking {
        val zip = zipOf("m/metadata.json" to "{}".toByteArray(), "m/model.tflite" to payload)
        serve(zip)
        downloader.download(
            ModelDownloader.Spec(server.url("/model.zip").toString(), zip.size.toLong(), null, "m/model.tflite", payload.size.toLong()),
            target,
        )
        assertArrayEquals(payload, target.readBytes())
        assertEquals(listOf("model.tflite"), tmp.root.list()!!.toList())
    }

    @Test
    fun `a zip without the entry, or with another size, fails and leaves nothing`() = runBlocking {
        val zip = zipOf("m/other.tflite" to payload)
        serve(zip)
        assertThrows(IOException::class.java) {
            runBlocking { downloader.download(ModelDownloader.Spec(server.url("/a").toString(), archiveEntry = "m/model.tflite"), target) }
        }
        val sized = zipOf("m/model.tflite" to payload)
        serve(sized)
        assertThrows(IOException::class.java) {
            runBlocking { downloader.download(ModelDownloader.Spec(server.url("/b").toString(), archiveEntry = "m/model.tflite", entrySizeBytes = 12), target) }
        }
        assertFalse(target.exists())
        assertTrue(tmp.root.list()!!.isEmpty())
    }
}
