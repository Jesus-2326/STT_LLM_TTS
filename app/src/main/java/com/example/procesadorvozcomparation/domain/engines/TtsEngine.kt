package com.example.procesadorvozcomparation.domain.engines

/**
 * Abstraction for a Text-to-Speech engine.
 *
 * Implementations can be local (e.g. Android TTS) or cloud-based
 * (e.g. OpenAI TTS, Deepgram Aura). The engine converts a text string
 * into raw PCM audio bytes ready for playback via [android.media.AudioTrack].
 */
interface TtsEngine {

    /**
     * Synthesizes the given text into raw audio bytes.
     *
     * @param text The text to convert to speech.
     * @return [TtsResult] containing PCM audio data or an error.
     */
    suspend fun synthesize(text: String): TtsResult
}

/** Represents the possible outcomes of a TTS engine. */
sealed interface TtsResult {
    /**
     * Synthesis succeeded.
     *
     * @param audioData Raw 16-bit signed PCM audio bytes.
     * @param sampleRate Sample rate in Hz (e.g. 16000, 24000).
     * @param latencyMs Time from request to first byte received.
     */
    data class Success(
        val audioData: ByteArray,
        val sampleRate: Int,
        val latencyMs: Long,
    ) : TtsResult

    /** An error occurred during synthesis. */
    data class Error(val message: String, val cause: Throwable? = null) : TtsResult
}
