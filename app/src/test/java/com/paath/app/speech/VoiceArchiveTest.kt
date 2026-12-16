package com.paath.app.speech

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class VoiceArchiveTest {

    @get:Rule val folder = TemporaryFolder()

    private fun archive(vararg files: Pair<String, String>): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        TarArchiveOutputStream(BZip2CompressorOutputStream(bytes)).use { tar ->
            files.forEach { (name, text) ->
                val data = text.toByteArray()
                tar.putArchiveEntry(TarArchiveEntry(name).apply { size = data.size.toLong() })
                tar.write(data)
                tar.closeArchiveEntry()
            }
        }
        return ByteArrayInputStream(bytes.toByteArray())
    }

    @Test
    fun `unpacks only the files the English voice needs`() {
        val dest = folder.newFolder("kokoro")
        val count = VoiceArchive.extract(
            archive(
                "kokoro-int8-multi-lang-v1_0/model.int8.onnx" to "model",
                "kokoro-int8-multi-lang-v1_0/voices.bin" to "voices",
                "kokoro-int8-multi-lang-v1_0/espeak-ng-data/en_dict" to "dict",
                "kokoro-int8-multi-lang-v1_0/lexicon-zh.txt" to "zh",
                "kokoro-int8-multi-lang-v1_0/dict/jieba.dict.utf8" to "zh",
            ),
            dest,
        )
        assertEquals(3, count)
        assertEquals("model", File(dest, "model.int8.onnx").readText())
        assertEquals("dict", File(dest, "espeak-ng-data/en_dict").readText())
        assertFalse(File(dest, "lexicon-zh.txt").exists())
        assertFalse(File(dest, "dict").exists())
    }

    @Test
    fun `refuses an entry that would write outside the voice folder`() {
        val dest = folder.newFolder("kokoro")
        val escaped = try {
            VoiceArchive.extract(archive("top/espeak-ng-data/../../evil.txt" to "x"), dest)
            false
        } catch (e: IOException) {
            true
        }
        assertTrue(escaped)
        assertFalse(File(folder.root, "evil.txt").exists())
    }

    @Test(expected = IOException::class)
    fun `stops when asked to`() {
        VoiceArchive.extract(archive("top/model.int8.onnx" to "m"), folder.newFolder("kokoro")) { false }
    }
}
