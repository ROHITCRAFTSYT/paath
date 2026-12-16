package com.paath.app.coach

import android.app.Application
import android.os.SystemClock
import android.util.Log
import com.paath.app.CoachModelState
import com.paath.app.CoachPhase
import com.paath.app.CoachState
import com.paath.app.ReadingLanguage
import com.paath.app.ReadingState
import com.paath.app.Stage
import com.paath.app.align.GrammarBuilder
import com.paath.app.align.Scorer
import com.paath.app.align.WordAligner
import com.paath.app.align.WordStatus
import com.paath.app.asr.SpeechFollower
import com.paath.app.asr.SpeechModels
import com.paath.app.llm.CoachModelStore
import com.paath.app.llm.LlmCoach
import com.paath.app.speech.Speaker
import com.paath.app.speech.VoiceModelStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Runs the coach after a page: picks the missed words, has the on-device model (or the
 * built-in templates) write feedback, a question and a practice story, listens while the
 * child reads the story, and reports which words are now read right.
 *
 * Owned by the view model; all calls arrive on the main thread.
 */
class CoachController(
    private val app: Application,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<ReadingState>,
    private val speech: SpeechModels,
) {
    private val modelStore = CoachModelStore(app)
    private val voiceStore = VoiceModelStore(app)
    private val speaker = Speaker(app, voiceStore)
    private val llmLock = Mutex()
    private var llm: LlmCoach? = null

    private var prepareJob: Job? = null
    private var downloadJob: Job? = null
    private var startJob: Job? = null
    private var follower: SpeechFollower? = null
    private var session = 0
    private var firstWordAt = 0L
    private var lastWordAt = 0L
    private var heardCount = 0

    fun initialModelState(): CoachModelState {
        val missing = missingBytes()
        return when {
            !modelStore.isSupported -> CoachModelState.Unsupported
            missing == 0L -> CoachModelState.Ready
            else -> CoachModelState.Missing(
                sizeMb = (missing / BYTES_PER_MB).toInt(),
                voiceOnly = modelStore.isReady(),
            )
        }
    }

    /** What the AI coach still needs to download: its model and its natural voice. */
    private fun missingBytes(): Long {
        val model = if (modelStore.isReady()) 0L else CoachModelStore.SIZE_BYTES
        val voice = if (!voiceStore.isSupported || voiceStore.isReady()) 0L else VoiceModelStore.SIZE_BYTES
        return model + voice
    }

    fun open() {
        val current = state.value
        val page = current.page ?: return
        if (current.isListening || current.score == null) return
        val language = current.language
        val statuses = current.statuses
        state.update { it.copy(stage = Stage.COACH, coach = CoachState()) }
        speaker.warmUp(language)
        prepareJob?.cancel()
        prepareJob = scope.launch {
            try {
                val vocabulary = speech.get(language).vocabulary
                val targets = withContext(Dispatchers.IO) {
                    PracticeTargets.pick(page.expected, statuses, vocabulary::contains)
                }
                if (targets.isEmpty()) {
                    leave("Nothing to practise here: the missed words were small ones, or can't be checked by voice yet.")
                    return@launch
                }
                state.update { it.copy(coach = it.coach?.copy(targets = targets)) }
                val plan = withContext(Dispatchers.IO) {
                    val job = coroutineContext.job
                    llmLock.withLock {
                        val writer = loadedModel()?.let(::loggingWriter)
                        CoachPlanner.plan(language, page.expected, targets, vocabulary::contains, writer) { job.isActive }
                            .also { Log.i(TAG, "Plan for $targets from ${it.source}: ${it.story}") }
                    }
                }
                val story = StoryText.split(plan.story)
                state.update {
                    it.copy(
                        coach = it.coach?.copy(
                            phase = CoachPhase.READY,
                            plan = plan,
                            story = story,
                            statuses = List(story.size) { WordStatus.PENDING },
                        ),
                    )
                }
                speaker.say(plan.feedback, language)
                speaker.prepareWords(targets, language)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Coach could not start", e)
                leave("Couldn't start the coach: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "Coach could not start", e)
                leave("Couldn't start the coach.")
            }
        }
    }

    /** The model, loaded on first use while the coach is open; null when it isn't downloaded. */
    private fun loadedModel(): LlmCoach? {
        llm?.let { return it }
        if (!modelStore.isSupported || !modelStore.isReady()) return null
        val startedAt = SystemClock.elapsedRealtime()
        return try {
            LlmCoach.load(modelStore.modelFile, app.cacheDir).also {
                llm = it
                Log.i(TAG, "Model loaded in ${SystemClock.elapsedRealtime() - startedAt} ms")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A model the runtime can't open is useless; the built-in coach takes over.
            Log.w(TAG, "Model failed to load; using the built-in coach", e)
            null
        } catch (e: LinkageError) {
            Log.w(TAG, "Model runtime missing; using the built-in coach", e)
            null
        }
    }

    /** Asks [model], logging each raw reply and failure so a rejected story can be explained. */
    private fun loggingWriter(model: LlmCoach) = CoachWriter { system, prompt ->
        val startedAt = SystemClock.elapsedRealtime()
        try {
            model.reply(system, prompt).also {
                Log.i(TAG, "Reply in ${SystemClock.elapsedRealtime() - startedAt} ms: $it")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Reply failed after ${SystemClock.elapsedRealtime() - startedAt} ms", e)
            throw e
        }
    }

    fun close() {
        stopListening()
        prepareJob?.cancel()
        state.update { it.copy(stage = Stage.PAGE, coach = null) }
        releaseModel()
    }

    private fun leave(message: String) {
        state.update { it.copy(stage = Stage.PAGE, coach = null, message = message) }
        releaseModel()
    }

    /** Frees the models' memory once the coach closes; reading a page never has them loaded. */
    private fun releaseModel() {
        speaker.release()
        scope.launch(NonCancellable + Dispatchers.IO) {
            llmLock.withLock {
                llm?.close()
                llm = null
            }
        }
    }

    fun downloadModel() {
        if (downloadJob?.isActive == true || !modelStore.isSupported) return
        downloadJob = scope.launch {
            val total = missingBytes().coerceAtLeast(1L)
            var doneBytes = 0L
            state.update { it.copy(coachModel = CoachModelState.Downloading(0f)) }
            // One progress bar across both downloads, weighted by size.
            suspend fun part(size: Long, download: suspend ((Float) -> Unit) -> Result<Unit>): Result<Unit> {
                val result = download { progress ->
                    val overall = (doneBytes + progress * size) / total
                    state.update { it.copy(coachModel = CoachModelState.Downloading(overall)) }
                }
                doneBytes += size
                return result
            }
            var result = Result.success(Unit)
            if (!modelStore.isReady()) {
                result = part(CoachModelStore.SIZE_BYTES, modelStore::download)
            }
            if (result.isSuccess && voiceStore.isSupported && !voiceStore.isReady()) {
                result = part(VoiceModelStore.SIZE_BYTES, voiceStore::download)
            }
            state.update {
                it.copy(
                    coachModel = result.fold(
                        onSuccess = { CoachModelState.Ready },
                        onFailure = { error -> CoachModelState.Failed(error.message ?: "Download failed") },
                    ),
                )
            }
        }
    }


    fun startPractice() {
        val current = state.value
        val coach = current.coach ?: return
        if (coach.phase == CoachPhase.PREPARING || coach.phase == CoachPhase.LISTENING) return
        if (startJob?.isActive == true) return
        speaker.stop()
        val expected = coach.storyExpected
        val token = ++session
        startJob = scope.launch {
            val newFollower = try {
                val model = speech.get(current.language).model
                withContext(Dispatchers.IO) {
                    SpeechFollower(
                        model = model,
                        grammar = GrammarBuilder.build(expected),
                        onHeard = { heard, isFinal -> if (token == session) onHeard(expected, heard, isFinal) },
                        onFailure = { reason -> if (token == session) onFailure(reason) },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token == session) state.update { it.copy(message = "Couldn't start listening: ${e.message}") }
                return@launch
            }
            if (token != session || state.value.coach?.storyExpected != expected) {
                newFollower.stop()
                return@launch
            }
            firstWordAt = 0L
            lastWordAt = 0L
            heardCount = 0
            follower = newFollower
            state.update {
                it.copy(
                    isListening = true,
                    coach = it.coach?.copy(
                        phase = CoachPhase.LISTENING,
                        statuses = List(expected.size) { WordStatus.PENDING },
                        frontier = 0,
                        score = null,
                        fixed = emptyList(),
                    ),
                )
            }
            newFollower.start()
        }
    }

    private fun onHeard(expected: List<String>, heard: List<String>, isFinal: Boolean) {
        if (follower == null) return
        val now = SystemClock.elapsedRealtime()
        if (heard.isNotEmpty() && firstWordAt == 0L) firstWordAt = now
        if (heard.size > heardCount) lastWordAt = now
        heardCount = heard.size
        val alignment = WordAligner.align(expected, heard)
        val elapsed = if (firstWordAt == 0L) 0L else lastWordAt - firstWordAt
        val score = Scorer.score(expected, alignment, elapsed)
        state.update {
            it.copy(coach = it.coach?.copy(statuses = alignment.statuses, frontier = alignment.frontier, score = score))
        }
        if (isFinal && alignment.frontier == expected.size) finishPractice()
    }

    /** The mic failed: not the child's fault, so no result. Back to the start of practice. */
    private fun onFailure(reason: String) {
        stopListening()
        state.update { it.copy(message = reason, coach = it.coach?.copy(phase = CoachPhase.READY)) }
    }

    /** The app went to the background mid-practice: stop the mic and let the child start again. */
    fun pause() {
        if (state.value.coach?.phase != CoachPhase.LISTENING) return
        stopListening()
        state.update { it.copy(coach = it.coach?.copy(phase = CoachPhase.READY)) }
    }

    /** Stops listening and shows which target words are now read right. */
    fun finishPractice() {
        val wasListening = follower != null
        stopListening()
        val coach = state.value.coach ?: return
        if (!wasListening || coach.phase != CoachPhase.LISTENING) return
        val fixed = PracticeResult.fixedWords(coach.targets, coach.storyExpected, coach.statuses)
        state.update { it.copy(coach = it.coach?.copy(phase = CoachPhase.DONE, fixed = fixed)) }
        sayResult(coach.targets.size, fixed.size, coach.plan?.question.orEmpty(), state.value.language)
    }

    private fun sayResult(total: Int, fixed: Int, question: String, language: ReadingLanguage) {
        val text = when (language) {
            ReadingLanguage.ENGLISH -> "You read $fixed of $total practice words. $question"
            ReadingLanguage.HINDI -> "आपने $total में से $fixed शब्द सही पढ़े। $question"
        }
        speaker.say(text, language)
    }

    // Never while listening: the phone's own voice would be heard as the child reading.
    fun hearWord(word: String) {
        if (state.value.coach?.phase == CoachPhase.LISTENING) return
        speaker.sayWord(word, state.value.language)
    }

    fun hearFeedback() {
        if (state.value.coach?.phase == CoachPhase.LISTENING) return
        state.value.coach?.plan?.feedback?.let { speaker.say(it, state.value.language) }
    }

    private fun stopListening() {
        session++
        val active = follower
        follower = null
        active?.stop()
        if (state.value.isListening) state.update { it.copy(isListening = false) }
    }

    /**
     * Frees everything once the screen is gone. Native objects are closed only after any
     * work still using them ([waitFor], the coach's own jobs) has finished, then [afterRelease]
     * runs (the view model closes the speech model there).
     */
    fun onCleared(waitFor: List<Job>, afterRelease: () -> Unit) {
        stopListening()
        speaker.close()
        val pending = waitFor + listOfNotNull(prepareJob, startJob)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            pending.joinAll()
            llmLock.withLock {
                llm?.close()
                llm = null
            }
            afterRelease()
        }
    }

    private companion object {
        const val TAG = "PaathCoach"
        const val BYTES_PER_MB = 1_000_000L
    }
}
