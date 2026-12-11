package com.paath.app

import android.graphics.Bitmap
import com.paath.app.align.ReadingScore
import com.paath.app.align.WordStatus
import com.paath.app.ocr.PageWord

sealed interface ModelState {
    data object Missing : ModelState
    data class Downloading(val progress: Float) : ModelState
    data object Ready : ModelState
    data class Failed(val reason: String) : ModelState
}

enum class Stage { CAMERA, PROCESSING, PAGE }

data class CapturedPage(val image: Bitmap, val words: List<PageWord>) {
    val expected: List<String> = words.map { it.normalized }
}

data class ReadingState(
    val language: ReadingLanguage = ReadingLanguage.ENGLISH,
    val modelState: ModelState = ModelState.Missing,
    val stage: Stage = Stage.CAMERA,
    val page: CapturedPage? = null,
    val statuses: List<WordStatus> = emptyList(),
    /** Index of the next page word the reader is expected to say. */
    val frontier: Int = 0,
    val isListening: Boolean = false,
    val score: ReadingScore? = null,
    val message: String? = null,
)

sealed interface ReadingEvent {
    data class SelectLanguage(val language: ReadingLanguage) : ReadingEvent
    data object DownloadModel : ReadingEvent
    data class PhotoCaptured(val photo: Bitmap) : ReadingEvent
    data class CaptureFailed(val reason: String) : ReadingEvent
    data object StartReading : ReadingEvent
    data object StopReading : ReadingEvent
    data object Retake : ReadingEvent
    data object DismissMessage : ReadingEvent
}
