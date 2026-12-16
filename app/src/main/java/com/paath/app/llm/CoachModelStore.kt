package com.paath.app.llm

import android.content.Context
import android.os.Build
import com.paath.app.net.ResumableDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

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
            ResumableDownload.fetch(URL_STRING, partFile, SIZE_BYTES, onProgress)
            onProgress(1f)
            if (ResumableDownload.sha256(partFile) != SHA256) {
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

    companion object {
        const val FILE_NAME = "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm"
        const val SIZE_BYTES = 977_184_032L
        private const val SHA256 = "2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8"
        private const val REVISION = "3e71fdc616e563401dead2e0992fbf39c79390f6"
        private const val URL_STRING =
            "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/$REVISION/$FILE_NAME"
    }
}
