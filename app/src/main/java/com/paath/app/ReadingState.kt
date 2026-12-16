package com.paath.app

import android.graphics.Bitmap
import com.paath.app.align.ReadingScore
import com.paath.app.align.WordStatus
import com.paath.app.coach.CoachPlan
import com.paath.app.ocr.PageWord

sealed interface ModelState {
    data object Missing : ModelState
    data class Downloading(val progress: Float) : ModelState
    data object Ready : ModelState
    data class Failed(val reason: String) : ModelState
}

/** The coach's language model: a one-time download, then on the phone. */
sealed interface CoachModelState {
    /** The phone isn't 64-bit ARM, so the built-in coach is used. */
    data object Unsupported : CoachModelState
    /**
     * Something is not on the phone yet; [sizeMb] is what the download still needs. With
     * [voiceOnly] the AI model is there and only its natural voice is missing.
     */
    data class Missing(val sizeMb: Int, val voiceOnly: Boolean = false) : CoachModelState
    data class Downloading(val progress: Float) : CoachModelState
    data object Ready : CoachModelState
    data class Failed(val reason: String) : CoachModelState
}

enum class Stage { CAMERA, PROCESSING, PAGE, COACH }

enum class CoachPhase { PREPARING, READY, LISTENING, DONE }

/** One word of the practice story: as printed, and as compared with speech. */
data class StoryWord(val display: String, val normalized: String)

/**
 * The practise-and-reassess loop after a page.
 *
 * @property targets the page words the child missed and will practise.
 * @property fixed targets the child read correctly in the practice story.
 */
data class CoachState(
    val targets: List<String> = emptyList(),
    val phase: CoachPhase = CoachPhase.PREPARING,
    val plan: CoachPlan? = null,
    val story: List<StoryWord> = emptyList(),
    val statuses: List<WordStatus> = emptyList(),
    val frontier: Int = 0,
    val score: ReadingScore? = null,
    val fixed: List<String> = emptyList(),
) {
    val storyExpected: List<String> get() = story.map { it.normalized }
}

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
    val coachModel: CoachModelState = CoachModelState.Missing(sizeMb = 0),
    val coach: CoachState? = null,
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
    data object OpenCoach : ReadingEvent
    data object CloseCoach : ReadingEvent
    data object DownloadCoachModel : ReadingEvent
    data object StartPractice : ReadingEvent
    data object StopPractice : ReadingEvent
    data class HearWord(val word: String) : ReadingEvent
    data object HearFeedback : ReadingEvent
}
