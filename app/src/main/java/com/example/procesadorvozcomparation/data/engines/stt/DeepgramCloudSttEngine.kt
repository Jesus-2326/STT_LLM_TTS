package com.example.procesadorvozcomparation.data.engines.stt

import android.util.Log
import com.example.procesadorvozcomparation.domain.engines.SttEngine
import com.example.procesadorvozcomparation.domain.engines.SttResult
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString

/**
 * Real-time cloud STT engine that streams PCM audio to the Deepgram API via WebSocket.
 *
 * ## Streaming lifecycle
 * 1. A WebSocket connection is opened to the Deepgram endpoint.
 * 2. A child coroutine streams audio chunks from [audioStream] as binary WebSocket frames.
 * 3. Deepgram emits interim and final transcripts as JSON text frames, which are mapped
 *    to [SttResult.Partial] and [SttResult.Final] respectively.
 * 4. After [MAX_STREAM_DURATION_MS] (or when the audio stream ends), a `CloseStream`
 *    message is sent and the connection closes gracefully.
 *
 * ## API Key
 * Set `val apiKey` inside [transcribe] to your Deepgram key for testing.
 *
 * @param httpClient Shared [OkHttpClient] injected from [com.example.procesadorvozcomparation.di.AppModule].
 */
class DeepgramCloudSttEngine(private val httpClient: OkHttpClient) : SttEngine {

    companion object {
        private const val TAG = "DeepgramCloudSttEngine"
        private const val WS_URL =
            "wss://api.deepgram.com/v1/listen" +
                    "?language=es" +
                    "&encoding=linear16" +
                    "&sample_rate=16000" +
                    "&channels=1" +
                    "&interim_results=true"
        private const val MAX_STREAM_DURATION_MS = 30_000L
    }

    private val gson = Gson()

    override fun transcribe(audioStream: Flow<ShortArray>): Flow<SttResult> = callbackFlow {
        val apiKey = "" // TODO: inject via BuildConfig.DEEPGRAM_API_KEY
        val startTime = System.currentTimeMillis()
        var webSocket: WebSocket? = null

        // ── WebSocket listener (callbacks on OkHttp's internal thread) ────────
        val listener = object : WebSocketListener() {

            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "WebSocket opened")
                trySend(SttResult.Partial("Connected to Deepgram — listening…"))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                parseDeepgramResponse(text, startTime)?.let { trySend(it) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket closing: $code / $reason")
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket closed: $code / $reason")
                close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "WebSocket failure", t)
                trySend(SttResult.Error("WebSocket error: ${t.message}"))
                close(t)
            }
        }

        // ── Open connection ───────────────────────────────────────────────────
        val request = Request.Builder()
            .url(WS_URL)
            .header("Authorization", "Token $apiKey")
            .build()
        webSocket = httpClient.newWebSocket(request, listener)

        // ── Stream audio in a child coroutine ─────────────────────────────────
        // ProducerScope is a CoroutineScope, so launch is available here.
        launch {
            try {
                withTimeoutOrNull(MAX_STREAM_DURATION_MS) {
                    audioStream.collect { shorts ->
                        val bytes = ByteArray(shorts.size * 2) { i ->
                            val s = shorts[i / 2]
                            if (i % 2 == 0) (s.toInt() and 0xFF).toByte()
                            else (s.toInt() shr 8 and 0xFF).toByte()
                        }
                        webSocket?.send(bytes.toByteString())
                    }
                }
                // Signal end of audio so Deepgram returns the final transcript.
                webSocket?.send("""{"type":"CloseStream"}""")
                Log.d(TAG, "CloseStream sent — waiting for final results")
            } catch (e: CancellationException) {
                throw e // let coroutine machinery handle it
            } catch (e: Exception) {
                Log.e(TAG, "Error while streaming audio", e)
                trySend(SttResult.Error("Audio streaming error: ${e.message}"))
                close(e)
            }
        }

        awaitClose {
            Log.d(TAG, "awaitClose — cancelling WebSocket")
            webSocket?.cancel()
        }
    }.flowOn(Dispatchers.IO)

    // ---------------------------------------------------------------------------
    // Private helpers
    // ---------------------------------------------------------------------------

    /**
     * Parses a Deepgram JSON response frame into an [SttResult], or returns null
     * if the frame contains no transcript (e.g. metadata or keep-alive frames).
     */
    private fun parseDeepgramResponse(json: String, startTime: Long): SttResult? {
        return try {
            val response = gson.fromJson(json, DeepgramResponse::class.java)
            val transcript = response.channel
                ?.alternatives
                ?.firstOrNull()
                ?.transcript
                ?.trim()

            if (transcript.isNullOrBlank()) return null

            if (response.isFinal && response.speechFinal) {
                SttResult.Final(transcript, System.currentTimeMillis() - startTime)
            } else {
                SttResult.Partial(transcript)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not parse Deepgram frame: $json", e)
            null
        }
    }

    // ── Response models ─────────────────────────────────────────────────────

    private data class DeepgramResponse(
        @SerializedName("channel")      val channel: DeepgramChannel?,
        @SerializedName("is_final")     val isFinal: Boolean = false,
        @SerializedName("speech_final") val speechFinal: Boolean = false,
    )

    private data class DeepgramChannel(
        @SerializedName("alternatives") val alternatives: List<DeepgramAlternative>?,
    )

    private data class DeepgramAlternative(
        @SerializedName("transcript") val transcript: String?,
        @SerializedName("confidence") val confidence: Double = 0.0,
    )
}
