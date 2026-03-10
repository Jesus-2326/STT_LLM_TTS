package com.example.procesadorvozcomparation.data.network.tts

import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Streaming

/**
 * Retrofit interface for the Deepgram Aura TTS REST endpoint.
 *
 * Base URL: https://api.deepgram.com/
 * Auth: Authorization: Token <key> — injected via OkHttp interceptor in AppModule.
 * Response: raw audio stream (MP3/WAV) — [Streaming] prevents OkHttp buffering.
 */
interface DeepgramTtsApi {

    @POST("v1/speak")
    @Streaming
    suspend fun synthesize(
        @Query("model") model: String,
        @Body request: DeepgramTtsRequest,
    ): ResponseBody
}
