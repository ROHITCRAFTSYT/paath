package com.paath.app.asr

import com.paath.app.align.HeardWords
import org.json.JSONException
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.IOException

/**
 * Listens to the reader with Vosk, restricted to the page's words by [grammar], and reports
 * every word heard so far (finalised segments + the current partial guess). Callbacks arrive
 * on the main thread.
 *
 * Construction builds the grammar graph, which is slow for long pages: create it off the
 * main thread. It throws [IOException] if Vosk cannot build a recogniser for the grammar.
 */
class SpeechFollower(
    model: Model,
    grammar: String,
    private val onHeard: (words: List<String>, isFinal: Boolean) -> Unit,
    private val onFailure: (String) -> Unit,
) : RecognitionListener {

    private val recognizer = Recognizer(model, SAMPLE_RATE, grammar)
    private var service: SpeechService? = null
    private var finalised: List<String> = emptyList()
    private var stopped = false

    /** Opens the microphone. On failure it reports through [onFailure] instead of throwing. */
    fun start() {
        try {
            service = SpeechService(recognizer, SAMPLE_RATE).also { it.startListening(this) }
        } catch (e: IOException) {
            onFailure("Microphone unavailable: ${e.message}")
        } catch (e: SecurityException) {
            onFailure("Microphone permission is off")
        }
    }

    /** Safe to call more than once; the native recogniser is freed only the first time. */
    fun stop() {
        if (stopped) return
        stopped = true
        service?.stop()
        service?.shutdown()
        service = null
        recognizer.close()
    }

    override fun onPartialResult(hypothesis: String) {
        onHeard(finalised + HeardWords.parse(field(hypothesis, "partial")), false)
    }

    override fun onResult(hypothesis: String) {
        finalised = finalised + HeardWords.parse(field(hypothesis, "text"))
        onHeard(finalised, true)
    }

    override fun onFinalResult(hypothesis: String) = onResult(hypothesis)

    override fun onError(exception: Exception) {
        onFailure("Speech recognition error: ${exception.message}")
    }

    override fun onTimeout() = Unit

    private fun field(json: String, key: String): String = try {
        JSONObject(json).optString(key, "")
    } catch (e: JSONException) {
        ""
    }

    private companion object {
        const val SAMPLE_RATE = 16_000f
    }
}
