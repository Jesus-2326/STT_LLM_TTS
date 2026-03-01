package com.example.procesadorvozcomparation.domain.engines

import kotlinx.coroutines.flow.Flow

/**
 * Abstraction for a Speech-to-Text engine.
 *
 * Implementations can be local (e.g. Whisper on-device) or cloud-based
 * (e.g. Deepgram, OpenAI Whisper API). The engine consumes a stream of
 * raw 16-bit PCM audio samples and emits transcription results.
 */
interface SttEngine {

    /**
     * Processes a stream of PCM audio samples and emits transcription results.
     *
     * @param audioStream Flow of raw 16-bit signed PCM audio samples.
     * @return Flow of [SttResult] with partial or final transcriptions.
     */
    fun transcribe(audioStream: Flow<ShortArray>): Flow<SttResult>
}

/** Represents the possible outcomes of an STT engine. */
sealed interface SttResult {
    /** Intermediate transcription, may change as more audio arrives. */
    data class Partial(val text: String) : SttResult

    /** Final, confirmed transcription for a spoken segment. */
    data class Final(val text: String, val latencyMs: Long) : SttResult

    /** An error occurred during transcription. */
    data class Error(val message: String, val cause: Throwable? = null) : SttResult
}
