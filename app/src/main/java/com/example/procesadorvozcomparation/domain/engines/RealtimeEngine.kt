package com.example.procesadorvozcomparation.domain.engines

import kotlinx.coroutines.flow.StateFlow

/**
 * Abstraction for an end-to-end realtime voice engine.
 *
 * Unlike the modular pipeline (STT → LLM → TTS), a realtime engine maintains a
 * single persistent WebSocket connection that handles audio input and audio output
 * in a single round-trip.
 *
 * Implementations update [connectionState] as the session progresses.
 */
interface RealtimeEngine {

    /** Observable connection lifecycle state. */
    val connectionState: StateFlow<RealtimeConnectionState>

    /**
     * Opens the WebSocket connection and begins the session.
     * [connectionState] transitions to [RealtimeConnectionState.Connecting]
     * immediately, then to [RealtimeConnectionState.Connected] on success.
     */
    fun connect()

    /**
     * Streams a chunk of raw 16-bit little-endian PCM audio to the remote endpoint.
     * Silently ignored when not [RealtimeConnectionState.Connected].
     */
    fun sendAudioChunk(pcmData: ByteArray)

    /**
     * Closes the WebSocket connection gracefully.
     * [connectionState] returns to [RealtimeConnectionState.Idle].
     */
    fun disconnect()
}

/** Lifecycle states for a [RealtimeEngine] connection. */
sealed interface RealtimeConnectionState {
    data object Idle       : RealtimeConnectionState
    data object Connecting : RealtimeConnectionState
    data object Connected  : RealtimeConnectionState
    data class  Error(val message: String) : RealtimeConnectionState
}
