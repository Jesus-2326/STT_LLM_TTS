package com.example.procesadorvozcomparation.domain.engines

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Abstraction for a Text-to-Speech engine with an internal audio queue.
 *
 * Callers enqueue sentences as they arrive; the engine synthesises and plays
 * them sequentially without gaps. Use [isQueueActive] to observe playback state.
 */
interface TtsEngine {

    /**
     * `true` while one or more items are pending synthesis or playback.
     * Transitions to `false` when the queue drains or [cancelAndClearQueue] is called.
     */
    val isQueueActive: StateFlow<Boolean>

    /**
     * Emits a human-readable error message whenever synthesis or playback fails.
     * The ViewModel should collect this to update [TtsUiState.Error].
     */
    val errors: SharedFlow<String>

    /**
     * Adds [text] to the synthesis queue. Returns immediately.
     * Ignored when [text] is blank.
     */
    fun enqueue(text: String)

    /**
     * Stops any in-progress playback, drains all pending items, and resets state.
     * A new consumer coroutine is started so the engine is ready to accept future calls.
     */
    fun cancelAndClearQueue()
}
