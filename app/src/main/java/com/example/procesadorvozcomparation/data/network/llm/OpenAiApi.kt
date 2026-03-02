package com.example.procesadorvozcomparation.data.network.llm

import com.example.procesadorvozcomparation.data.network.tts.TtsRequest
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.POST

/** Retrofit interface for OpenAI Chat Completions and TTS endpoints. */
interface OpenAiApi {

    @POST("v1/chat/completions")
    suspend fun chatCompletion(@Body request: ChatRequest): ChatResponse

    /**
     * Synthesises text to speech.
     * Returns a raw [ResponseBody] (MP3 bytes) — Retrofit skips JSON conversion
     * automatically when the return type is [ResponseBody].
     */
    @POST("v1/audio/speech")
    suspend fun generateSpeech(@Body request: TtsRequest): ResponseBody
}
