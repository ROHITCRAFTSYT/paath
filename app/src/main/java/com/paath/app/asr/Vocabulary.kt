package com.paath.app.asr

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import org.vosk.Model
import java.util.concurrent.ConcurrentHashMap

/**
 * Which words the loaded Vosk model can recognise. A word outside its vocabulary is dropped
 * from the grammar, so the child could never be marked right on it; the coach uses this to
 * skip such words and to reject model-written stories that contain them.
 *
 * The Java binding doesn't expose `vosk_model_find_word`, so it is called through JNA.
 * If the native lookup is unavailable every word is treated as known.
 */
class Vocabulary(private val model: Model) {

    private val known = ConcurrentHashMap<String, Boolean>()

    fun contains(word: String): Boolean = known.getOrPut(word) {
        val lookup = words ?: return@getOrPut true
        try {
            lookup.vosk_model_find_word(model.pointer, word) >= 0
        } catch (e: UnsatisfiedLinkError) {
            true
        }
    }

    @Suppress("FunctionName")
    private interface VoskWords : Library {
        fun vosk_model_find_word(model: Pointer, word: String): Int
    }

    private companion object {
        val words: VoskWords? by lazy {
            try {
                Native.load("vosk", VoskWords::class.java)
            } catch (e: UnsatisfiedLinkError) {
                null
            }
        }
    }
}
