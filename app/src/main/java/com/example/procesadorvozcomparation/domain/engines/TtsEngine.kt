package com.example.procesadorvozcomparation.domain.engines

/**
 * Abstraction for a Text-to-Speech engine.
 *
 * Implementations handle both synthesis and playback internally so the caller
 * only needs to await completion of [synthesizeAndPlay].
 */
interface TtsEngine {

    /**
     * Synthesises [text] to audio and plays it to completion, then returns.
     *
     * The function suspends while audio is playing; cancelling the parent
     * coroutine stops playback immediately.
     *
     * @param text The text to convert to speech.
     * @throws Exception on network failure, MediaPlayer error, or I/O error.
     */
    suspend fun synthesizeAndPlay(text: String)
}
