package com.paath.app.asr

import com.paath.app.ReadingLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.vosk.Model
import java.io.IOException

/**
 * Loads (or reuses) one Vosk model at a time, with its [Vocabulary]. Loading takes a second
 * or two. A model that won't load is treated as damaged: it is deleted so it can be
 * downloaded again, and [onDamaged] tells the screen.
 */
class SpeechModels(
    private val store: ModelStore,
    private val onDamaged: (ReadingLanguage) -> Unit,
) {
    private val lock = Mutex()
    private var loaded: Loaded? = null

    class Loaded(val language: ReadingLanguage, val model: Model, val vocabulary: Vocabulary)

    suspend fun get(language: ReadingLanguage): Loaded = lock.withLock {
        loaded?.let { current ->
            if (current.language == language) return@withLock current
            current.model.close()
            loaded = null
        }
        val model = try {
            withContext(Dispatchers.IO) { Model(store.modelDir(language).absolutePath) }
        } catch (e: IOException) {
            store.delete(language)
            onDamaged(language)
            throw IOException("The voice model was damaged. Please download it again.", e)
        }
        Loaded(language, model, Vocabulary(model)).also { loaded = it }
    }

    fun close() {
        loaded?.model?.close()
        loaded = null
    }
}
