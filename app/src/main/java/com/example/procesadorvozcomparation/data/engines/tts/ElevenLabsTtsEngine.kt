package com.example.procesadorvozcomparation.data.engines.tts

import android.content.Context
import android.media.MediaPlayer
import android.util.Log
import com.example.procesadorvozcomparation.data.network.tts.ElevenLabsApi
import com.example.procesadorvozcomparation.data.network.tts.ElevenLabsTtsRequest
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
 * TTS engine backed by the ElevenLabs streaming API (Bella voice, eleven_multilingual_v2).
 *
 * Like Deepgram, ElevenLabs returns a raw audio stream — no Base64 decoding needed.
 * [ResponseBody.byteStream] is copied directly into a temp file and played with [MediaPlayer].
 *
 * Auth: xi-api-key header — injected in AppModule via OkHttp interceptor.
 * Voice ID: EXAVITQu4vr4xnSDxMaL (Bella) — hardcoded as the default voice.
 */
class ElevenLabsTtsEngine(
    private val api: ElevenLabsApi,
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
            } catch (e: HttpException) {
                val body = e.response()?.errorBody()?.string() ?: e.message()
                val msg = "ElevenLabs TTS ${e.code()}: $body"
                Log.e(TAG, msg)
                _errors.tryEmit(msg)
            } catch (e: Exception) {
                val msg = e.message ?: "ElevenLabs TTS unknown error"
                Log.e(TAG, msg, e)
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
        val responseBody = api.synthesize(
            voiceId = VOICE_ID,
            request = ElevenLabsTtsRequest(text),
        )
        val tempFile = File.createTempFile("elevenlabs_tts_", ".mp3", context.cacheDir)
        try {
            responseBody.use { body ->
                tempFile.outputStream().use { out -> body.byteStream().copyTo(out) }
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
        private const val TAG = "ElevenLabsTtsEngine"
        private const val VOICE_ID = "EXAVITQu4vr4xnSDxMaL" // Bella
    }
}
