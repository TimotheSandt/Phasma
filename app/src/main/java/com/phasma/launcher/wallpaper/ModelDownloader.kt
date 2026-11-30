package com.phasma.launcher.wallpaper

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Downloads a model file over HTTP(S) into [target], safely:
 *  - writes to `<target>.part` and renames only once complete and verified,
 *  - checks the expected size and, when given, the SHA-256,
 *  - reports progress in [0, 1] (or -1 when the server gives no length),
 *  - deletes the partial file on any failure or cancellation.
 *
 * Pure JVM (no Android dependency) so it is unit-tested with MockWebServer.
 */
class ModelDownloader(private val client: OkHttpClient) {

    data class Spec(
        val url: String,
        val expectedSizeBytes: Long? = null,
        val sha256Hex: String? = null,
    )

    /** @throws IOException on HTTP error, size or checksum mismatch. */
    suspend fun download(spec: Spec, target: File, onProgress: (Float) -> Unit = {}) {
        val part = File(target.parentFile, target.name + ".part")
        try {
            val request = Request.Builder().url(spec.url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} for ${spec.url}")
                val body = response.body ?: throw IOException("Empty body for ${spec.url}")
                val total = body.contentLength().takeIf { it > 0 } ?: spec.expectedSizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var received = 0L
                part.outputStream().buffered().use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            received += read
                            onProgress(if (total != null) (received.toFloat() / total).coerceAtMost(1f) else -1f)
                        }
                    }
                }
                spec.expectedSizeBytes?.let { expected ->
                    if (received != expected) throw IOException("Size mismatch: got $received bytes, expected $expected")
                }
                spec.sha256Hex?.let { expected ->
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actual.equals(expected, ignoreCase = true)) throw IOException("SHA-256 mismatch: $actual")
                }
            }
            target.delete()
            if (!part.renameTo(target)) throw IOException("Cannot move ${part.name} to ${target.name}")
        } catch (e: Throwable) {
            part.delete()
            throw e
        }
    }
}
