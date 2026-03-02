package com.example.procesadorvozcomparation.data.engines.realtime

import android.util.Log
import com.example.procesadorvozcomparation.domain.engines.RealtimeConnectionState
import com.example.procesadorvozcomparation.domain.engines.RealtimeEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString

/**
 * Realtime engine backed by the OpenAI Realtime API (WebSocket, gpt-4o-realtime-preview).
 *
 * Connection URL: wss://api.openai.com/v1/realtime?model=gpt-4o-realtime-preview-2024-10-01
 * Required headers:
 *   - Authorization: Bearer <key>
 *   - OpenAI-Beta: realtime=v1
 *
 * This implementation is a skeleton: it establishes the WebSocket connection and
 * logs incoming JSON events. Audio sending via [sendAudioChunk] is wired but the
 * full input_audio_buffer and response handling will be implemented in a later
 * iteration.
 *
 * @param httpClient Shared [OkHttpClient] from DI — auth is added per-request via headers.
 * @param apiKey     OpenAI API key from BuildConfig.
 */
class OpenAiRealtimeEngine(
    private val httpClient: OkHttpClient,
    private val apiKey: String,
) : RealtimeEngine {

    private val _connectionState =
        MutableStateFlow<RealtimeConnectionState>(RealtimeConnectionState.Idle)
    override val connectionState: StateFlow<RealtimeConnectionState> =
        _connectionState.asStateFlow()

    private var webSocket: WebSocket? = null

    // ── RealtimeEngine implementation ─────────────────────────────────────────

    override fun connect() {
        if (_connectionState.value is RealtimeConnectionState.Connected ||
            _connectionState.value is RealtimeConnectionState.Connecting) {
            Log.w(TAG, "connect() called while already connecting/connected — ignored")
            return
        }

        Log.d(TAG, "Opening realtime WebSocket…")
        _connectionState.value = RealtimeConnectionState.Connecting

        val request = Request.Builder()
            .url("wss://api.openai.com/v1/realtime?model=gpt-4o-realtime-preview-2024-10-01")
            .header("Authorization", "Bearer $apiKey")
            .header("OpenAI-Beta", "realtime=v1")
            .build()

        webSocket = httpClient.newWebSocket(request, listener)
    }

    override fun sendAudioChunk(pcmData: ByteArray) {
        if (_connectionState.value !is RealtimeConnectionState.Connected) return
        webSocket?.send(pcmData.toByteString())
    }

    override fun disconnect() {
        Log.d(TAG, "Disconnecting realtime WebSocket…")
        webSocket?.close(CLOSE_NORMAL, "User ended session")
        webSocket = null
        _connectionState.value = RealtimeConnectionState.Idle
    }

    // ── WebSocket listener ────────────────────────────────────────────────────

    private val listener = object : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            Log.d(TAG, "Realtime session opened (HTTP ${response.code})")
            _connectionState.value = RealtimeConnectionState.Connected
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            // Skeleton: log every incoming JSON event.
            // TODO: parse event type and dispatch (response.audio.delta, etc.)
            Log.d(TAG, "← $text")
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            Log.d(TAG, "Realtime WebSocket closing ($code / $reason)")
            webSocket.close(CLOSE_NORMAL, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            Log.d(TAG, "Realtime WebSocket closed ($code / $reason)")
            _connectionState.value = RealtimeConnectionState.Idle
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            Log.e(TAG, "Realtime WebSocket failure", t)
            _connectionState.value =
                RealtimeConnectionState.Error(t.message ?: "WebSocket error")
        }
    }

    companion object {
        private const val TAG = "OpenAiRealtimeEngine"
        private const val CLOSE_NORMAL = 1000
    }
}
