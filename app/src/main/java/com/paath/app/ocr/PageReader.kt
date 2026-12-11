package com.paath.app.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.paath.app.ReadingLanguage
import com.paath.app.align.TextNormalizer
import kotlinx.coroutines.tasks.await
import java.io.Closeable

/** One printed word: its text, the comparable form, and where it sits in the photo. */
data class PageWord(val text: String, val normalized: String, val box: Rect)

/**
 * Reads the words on a photographed page with ML Kit's on-device text recognition.
 * Models are bundled in the APK, so this works in airplane mode.
 */
class PageReader : Closeable {

    private val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val devanagari = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())

    suspend fun read(page: Bitmap, language: ReadingLanguage): List<PageWord> {
        val client = if (language.usesDevanagari) devanagari else latin
        val result = client.process(InputImage.fromBitmap(page, 0)).await()
        return result.textBlocks
            .flatMap { it.lines }
            .flatMap { it.elements }
            .mapNotNull { element ->
                val box = element.boundingBox ?: return@mapNotNull null
                val normalized = TextNormalizer.normalize(element.text)
                if (normalized.isEmpty()) null else PageWord(element.text, normalized, box)
            }
    }

    override fun close() {
        latin.close()
        devanagari.close()
    }
}
