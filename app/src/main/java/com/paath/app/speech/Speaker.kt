package com.paath.app.speech

import android.content.Context
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.util.Log
import com.paath.app.ReadingLanguage
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Speaks the coach's feedback and models a word when the child taps it.
 *
 * English uses the natural on-device [NeuralVoice] once it is on the phone; Hindi, and
 * English before the voice is there, use the phone's own text-to-speech. If neither can
 * speak it stays silent: the text is always on screen as well.
 *
 * [stop] must silence everything at once: the microphone opens right after it.
 */
class Speaker(context: Context, private val voiceStore: VoiceModelStore) : AutoCloseable {

    @Volatile private var phoneVoiceReady = false
    private val phoneVoice = TextToSpeech(context.applicationContext) { status ->
        phoneVoiceReady = status == TextToSpeech.SUCCESS
    }

    /** Runs every neural-voice call, one at a time, off the main thread. */
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, "paath-voice").apply { isDaemon = true }
    }

    /** Written on [worker] only; read anywhere so [stopCurrent] can silence it. */
    @Volatile private var neural: NeuralVoice? = null
    private val readyAudio = HashMap<String, FloatArray>() // touched on [worker] only

    /** Bumped by every new utterance and by [stop]; older utterances see it and stop. */
    private val turn = AtomicInteger()

    /** Bumped by [release]; word audio queued before it is not made. */
    private val session = AtomicInteger()

    fun say(text: String, language: ReadingLanguage, rate: Rate = Rate.NORMAL) {
        if (text.isBlank()) return
        val myTurn = stopCurrent()
        if (usesNeural(language)) {
            onWorker { speakNeural(text, language, rate, myTurn) }
        } else {
            speakPhone(text, language, rate)
        }
    }

    /** A single word, said slower so the child can hear each sound. */
    fun sayWord(word: String, language: ReadingLanguage) = say(word, language, Rate.WORD)

    /** Loads the natural voice in the background so the first sentence isn't delayed. */
    fun warmUp(language: ReadingLanguage) {
        if (usesNeural(language)) onWorker { loadedNeural() }
    }

    /**
     * Makes the audio for the practice [words] now, so tapping one plays at once instead of
     * waiting a second or two for the voice. One task per word, so a tap never waits long.
     */
    fun prepareWords(words: List<String>, language: ReadingLanguage) {
        if (!usesNeural(language)) return
        val mySession = session.get()
        words.forEach { word ->
            onWorker {
                val key = audioKey(word, Rate.WORD)
                if (session.get() != mySession || key in readyAudio) return@onWorker
                val voice = loadedNeural() ?: return@onWorker
                runCatching { voice.render(word, Rate.WORD.neural) }
                    .onSuccess { readyAudio[key] = it }
                    .onFailure { Log.w(TAG, "Couldn't prepare \"$word\"", it) }
            }
        }
    }

    fun stop() {
        stopCurrent()
    }

    /** Frees the natural voice's memory; it reloads on the next English utterance. */
    fun release() {
        stopCurrent()
        session.incrementAndGet()
        onWorker {
            readyAudio.clear()
            neural?.close()
            neural = null
        }
    }

    override fun close() {
        release()
        worker.shutdown()
        phoneVoice.shutdown()
    }

    private fun usesNeural(language: ReadingLanguage) =
        language == ReadingLanguage.ENGLISH && voiceStore.isReady()

    private fun onWorker(task: () -> Unit) {
        try {
            worker.execute(task)
        } catch (e: RejectedExecutionException) {
            Log.w(TAG, "Speaker is closed", e)
        }
    }

    private fun stopCurrent(): Int {
        val next = turn.incrementAndGet()
        // Audio already handed to the speaker can be many seconds long, so always silence it.
        neural?.interrupt()
        phoneVoice.stop()
        return next
    }

    private fun speakNeural(text: String, language: ReadingLanguage, rate: Rate, myTurn: Int) {
        val keepGoing = { turn.get() == myTurn }
        if (!keepGoing()) return
        val voice = loadedNeural()
        if (voice == null) {
            if (keepGoing()) speakPhone(text, language, rate)
            return
        }
        try {
            val key = audioKey(text, rate)
            val ready = readyAudio[key]
            if (ready != null) {
                voice.play(ready, keepGoing)
            } else {
                // Kept, so a replay (the 🔊 button) plays at once.
                val spoken = voice.speak(text, rate.neural, keepGoing)
                spoken.audio?.let { readyAudio[key] = it }
                Log.i(TAG, "First sound after ${spoken.firstSoundMs} ms for ${text.length} chars")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Natural voice failed; using the phone's voice", e)
            if (keepGoing()) speakPhone(text, language, rate)
        } catch (e: LinkageError) {
            Log.w(TAG, "Natural voice runtime missing; using the phone's voice", e)
            if (keepGoing()) speakPhone(text, language, rate)
        }
    }

    private fun loadedNeural(): NeuralVoice? {
        neural?.let { return it }
        val startedAt = SystemClock.elapsedRealtime()
        return try {
            NeuralVoice.load(voiceStore.dir).also {
                neural = it
                Log.i(TAG, "Natural voice loaded in ${SystemClock.elapsedRealtime() - startedAt} ms")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Natural voice failed to load", e)
            null
        } catch (e: LinkageError) {
            Log.w(TAG, "Natural voice runtime missing", e)
            null
        }
    }

    private fun audioKey(text: String, rate: Rate) = "${rate.name}|$text"

    private fun speakPhone(text: String, language: ReadingLanguage, rate: Rate) {
        if (!phoneVoiceReady) return
        val locale = when (language) {
            ReadingLanguage.ENGLISH -> Locale("en", "IN")
            ReadingLanguage.HINDI -> Locale("hi", "IN")
        }
        if (phoneVoice.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) return
        phoneVoice.setSpeechRate(rate.phone)
        phoneVoice.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
    }

    /** How fast to speak, for each voice (they don't share a scale). */
    enum class Rate(val phone: Float, val neural: Float) {
        NORMAL(phone = 0.95f, neural = 0.9f),
        WORD(phone = 0.7f, neural = 0.75f),
    }

    private companion object {
        const val TAG = "PaathVoice"
        const val UTTERANCE_ID = "paath-coach"
    }
}
