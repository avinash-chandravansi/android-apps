package com.pulse.card.feed

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference

/**
 * Small language model on the phone (Gemma 3 1B or similar .task file) via MediaPipe.
 * Runs on the CPU and is only opened for a batch, then closed to give the memory back.
 */
class LocalLlm private constructor(private val llm: LlmInference) : AutoCloseable {
    fun generate(prompt: String): String = llm.generateResponse(prompt)
    override fun close() = runCatching { llm.close() }.let {}

    companion object {
        fun open(ctx: Context, path: String): LocalLlm = LocalLlm(LlmInference.createFromOptions(ctx,
            LlmInference.LlmInferenceOptions.builder()
                .setModelPath(path)
                .setMaxTokens(768)
                .setPreferredBackend(LlmInference.Backend.CPU)
                .build()))
    }
}
