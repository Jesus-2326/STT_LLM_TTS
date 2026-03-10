package com.example.procesadorvozcomparation.data.engines.tts

import android.content.Context
import android.media.MediaPlayer
import android.util.Base64
import android.util.Log
import com.example.procesadorvozcomparation.data.network.tts.GoogleTtsApi
import com.example.procesadorvozcomparation.data.network.tts.GoogleTtsRequest
import com.example.procesadorvozcomparation.data.network.tts.GoogleTtsSynthesisInput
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
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * TTS engine backed by the Google Cloud Text-to-Speech API (es-ES-Journey-D voice).
 *
 * Architecture mirrors [OpenAiTtsEngine]:
 * - [Channel.UNLIMITED] queue holds sentences waiting for synthesis.
 * - A single consumer coroutine processes items sequentially:
 *     1. POST /v1/text:synthesize → JSON response with Base64-encoded MP3.
 *     2. Check [Response.isSuccessful]; throw with error body on failure.
 *     3. Decode Base64 audio and write to a temp file.
 *     4. Play the file with [MediaPlayer]; await completion.
 *     5. Delete the temp file.
 * - Synthesis/playback errors are emitted on [errors] so the ViewModel can
 *   surface them in the UI via [TtsUiState.Error].
 */
class GoogleTtsEngine(
    private val api: GoogleTtsApi,
    private val apiKey: String,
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
        @Suppress("ControlFlowWithEmptyBody")
        while (queue.tryReceive().isSuccess) { /* drain */ }
        pendingCount.set(0)
        _isQueueActive.value = false
        startConsumer()
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun startConsumer() {
        consumerJob = engineScope.launch { processQueue() }
    }

    private suspend fun processQueue() {
        for (text in queue) {
            try {
                synthesizeAndPlay(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Google TTS unknown error"
                Log.e(TAG, "Error for \"${text.take(40)}\": $msg", e)
                _errors.tryEmit(msg)
            } finally {
                if (pendingCount.decrementAndGet() == 0) {
                    _isQueueActive.value = false
                }
            }
        }
    }

    private suspend fun synthesizeAndPlay(text: String) {
        Log.d(TAG, "Synthesising ${text.length} chars: \"${text.take(40)}\"")
        val response = api.synthesize(
            apiKey = apiKey,
            request = GoogleTtsRequest(input = GoogleTtsSynthesisInput(text)),
        )
        if (!response.isSuccessful) {
            val errorBody = response.errorBody()?.string() ?: "no error body"
            val msg = "Google TTS HTTP ${response.code()}: $errorBody"
            Log.e(TAG, msg)
            throw Exception(msg)
        }
        val audioContent = response.body()?.audioContent
            ?: throw Exception("Google TTS: empty response body")
        val audioBytes = Base64.decode(audioContent, Base64.DEFAULT)
        val tempFile = File.createTempFile("gcp_tts_", ".mp3", context.cacheDir)
        try {
            tempFile.writeBytes(audioBytes)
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
        private const val TAG = "GoogleTtsEngine"
    }
}
