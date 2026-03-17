package com.example.sdk_voz

import com.example.sdk_voz.domain.engines.LlmEngine
import com.example.sdk_voz.domain.engines.SttEngine
import com.example.sdk_voz.domain.engines.SttResult
import com.example.sdk_voz.domain.engines.TtsEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/**
 * High-level facade over the STT → LLM → TTS voice pipeline.
 *
 * This is the single public surface the app module needs to import from the sdk-voz
 * library. All engine complexity is encapsulated here; the consumer only works with
 * three Spanish-named operations: [escucharYProcesar], [pensar], and [hablar].
 *
 * [llmEngine] and [ttsEngine] are optional. When null, [pensar] returns an empty
 * flow and [hablar]/[callar] are no-ops, allowing STT-only or partial pipeline use.
 *
 * @param sttEngine Engine that converts an audio stream to text.  Required.
 * @param llmEngine Engine that generates a response for a text prompt.  Optional.
 * @param ttsEngine Engine that synthesises and plays back speech.  Optional.
 */
class ProcesadorVozCore(
    private val sttEngine: SttEngine,
    private val llmEngine: LlmEngine? = null,
    private val ttsEngine: TtsEngine? = null,
) {

    // ── Observable TTS state ─────────────────────────────────────────────────

    /**
     * Emits `true` while the TTS engine has items pending synthesis or playback.
     * Emits a single `false` and completes immediately when [ttsEngine] is null.
     */
    val isHablando: Flow<Boolean>
        get() = ttsEngine?.isQueueActive ?: flowOf(false)

    /**
     * Emits a human-readable message whenever TTS synthesis or playback fails.
     * Returns an empty flow when [ttsEngine] is null.
     */
    val erroresTts: Flow<String>
        get() = ttsEngine?.errors ?: emptyFlow()

    // ── Pipeline operations ───────────────────────────────────────────────────

    /**
     * Transcribes the given audio stream and returns the first final transcription.
     *
     * Suspends until a [SttResult.Final] is emitted by the STT engine, which
     * happens once the audio stream closes (i.e. after the caller stops recording).
     *
     * @param audioStream Cold flow of raw PCM frames from the microphone.
     * @return The recognised text, or an empty string on silence.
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
     * Collect this flow to drive both the live-text display and the sentence-
     * buffered TTS queue. Returns [emptyFlow] when no [llmEngine] is configured.
     *
     * @param texto        The user utterance or prompt to send to the model.
     * @param systemPrompt Optional system-level instruction for the model.
     */
    fun pensar(texto: String, systemPrompt: String = ""): Flow<String> =
        llmEngine?.sendMessage(
            systemPrompt = systemPrompt,
            history      = emptyList(),
            userMessage  = texto,
        ) ?: emptyFlow()

    /**
     * Enqueues [texto] for TTS synthesis and playback.
     *
     * Returns immediately; playback happens asynchronously inside the engine.
     * No-op when no [ttsEngine] is configured or when [texto] is blank.
     */
    fun hablar(texto: String) {
        ttsEngine?.enqueue(texto)
    }

    /**
     * Stops any in-progress TTS playback and clears all pending sentences.
     * No-op when no [ttsEngine] is configured.
     */
    fun callar() {
        ttsEngine?.cancelAndClearQueue()
    }
}
