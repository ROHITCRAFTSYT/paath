package com.paath.app.llm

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
 * Both calls block: run them off the main thread. Errors from the runtime surface as
 * exceptions; the caller falls back to the built-in coach.
 */
class LlmCoach private constructor(private val engine: Engine) : AutoCloseable {

    /** One reply to [prompt], in a fresh conversation so earlier pages don't leak in. */
    fun reply(system: String, prompt: String): String {
        val config = ConversationConfig(
            systemInstruction = Contents.of(system),
            samplerConfig = SamplerConfig(topK = TOP_K, topP = TOP_P, temperature = TEMPERATURE),
            maxOutputToken = MAX_OUTPUT_TOKENS,
            thinkingConfig = ThinkingConfig(enableThinking = false),
        )
        return engine.createConversation(config).use { conversation ->
            conversation.sendMessage(prompt).contents.contents
                .filterIsInstance<Content.Text>()
                .joinToString("") { it.text }
        }
    }

    override fun close() = engine.close()

    companion object {
        private const val TOP_K = 40
        private const val TOP_P = 0.9
        private const val TEMPERATURE = 0.6
        private const val MAX_OUTPUT_TOKENS = 220
        private const val MAX_TOKENS = 1024

        /** Loads the model on the GPU, or on the CPU if this phone's GPU path fails. */
        fun load(modelFile: File, cacheDir: File): LlmCoach {
            val gpu = runCatching { start(modelFile, cacheDir, Backend.GPU()) }
            return LlmCoach(gpu.getOrNull() ?: start(modelFile, cacheDir, Backend.CPU()))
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
