package com.example.procesadorvozcomparation.data.network.llm

import com.example.procesadorvozcomparation.data.network.tts.TtsRequest
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Streaming

/** Retrofit interface for OpenAI Chat Completions and TTS endpoints. */
interface OpenAiApi {

    @POST("v1/chat/completions")
    suspend fun chatCompletion(@Body request: ChatRequest): ChatResponse

    /**
     * Streaming chat completions via SSE.
     * [Streaming] prevents OkHttp from buffering the entire response body so
     * the caller can read tokens incrementally via [ResponseBody.source].
     */
    @POST("v1/chat/completions")
    @Streaming
    suspend fun chatCompletionStream(@Body request: ChatRequest): ResponseBody

    /**
     * Synthesises text to speech.
     * Returns raw MP3 bytes — Retrofit skips JSON conversion for [ResponseBody].
     */
    @POST("v1/audio/speech")
    suspend fun generateSpeech(@Body request: TtsRequest): ResponseBody
}
