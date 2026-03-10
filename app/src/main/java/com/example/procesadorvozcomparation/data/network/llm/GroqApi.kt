package com.example.procesadorvozcomparation.data.network.llm

import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Streaming

/**
 * Retrofit interface for the Groq Chat Completions endpoint.
 *
 * Groq's API is wire-compatible with OpenAI's Chat Completions format.
 * Base URL: https://api.groq.com/openai/
 * Auth: Bearer token injected via an OkHttp interceptor in AppModule.
 */
interface GroqApi {

    @POST("v1/chat/completions")
    suspend fun chatCompletion(@Body request: ChatRequest): ChatResponse

    /** Streaming completions via SSE — identical format to OpenAI. */
    @POST("v1/chat/completions")
    @Streaming
    suspend fun chatCompletionStream(@Body request: ChatRequest): ResponseBody
}
