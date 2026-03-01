package com.example.procesadorvozcomparation.domain.engines

import kotlinx.coroutines.flow.Flow

/**
 * Abstraction for a Large Language Model engine.
 *
 * Implementations can be local (e.g. Gemma on-device) or cloud-based
 * (e.g. OpenAI GPT, DeepSeek, Gemini API). The engine accepts a text
 * prompt and emits response tokens as they arrive.
 */
interface LlmEngine {

    /**
     * Sends a text prompt to the engine and streams back the response.
     *
     * @param prompt The user's text input.
     * @return Flow of [LlmResult] representing streamed tokens or completion.
     */
    fun sendMessage(prompt: String): Flow<LlmResult>
}

/** Represents the possible outcomes of an LLM engine. */
sealed interface LlmResult {
    /** A single streamed token or text chunk from the model. */
    data class Token(val text: String) : LlmResult

    /** The model has finished responding; includes full text and total latency. */
    data class Complete(val fullText: String, val latencyMs: Long) : LlmResult

    /** An error occurred during inference. */
    data class Error(val message: String, val cause: Throwable? = null) : LlmResult
}
