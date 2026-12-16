package com.paath.app.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import com.paath.app.ReadingLanguage
import java.util.Locale

/**
 * Speaks the coach's feedback and models a word when the child taps it, with the phone's
 * own text-to-speech (offline once the phone has the voice). If no voice is available for
 * the language it stays silent: the text is always on screen as well.
 */
class Speaker(context: Context) : AutoCloseable {

    @Volatile private var ready = false
    private val tts = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
    }

    fun say(text: String, language: ReadingLanguage, rate: Float = NORMAL_RATE) {
        if (!ready || text.isBlank()) return
        val locale = when (language) {
            ReadingLanguage.ENGLISH -> Locale("en", "IN")
            ReadingLanguage.HINDI -> Locale("hi", "IN")
        }
        if (tts.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) return
        tts.setSpeechRate(rate)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
    }

    /** A single word, said a little slower so the child can hear each sound. */
    fun sayWord(word: String, language: ReadingLanguage) = say(word, language, WORD_RATE)

    fun stop() {
        tts.stop()
    }

    override fun close() {
        tts.stop()
        tts.shutdown()
    }

    private companion object {
        const val NORMAL_RATE = 0.95f
        const val WORD_RATE = 0.7f
        const val UTTERANCE_ID = "paath-coach"
    }
}
