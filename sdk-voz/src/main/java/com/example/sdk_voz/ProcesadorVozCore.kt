package com.example.sdk_voz

import com.example.sdk_voz.domain.engines.LlmEngine
import com.example.sdk_voz.domain.engines.SttEngine
import com.example.sdk_voz.domain.engines.SttResult
import com.example.sdk_voz.domain.engines.TtsEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first

/**
 * High-level facade over the STT → LLM → TTS voice pipeline.
 *
 * Intended for library consumers that don't want to wire the individual engine
 * interfaces together manually. The app's Hilt DI module provides the concrete
 * implementations; this class is engine-agnostic.
 *
 * @param sttEngine Engine that converts audio to text.
 * @param llmEngine Engine that generates a response for a text prompt.
 * @param ttsEngine Engine that plays back synthesised speech.
 */
class ProcesadorVozCore(
    private val sttEngine: SttEngine,
    private val llmEngine: LlmEngine,
    private val ttsEngine: TtsEngine,
) {

    /**
     * Transcribes the given audio stream and returns the first final transcription.
     *
     * Suspends until a [SttResult.Final] is emitted or the flow completes.
     * Throws if [SttResult.Error] is emitted before any final result.
     */
    suspend fun escucharYProcesar(audioStream: Flow<ShortArray>): String {
        val result = sttEngine.transcribe(audioStream)
            .filterIsInstance<SttResult.Final>()
            .first()
        return result.text
    }

    /**
     * Sends [texto] to the LLM and returns a cold [Flow] of response tokens.
     *
     * @param texto       The user utterance or prompt.
     * @param systemPrompt Optional system-level instruction for the model.
     */
    fun pensar(texto: String, systemPrompt: String = ""): Flow<String> =
        llmEngine.sendMessage(
            systemPrompt = systemPrompt,
            history      = emptyList(),
            userMessage  = texto,
        )

    /**
     * Enqueues [texto] for TTS synthesis and playback.
     * Returns immediately; playback happens asynchronously in the engine's queue.
     */
    fun hablar(texto: String) {
        ttsEngine.enqueue(texto)
    }
}
