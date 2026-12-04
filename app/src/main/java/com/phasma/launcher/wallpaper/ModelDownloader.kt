package com.phasma.launcher.wallpaper

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Downloads a model file over HTTP(S) into [target], safely:
 *  - writes to `<target>.part` and atomically replaces [target] only once complete and verified
 *    (an existing model is never deleted first, so a failed replacement keeps it),
 *  - checks the expected size and, when given, the SHA-256,
 *  - when the file is a zip (T-118), keeps only the wanted entry (CRC and size checked),
 *  - reports progress in [0, 1] (or -1 when the server gives no length),
 *  - deletes the partial file on any failure or cancellation; cancelling the coroutine cancels
 *    the HTTP call itself (blocking connect/read included) and surfaces as CancellationException.
 *
 * Pure JVM (no Android dependency) so it is unit-tested with MockWebServer.
 */
class ModelDownloader(private val client: OkHttpClient) {

    /**
     * [expectedSizeBytes] and [sha256Hex] check the file downloaded. With [archiveEntry], that file
     * is a zip and only this entry becomes the target (T-118), checked against [entrySizeBytes].
     */
    data class Spec(
        val url: String,
        val expectedSizeBytes: Long? = null,
        val sha256Hex: String? = null,
        val archiveEntry: String? = null,
        val entrySizeBytes: Long? = null,
    )

    /** @throws IOException on HTTP error, size or checksum mismatch. */
    suspend fun download(spec: Spec, target: File, onProgress: (Float) -> Unit = {}) = coroutineScope {
        val part = File(target.parentFile, target.name + ".part")
        val call = client.newCall(Request.Builder().url(spec.url).build())
        // Blocking connect/read do not see coroutine cancellation: cancel the call itself.
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        val unzipped = File(target.parentFile, target.name + ".unzip")
        try {
            withContext(Dispatchers.IO) {
                transfer(call, spec, part) { onProgress(it) }
                val entry = spec.archiveEntry
                val ready = if (entry == null) {
                    part
                } else {
                    extract(part, entry, unzipped, spec.entrySizeBytes)
                    part.delete()
                    unzipped
                }
                Files.move(
                    ready.toPath(), target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE,
                )
            }
        } catch (e: Throwable) {
            part.delete()
            unzipped.delete()
            // An I/O error caused by cancelling the call is a cancellation, not a network failure.
            if (e !is CancellationException && !isActive) {
                throw CancellationException("Model download cancelled").apply { initCause(e) }
            }
            throw e
        } finally {
            watcher.cancel()
        }
    }

    /**
     * Copies [entry] of the zip [archive] into [out]. [ZipInputStream] checks the entry's CRC as it
     * reads; the size is checked too. A missing entry is an [IOException].
     */
    private suspend fun extract(archive: File, entry: String, out: File, expectedSize: Long?) {
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            while (true) {
                val next = zip.nextEntry ?: throw IOException("No $entry in the downloaded archive")
                if (next.name != entry) continue
                var written = 0L
                out.outputStream().buffered().use { sink ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = zip.read(buffer)
                        if (read < 0) break
                        sink.write(buffer, 0, read)
                        written += read
                        // Stop as soon as the entry is too long, without filling the storage.
                        if (expectedSize != null && written > expectedSize) {
                            throw IOException("Size mismatch in archive: more than $expectedSize bytes")
                        }
                    }
                }
                expectedSize?.let { if (written != it) throw IOException("Size mismatch in archive: got $written bytes, expected $it") }
                return
            }
        }
    }

    private suspend fun transfer(call: Call, spec: Spec, part: File, onProgress: (Float) -> Unit) {
        call.execute().use { response ->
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
    }
}
