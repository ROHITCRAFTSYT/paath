package com.paath.app.net

import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Downloads one large file over HTTPS into a `.part` file, continuing from where an earlier
 * attempt stopped, and checks it against a pinned SHA-256. Shared by the coach's model and
 * its voice. Blocking I/O: call from Dispatchers.IO.
 */
object ResumableDownload {

    private const val TIMEOUT_MS = 30_000
    private const val BUFFER_BYTES = 1 shl 16

    /**
     * Fetches [url] into [part] until it holds [sizeBytes], reporting progress from 0 to 1
     * once per whole percent. Throws [IOException] if the download stops early.
     */
    suspend fun fetch(url: String, part: File, sizeBytes: Long, onProgress: (Float) -> Unit) {
        if (part.length() > sizeBytes) part.delete()
        if (part.length() == sizeBytes) return
        val already = part.length()
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            if (already > 0) setRequestProperty("Range", "bytes=$already-")
        }
        try {
            val append = when (connection.responseCode) {
                HttpURLConnection.HTTP_PARTIAL -> true
                HttpURLConnection.HTTP_OK -> false
                else -> throw IOException("Download failed (HTTP ${connection.responseCode})")
            }
            var done = if (append) already else 0L
            var lastPercent = -1
            connection.inputStream.use { input ->
                FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val percent = (done * 100 / sizeBytes).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(done.toFloat() / sizeBytes)
                        }
                    }
                }
            }
            if (done != sizeBytes) throw IOException("Download stopped early. Tap to continue.")
        } finally {
            connection.disconnect()
        }
    }

    suspend fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
