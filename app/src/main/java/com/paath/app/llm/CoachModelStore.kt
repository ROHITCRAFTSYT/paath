package com.paath.app.llm

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext

/**
 * Keeps the coach's language model (Qwen3-1.7B, int4, LiteRT-LM format) on the phone.
 * It is downloaded once over HTTPS from a pinned revision, resumes after a dropped
 * connection, and is checked against its published size and SHA-256 before use.
 */
class CoachModelStore(context: Context) {

    private val dir = File(context.filesDir, "llm")
    val modelFile = File(dir, FILE_NAME)
    private val partFile = File(dir, "$FILE_NAME.part")
    private val verifiedMarker = File(dir, "$FILE_NAME.verified")

    /** The runtime ships 64-bit ARM code only. */
    val isSupported: Boolean = Build.SUPPORTED_ABIS.contains("arm64-v8a")

    fun isReady(): Boolean = verifiedMarker.exists() && modelFile.length() == SIZE_BYTES

    fun delete() {
        verifiedMarker.delete()
        modelFile.delete()
        partFile.delete()
    }

    suspend fun download(onProgress: (Float) -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            dir.mkdirs()
            fetch(onProgress)
            onProgress(1f)
            if (sha256(partFile) != SHA256) {
                partFile.delete()
                throw IOException("The coach model was damaged in download. Please try again.")
            }
            modelFile.delete()
            if (!partFile.renameTo(modelFile)) throw IOException("Could not save the coach model")
            verifiedMarker.writeText(SHA256)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(IOException("Couldn't save the coach model: ${e.message}", e))
        }
    }

    /** Downloads into [partFile], continuing from where an earlier attempt stopped. */
    private suspend fun fetch(onProgress: (Float) -> Unit) {
        if (partFile.length() > SIZE_BYTES) partFile.delete()
        if (partFile.length() == SIZE_BYTES) return
        val already = partFile.length()
        val connection = (URL(URL_STRING).openConnection() as HttpURLConnection).apply {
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
                FileOutputStream(partFile, append).use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val percent = (done * 100 / SIZE_BYTES).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(done.toFloat() / SIZE_BYTES)
                        }
                    }
                }
            }
            if (done != SIZE_BYTES) throw IOException("Download stopped early. Tap to continue.")
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun sha256(file: File): String {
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

    companion object {
        const val FILE_NAME = "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm"
        const val SIZE_BYTES = 977_184_032L
        const val SIZE_MB = 977
        private const val SHA256 = "2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8"
        private const val REVISION = "3e71fdc616e563401dead2e0992fbf39c79390f6"
        private const val URL_STRING =
            "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/$REVISION/$FILE_NAME"
        private const val TIMEOUT_MS = 30_000
        private const val BUFFER_BYTES = 1 shl 16
    }
}
