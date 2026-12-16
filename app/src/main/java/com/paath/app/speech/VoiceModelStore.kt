package com.paath.app.speech

import android.content.Context
import android.os.Build
import android.os.Process
import com.paath.app.net.ResumableDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext

/**
 * Keeps the coach's natural voice (Kokoro v1.0 int8 for sherpa-onnx) on the phone, in
 * files/voice/kokoro. It is downloaded once from the sherpa-onnx model release, checked
 * against its SHA-256, and unpacked. Until it is there the coach speaks with the phone's
 * own voice.
 */
class VoiceModelStore(context: Context) {

    private val parent = File(context.filesDir, "voice")
    val dir = File(parent, "kokoro")
    private val unpacking = File(parent, "kokoro.unpacking")
    private val archivePart = File(parent, "kokoro.tar.bz2.part")
    private val readyMarker = File(dir, READY_MARKER)

    /** The app ships the voice runtime for 64-bit ARM only (see build.gradle.kts). */
    val isSupported: Boolean = Process.is64Bit() && Build.SUPPORTED_ABIS.contains("arm64-v8a")

    fun isReady(): Boolean = isSupported && readyMarker.exists() && File(dir, MODEL).isFile

    suspend fun download(onProgress: (Float) -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            parent.mkdirs()
            ResumableDownload.fetch(URL_STRING, archivePart, SIZE_BYTES, onProgress)
            onProgress(1f)
            if (ResumableDownload.sha256(archivePart) != SHA256) {
                archivePart.delete()
                throw IOException("The coach's voice was damaged in download. Please try again.")
            }
            unpack()
            archivePart.delete()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(IOException("Couldn't save the coach's voice: ${e.message}", e))
        }
    }

    /** Unpacks into a scratch folder first, so a half-unpacked voice is never used. */
    private suspend fun unpack() {
        unpacking.deleteRecursively()
        if (parent.usableSpace < UNPACKED_BYTES) {
            throw IOException("Not enough free space for the coach's voice (needs about 170 MB).")
        }
        try {
            unpacking.mkdirs()
            val context = coroutineContext
            val count = archivePart.inputStream().use { VoiceArchive.extract(it, unpacking) { context.isActive } }
            coroutineContext.ensureActive()
            val modelFilesOk = listOf(MODEL, VOICES, TOKENS, LEXICON).all { File(unpacking, it).length() > 0 }
            if (!modelFilesOk || count < MIN_FILES) {
                throw IOException("The coach's voice download was incomplete. Please try again.")
            }
            File(unpacking, READY_MARKER).writeText(SHA256)
            dir.deleteRecursively()
            if (!unpacking.renameTo(dir)) throw IOException("Could not save the coach's voice")
        } finally {
            unpacking.deleteRecursively()
        }
    }

    companion object {
        const val MODEL = "model.int8.onnx"
        const val VOICES = "voices.bin"
        const val TOKENS = "tokens.txt"
        const val LEXICON = "lexicon-us-en.txt"
        const val ESPEAK_DATA = "espeak-ng-data"
        const val READY_MARKER = ".ready"
        const val SIZE_BYTES = 132_353_410L

        /** The unpacked English voice is about 166 MB. */
        private const val UNPACKED_BYTES = 170_000_000L

        /** The four model files plus the pronunciation data (about 355 files). */
        private const val MIN_FILES = 100
        private const val SHA256 = "72c347230107ef8a31098ec4d468a605244beef5f1ed00db97efa13518800653"
        private const val URL_STRING =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2"
    }
}
