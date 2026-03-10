package com.example.procesadorvozcomparation.data.network.tts

import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Streaming

/**
 * Retrofit interface for the ElevenLabs TTS streaming endpoint.
 *
 * Base URL: https://api.elevenlabs.io/
 * Auth: xi-api-key header — injected via OkHttp interceptor in AppModule.
 * Response: raw audio stream (MP3) — [Streaming] prevents OkHttp from buffering.
 */
interface ElevenLabsApi {

    @POST("v1/text-to-speech/{voiceId}/stream")
    @Streaming
    suspend fun synthesize(
        @Path("voiceId") voiceId: String,
        @Body request: ElevenLabsTtsRequest,
    ): ResponseBody
}
