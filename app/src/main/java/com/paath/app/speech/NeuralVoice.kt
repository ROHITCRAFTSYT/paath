package com.paath.app.speech

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import java.io.File

/**
 * A natural-sounding voice that runs on the phone: Kokoro-82M (int8) through sherpa-onnx,
 * speaking English with an Indian voice. Speech is made one sentence at a time and played
 * as soon as each sentence is ready, so the child hears the first words quickly. Short
 * lines can be made ahead with [render] and played at once with [play].
 *
 * All calls except [interrupt] block and must come from one background thread.
 */
class NeuralVoice private constructor(private val tts: OfflineTts) : AutoCloseable {

    /**
     * The track playing the current line. A new one is made for every line: on ColorOS a
     * track that has been paused stays faded to silence even after play() and setVolume().
     * Written on the worker thread under [lock]; [interrupt] reads it under [lock].
     */
    private var track: AudioTrack = newTrack()

    private fun newTrack(): AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(tts.sampleRate())
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build(),
        )
        .setBufferSizeInBytes(tts.sampleRate() * Float.SIZE_BYTES * BUFFER_SECONDS)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()

    /** Guards [track] between the worker thread and [interrupt] from the main thread. */
    private val lock = Any()
    private var released = false // guarded by [lock]

    /** What [speak] produced: how long the first sound took, and the whole audio if it finished. */
    class Spoken(val firstSoundMs: Long, val audio: FloatArray?)

    /**
     * Speaks [text] at [speed] (1.0 is normal). Stops early, between sentences, once
     * [keepGoing] turns false.
     */
    fun speak(text: String, speed: Float, keepGoing: () -> Boolean): Spoken {
        if (!keepGoing()) return Spoken(0, null)
        val startedAt = SystemClock.elapsedRealtime()
        var firstSoundAt = 0L
        val parts = ArrayList<FloatArray>()
        var finished = true
        startFresh()
        tts.generateWithCallback(text, SPEAKER_ID, speed) { samples ->
            if (firstSoundAt == 0L) firstSoundAt = SystemClock.elapsedRealtime()
            parts += samples.copyOf()
            if (write(samples, keepGoing)) {
                CONTINUE
            } else {
                finished = false
                STOP
            }
        }
        val audio = if (finished && parts.isNotEmpty()) join(parts) else null
        return Spoken(firstSoundAt - startedAt, audio)
    }

    private fun join(parts: List<FloatArray>): FloatArray {
        val all = FloatArray(parts.sumOf { it.size })
        var at = 0
        parts.forEach { it.copyInto(all, at); at += it.size }
        return all
    }

    /** Makes the audio for [text] without playing it, to play later with [play]. */
    fun render(text: String, speed: Float): FloatArray = tts.generate(text, SPEAKER_ID, speed).samples

    /**
     * Plays [samples], in short slices so [keepGoing] can stop it. Returns false if it was
     * stopped.
     */
    fun play(samples: FloatArray, keepGoing: () -> Boolean): Boolean {
        startFresh()
        return write(samples, keepGoing)
    }

    /**
     * Starts each line on a new track, so nothing left from the old line (a slice can slip in
     * just as [interrupt] runs) leaks into it, and no ColorOS fade-out carries over.
     */
    private fun startFresh() = synchronized(lock) {
        if (released) return
        track.release()
        track = newTrack()
        track.play()
    }

    private fun write(samples: FloatArray, keepGoing: () -> Boolean): Boolean {
        val slice = tts.sampleRate() / SLICES_PER_SECOND
        var offset = 0
        while (offset < samples.size) {
            if (!keepGoing()) return false
            val count = minOf(slice, samples.size - offset)
            track.write(samples, offset, count, AudioTrack.WRITE_BLOCKING)
            offset += count
        }
        return true
    }

    /** Silences speech at once. Safe to call from any thread, even after [close]. */
    fun interrupt() = synchronized(lock) {
        if (released) return
        track.pause()
        track.flush()
    }

    override fun close() {
        synchronized(lock) {
            released = true
            track.release()
        }
        tts.release()
    }

    companion object {
        /** Kokoro v1.0 speaker "hf_alpha": an Indian woman's voice, reading English text. */
        private const val SPEAKER_ID = 31
        private const val BUFFER_SECONDS = 30
        private const val SLICES_PER_SECOND = 10
        private const val THREADS = 4
        private const val STOP = 0
        private const val CONTINUE = 1

        /** Loads the voice from [dir], laid out as [VoiceModelStore] keeps it. */
        fun load(dir: File): NeuralVoice {
            val kokoro = OfflineTtsKokoroModelConfig().apply {
                model = File(dir, VoiceModelStore.MODEL).absolutePath
                voices = File(dir, VoiceModelStore.VOICES).absolutePath
                tokens = File(dir, VoiceModelStore.TOKENS).absolutePath
                lexicon = File(dir, VoiceModelStore.LEXICON).absolutePath
                dataDir = File(dir, VoiceModelStore.ESPEAK_DATA).absolutePath
                lang = "en-us"
            }
            val config = OfflineTtsConfig().apply {
                model = OfflineTtsModelConfig().apply {
                    this.kokoro = kokoro
                    numThreads = THREADS
                    provider = "cpu"
                }
                // One sentence per chunk, so playback starts after the first sentence.
                maxNumSentences = 1
            }
            return NeuralVoice(OfflineTts(null, config))
        }
    }
}
