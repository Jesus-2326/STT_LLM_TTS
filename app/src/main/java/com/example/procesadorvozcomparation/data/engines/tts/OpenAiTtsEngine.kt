package com.example.procesadorvozcomparation.data.engines.tts

import android.content.Context
import android.media.MediaPlayer
import android.util.Log
import com.example.procesadorvozcomparation.data.network.llm.OpenAiApi
import com.example.procesadorvozcomparation.data.network.tts.TtsRequest
import com.example.procesadorvozcomparation.domain.engines.TtsEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import retrofit2.HttpException
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * TTS engine backed by the OpenAI Speech API (tts-1 / nova voice).
 *
 * Architecture:
 * - A [Channel] of type [Channel.UNLIMITED] holds sentences waiting to be synthesised.
 * - A single consumer coroutine (running on [engineScope]) processes items in order:
 *     1. POST /v1/audio/speech → raw MP3 bytes.
 *     2. Stream bytes to a temp file in the app cache.
 *     3. Play the file with [MediaPlayer]; await completion.
 *     4. Delete the temp file.
 * - [pendingCount] tracks items queued + in-progress; [isQueueActive] mirrors whether
 *   the count is > 0.
 * - [cancelAndClearQueue] cancels the consumer, drains the channel, resets the counter,
 *   and restarts the consumer ready for future use.
 */
class OpenAiTtsEngine(
    private val api: OpenAiApi,
    private val context: Context,
) : TtsEngine {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<String>(Channel.UNLIMITED)
    private val pendingCount = AtomicInteger(0)

    private val _isQueueActive = MutableStateFlow(false)
    override val isQueueActive: StateFlow<Boolean> = _isQueueActive.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val errors: SharedFlow<String> = _errors.asSharedFlow()

    private var consumerJob: Job? = null

    init {
        startConsumer()
    }

    // ── TtsEngine implementation ──────────────────────────────────────────────

    override fun enqueue(text: String) {
        if (text.isBlank()) return
        pendingCount.incrementAndGet()
        _isQueueActive.value = true
        queue.trySend(text)
    }

    override fun cancelAndClearQueue() {
        consumerJob?.cancel()
        // Drain any items still in the channel.
        @Suppress("ControlFlowWithEmptyBody")
        while (queue.tryReceive().isSuccess) { /* drain */ }
        pendingCount.set(0)
        _isQueueActive.value = false
        // Restart consumer so the engine is ready for future enqueues.
        startConsumer()
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun startConsumer() {
        consumerJob = engineScope.launch { processQueue() }
    }

    private suspend fun processQueue() {
        for (text in queue) {
            try {
                downloadAndPlay(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                val body = e.response()?.errorBody()?.string() ?: e.message()
                val msg = "OpenAI TTS ${e.code()}: $body"
                Log.e(TAG, msg)
                _errors.tryEmit(msg)
            } catch (e: Exception) {
                val msg = e.message ?: "OpenAI TTS unknown error"
                Log.e(TAG, msg, e)
                _errors.tryEmit(msg)
            } finally {
                if (pendingCount.decrementAndGet() == 0) {
                    _isQueueActive.value = false
                }
            }
        }
    }

    private suspend fun downloadAndPlay(text: String) {
        Log.d(TAG, "Synthesising ${text.length} chars: \"${text.take(40)}\"")
        val responseBody = api.generateSpeech(TtsRequest(input = text))
        val tempFile = File.createTempFile("tts_", ".mp3", context.cacheDir)
        try {
            tempFile.outputStream().use { out ->
                responseBody.byteStream().copyTo(out)
            }
            Log.d(TAG, "Audio saved (${tempFile.length()} bytes)")
            playFile(tempFile.absolutePath)
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Prepares and plays the MP3 at [path], suspending until playback finishes.
     * Cancellation stops playback and releases resources immediately.
     */
    private suspend fun playFile(path: String) {
        val player = MediaPlayer()
        try {
            player.setDataSource(path)
            player.prepare()
            suspendCancellableCoroutine { cont ->
                player.setOnCompletionListener {
                    Log.d(TAG, "Playback complete")
                    cont.resume(Unit)
                }
                player.setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                    if (cont.isActive) cont.resumeWithException(
                        Exception("MediaPlayer error ($what / $extra)")
                    )
                    true
                }
                cont.invokeOnCancellation {
                    if (player.isPlaying) player.stop()
                }
                player.start()
            }
        } finally {
            player.release()
        }
    }

    companion object {
        private const val TAG = "OpenAiTtsEngine"
    }
}
