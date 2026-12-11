package com.paath.app.asr

import android.content.Context
import com.paath.app.ReadingLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext

/**
 * Keeps the offline speech models on the phone. Each model is downloaded once (HTTPS),
 * checked, unpacked into app storage, and used offline from then on.
 */
class ModelStore(context: Context) {

    private val root = File(context.filesDir, "models")
    private val cacheDir = context.cacheDir

    fun modelDir(language: ReadingLanguage): File = File(root, language.modelName)

    fun isReady(language: ReadingLanguage): Boolean = File(modelDir(language), READY_MARKER).exists()

    /** Removes a model (for example one that failed to load) so it can be downloaded again. */
    fun delete(language: ReadingLanguage) {
        modelDir(language).deleteRecursively()
    }

    suspend fun download(language: ReadingLanguage, onProgress: (Float) -> Unit): Result<Unit> =
        withContext(Dispatchers.IO) {
            val zip = File(cacheDir, "${language.modelName}.zip")
            val staging = File(root, "${language.modelName}.staging")
            try {
                fetch(language.modelUrl, zip, onProgress)
                staging.deleteRecursively()
                unzipStrippingTopFolder(zip, staging)
                if (!File(staging, REQUIRED_FILE).isFile) throw IOException("Downloaded model is incomplete")
                File(staging, READY_MARKER).writeText(language.modelUrl)
                swapIn(staging, modelDir(language))
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Result.failure(e)
            } finally {
                zip.delete()
                staging.deleteRecursively()
            }
        }

    /** Replaces [target] with [staging], keeping the old copy until the new one is in place. */
    private fun swapIn(staging: File, target: File) {
        val old = File(target.path + ".old")
        old.deleteRecursively()
        if (target.exists() && !target.renameTo(old)) throw IOException("Could not replace the old model")
        if (!staging.renameTo(target)) {
            old.renameTo(target)
            throw IOException("Could not move the model into place")
        }
        old.deleteRecursively()
    }

    private suspend fun fetch(url: String, into: File, onProgress: (Float) -> Unit) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("Download failed: HTTP ${connection.responseCode}")
            }
            val total = connection.contentLengthLong
            var received = 0L
            var lastReported = -1
            connection.inputStream.use { input ->
                into.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        received += read
                        if (total > 0) {
                            val percent = (received * 100 / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                onProgress(percent / 100f)
                            }
                        }
                    }
                }
            }
            if (total > 0 && received != total) throw IOException("Download was cut off; please retry")
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Model zips hold one top-level folder; its contents go straight into [into].
     * Rejects zip-slip paths and stops if the archive unpacks to an implausible size.
     */
    private fun unzipStrippingTopFolder(zip: File, into: File) {
        into.mkdirs()
        val base = into.canonicalPath + File.separator
        var unpacked = 0L
        ZipInputStream(zip.inputStream().buffered()).use { stream ->
            while (true) {
                val entry = stream.nextEntry ?: break
                val relative = entry.name.substringAfter('/', missingDelimiterValue = "")
                if (relative.isEmpty()) continue
                val out = File(into, relative)
                if (!out.canonicalPath.startsWith(base)) throw IOException("Unsafe path in model zip: ${entry.name}")
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    unpacked += out.outputStream().use { stream.copyTo(it) }
                    if (unpacked > MAX_UNPACKED_BYTES) throw IOException("Model archive is too large")
                }
            }
        }
    }

    private companion object {
        const val READY_MARKER = ".ready"
        /** Every Vosk (Kaldi) model has its acoustic model here. */
        const val REQUIRED_FILE = "am/final.mdl"
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val BUFFER_BYTES = 64 * 1024
        /** The small models unpack to well under 200 MB. */
        const val MAX_UNPACKED_BYTES = 500L * 1024 * 1024
    }
}
