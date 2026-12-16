package com.paath.app

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.common.MlKitException
import com.paath.app.align.GrammarBuilder
import com.paath.app.align.Scorer
import com.paath.app.align.WordAligner
import com.paath.app.align.WordStatus
import com.paath.app.asr.ModelStore
import com.paath.app.asr.SpeechModels
import com.paath.app.coach.CoachController
import com.paath.app.asr.SpeechFollower
import com.paath.app.ocr.PageReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** All events arrive on the main thread; the session fields below are only touched there. */
class ReadingViewModel(app: Application) : AndroidViewModel(app) {

    private val modelStore = ModelStore(app)
    private val pageReader = PageReader()
    private val speechModels = SpeechModels(modelStore) { language ->
        _state.update { if (it.language != language) it else it.copy(modelState = ModelState.Missing) }
    }

    private val _state = MutableStateFlow(ReadingState(modelState = modelStateFor(ReadingLanguage.ENGLISH)))
    val state: StateFlow<ReadingState> = _state.asStateFlow()

    private val coach = CoachController(app, viewModelScope, _state, speechModels)
    private var follower: SpeechFollower? = null
    private var downloadJob: Job? = null
    private var ocrJob: Job? = null
    private var startJob: Job? = null
    private var lastPhoto: Bitmap? = null

    /** Bumped whenever a reading ends or is abandoned, so a start still loading knows to give up. */
    private var session = 0

    // Timing of the current reading, for words-correct-per-minute.
    private var firstWordAt = 0L
    private var lastWordAt = 0L
    private var heardCount = 0

    fun onEvent(event: ReadingEvent) {
        when (event) {
            is ReadingEvent.SelectLanguage -> selectLanguage(event.language)
            ReadingEvent.DownloadModel -> downloadModel()
            is ReadingEvent.PhotoCaptured -> readPage(event.photo)
            is ReadingEvent.CaptureFailed -> _state.update { it.copy(message = event.reason) }
            ReadingEvent.StartReading -> startReading()
            ReadingEvent.StopReading -> {
                finishReading()
                coach.pause()
            }
            ReadingEvent.Retake -> retake()
            ReadingEvent.DismissMessage -> _state.update { it.copy(message = null) }
            ReadingEvent.OpenCoach -> {
                finishReading()
                coach.open()
            }
            ReadingEvent.CloseCoach -> coach.close()
            ReadingEvent.DownloadCoachModel -> coach.downloadModel()
            ReadingEvent.StartPractice -> coach.startPractice()
            ReadingEvent.StopPractice -> coach.finishPractice()
            is ReadingEvent.HearWord -> coach.hearWord(event.word)
            ReadingEvent.HearFeedback -> coach.hearFeedback()
        }
    }

    init {
        _state.update { it.copy(coachModel = coach.initialModelState()) }
    }

    private fun modelStateFor(language: ReadingLanguage): ModelState =
        if (modelStore.isReady(language)) ModelState.Ready else ModelState.Missing

    private fun selectLanguage(language: ReadingLanguage) {
        if (language == _state.value.language) return
        if (_state.value.stage == Stage.COACH) coach.close()
        finishReading()
        downloadJob?.cancel()
        _state.update { it.copy(language = language, modelState = modelStateFor(language), score = null) }
        // Any page read (or being read) with the other script's OCR is read again.
        lastPhoto?.let { readPage(it) }
    }

    private fun downloadModel() {
        if (downloadJob?.isActive == true) return
        val language = _state.value.language
        downloadJob = viewModelScope.launch {
            _state.update { it.copy(modelState = ModelState.Downloading(0f)) }
            val result = modelStore.download(language) { progress ->
                _state.update {
                    if (it.language != language) it else it.copy(modelState = ModelState.Downloading(progress))
                }
            }
            _state.update { current ->
                if (current.language != language) current
                else current.copy(
                    modelState = result.fold(
                        onSuccess = { ModelState.Ready },
                        onFailure = { ModelState.Failed(it.message ?: "Download failed") },
                    ),
                )
            }
        }
    }

    private fun readPage(photo: Bitmap) {
        ocrJob?.cancel()
        lastPhoto = photo
        val language = _state.value.language
        _state.update { it.copy(stage = Stage.PROCESSING, score = null) }
        ocrJob = viewModelScope.launch {
            val words = try {
                pageReader.read(photo, language)
            } catch (e: CancellationException) {
                throw e
            } catch (e: MlKitException) {
                _state.update { it.copy(stage = Stage.CAMERA, message = "Couldn't read the page: ${e.message}") }
                return@launch
            }
            if (words.isEmpty()) {
                _state.update {
                    it.copy(stage = Stage.CAMERA, message = "No words found. Hold the page flat, in good light.")
                }
                return@launch
            }
            _state.update {
                it.copy(
                    stage = Stage.PAGE,
                    page = CapturedPage(photo, words),
                    statuses = List(words.size) { WordStatus.PENDING },
                    frontier = 0,
                )
            }
        }
    }

    private fun startReading() {
        val current = _state.value
        val page = current.page ?: return
        if (current.isListening || startJob?.isActive == true || current.modelState != ModelState.Ready) return
        val token = ++session
        startJob = viewModelScope.launch {
            val newFollower = try {
                val model = speechModels.get(current.language).model
                withContext(Dispatchers.IO) {
                    SpeechFollower(
                        model = model,
                        grammar = GrammarBuilder.build(page.expected),
                        // Late callbacks from an earlier reading are ignored.
                        onHeard = { heard, isFinal -> if (token == session) onHeard(page, heard, isFinal) },
                        onFailure = { reason -> if (token == session) onSpeechFailure(reason) },
                    )
                }
            } catch (e: IOException) {
                if (token == session) _state.update { it.copy(message = "Couldn't start listening: ${e.message}") }
                return@launch
            }
            // The page, language or reading changed while the model was loading: drop this start.
            if (token != session || _state.value.page !== page || _state.value.stage != Stage.PAGE) {
                newFollower.stop()
                return@launch
            }
            firstWordAt = 0L
            lastWordAt = 0L
            heardCount = 0
            follower = newFollower
            _state.update {
                it.copy(
                    isListening = true,
                    statuses = List(page.words.size) { WordStatus.PENDING },
                    frontier = 0,
                    score = null,
                )
            }
            newFollower.start()
        }
    }

    private fun onHeard(page: CapturedPage, heard: List<String>, isFinal: Boolean) {
        if (follower == null) return
        val now = SystemClock.elapsedRealtime()
        if (heard.isNotEmpty() && firstWordAt == 0L) firstWordAt = now
        if (heard.size > heardCount) lastWordAt = now
        heardCount = heard.size
        val alignment = WordAligner.align(page.expected, heard)
        val elapsed = if (firstWordAt == 0L) 0L else lastWordAt - firstWordAt
        val score = Scorer.score(page.expected, alignment, elapsed)
        _state.update { it.copy(statuses = alignment.statuses, frontier = alignment.frontier, score = score) }
        // Only a finalised result ends the reading, so one stray partial guess can't stop it early.
        if (isFinal && alignment.frontier == page.expected.size) finishReading()
    }

    private fun onSpeechFailure(reason: String) {
        _state.update { it.copy(message = reason) }
        finishReading()
    }

    private fun finishReading() {
        session++
        val active = follower
        follower = null
        active?.stop()
        // The coach has its own listener; only clear the flag if this one was listening.
        if (active != null && _state.value.isListening) _state.update { it.copy(isListening = false) }
    }

    private fun retake() {
        if (_state.value.stage == Stage.COACH) coach.close()
        finishReading()
        ocrJob?.cancel()
        lastPhoto = null
        _state.update {
            it.copy(stage = Stage.CAMERA, page = null, statuses = emptyList(), frontier = 0, score = null)
        }
    }

    override fun onCleared() {
        finishReading()
        pageReader.close()
        coach.onCleared(waitFor = listOfNotNull(startJob)) { speechModels.close() }
        super.onCleared()
    }
}
