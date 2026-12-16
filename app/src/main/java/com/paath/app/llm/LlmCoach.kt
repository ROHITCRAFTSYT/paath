package com.paath.app.llm

import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File

/**
 * The on-device language model behind the coach. Loading takes a few seconds, so it is
 * created only when the child opens the coach (not while reading) and closed when the coach
 * closes, which keeps memory, battery and heat down during reading.
 *
 * Both calls block: run them off the main thread, one at a time. Errors from the runtime
 * surface as exceptions; the caller falls back to the built-in coach.
 */
class LlmCoach private constructor(
    private val modelFile: File,
    private val cacheDir: File,
    private var engine: Engine?,
    private var onGpu: Boolean,
) : AutoCloseable {

    /**
     * One reply to [prompt], in a fresh conversation so earlier pages don't leak in.
     *
     * Some phones load the model on the GPU but then fail to generate on it (a missing GPU
     * driver library shows up only at the first reply). Then the model moves to the CPU once
     * and the reply is retried there.
     */
    fun reply(system: String, prompt: String): String {
        if (!onGpu) return generate(system, prompt)
        return try {
            generate(system, prompt)
        } catch (e: Exception) {
            Log.w(TAG, "GPU reply failed; moving the model to the CPU", e)
            engine?.close()
            engine = null
            onGpu = false
            engine = start(modelFile, cacheDir, Backend.CPU())
            generate(system, prompt)
        }
    }

    private fun generate(system: String, prompt: String): String {
        val config = ConversationConfig(
            systemInstruction = Contents.of(system),
            samplerConfig = SamplerConfig(topK = TOP_K, topP = TOP_P, temperature = TEMPERATURE),
            maxOutputToken = MAX_OUTPUT_TOKENS,
            thinkingConfig = ThinkingConfig(enableThinking = false),
        )
        return checkNotNull(engine) { "The model is closed" }.createConversation(config).use { conversation ->
            conversation.sendMessage(prompt).contents.contents
                .filterIsInstance<Content.Text>()
                .joinToString("") { it.text }
        }
    }

    override fun close() {
        engine?.close()
        engine = null
    }

    companion object {
        private const val TAG = "PaathCoach"
        private const val TOP_K = 40
        private const val TOP_P = 0.9
        private const val TEMPERATURE = 0.6
        private const val MAX_OUTPUT_TOKENS = 220
        private const val MAX_TOKENS = 1024

        /** Loads the model on the GPU, or on the CPU if this phone's GPU path fails. */
        fun load(modelFile: File, cacheDir: File): LlmCoach {
            val gpu = try {
                start(modelFile, cacheDir, Backend.GPU())
            } catch (e: Exception) {
                Log.w(TAG, "GPU load failed; using the CPU", e)
                null
            }
            return if (gpu != null) {
                LlmCoach(modelFile, cacheDir, gpu, onGpu = true)
            } else {
                LlmCoach(modelFile, cacheDir, start(modelFile, cacheDir, Backend.CPU()), onGpu = false)
            }
        }

        private fun start(modelFile: File, cacheDir: File, backend: Backend): Engine {
            val engine = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = backend,
                    maxNumTokens = MAX_TOKENS,
                    cacheDir = cacheDir.absolutePath,
                ),
            )
            try {
                engine.initialize()
            } catch (e: Exception) {
                engine.close()
                throw e
            }
            return engine
        }
    }
}
