package com.paath.app.speech

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Unpacks the files the coach's voice needs from the sherpa-onnx Kokoro release archive
 * (a `.tar.bz2` with everything under one top folder). Other languages' files in it are
 * skipped, as are links, and no entry may write outside [dest].
 */
object VoiceArchive {

    private val NEEDED_FILES = setOf(
        VoiceModelStore.MODEL,
        VoiceModelStore.VOICES,
        VoiceModelStore.TOKENS,
        VoiceModelStore.LEXICON,
    )

    /** Returns how many files were written. */
    fun extract(archive: InputStream, dest: File, keepGoing: () -> Boolean = { true }): Int {
        val root = dest.canonicalFile
        var written = 0
        TarArchiveInputStream(BZip2CompressorInputStream(archive.buffered())).use { tar ->
            while (true) {
                if (!keepGoing()) throw IOException("Stopped")
                val entry = tar.nextEntry ?: break
                val inner = entry.name.substringAfter('/', missingDelimiterValue = "")
                if (!entry.isFile || !isNeeded(inner)) continue
                val target = File(root, inner).canonicalFile
                if (!target.path.startsWith(root.path + File.separator)) {
                    throw IOException("Unsafe path in voice archive: ${entry.name}")
                }
                target.parentFile?.mkdirs()
                target.outputStream().use { tar.copyTo(it) }
                written++
            }
        }
        return written
    }

    private fun isNeeded(path: String): Boolean =
        path in NEEDED_FILES || path.startsWith(VoiceModelStore.ESPEAK_DATA + "/")
}
