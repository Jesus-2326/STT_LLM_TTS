package com.example.procesadorvozcomparation.data.network.llm

import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Retrofit interface for the DeepSeek Chat Completions endpoint.
 *
 * DeepSeek's API is wire-compatible with OpenAI's format; only the base URL
 * (https://api.deepseek.com/) and model name (deepseek-chat) differ.
 */
interface DeepSeekApi {
    @POST("v1/chat/completions")
    suspend fun chatCompletion(@Body request: ChatRequest): ChatResponse
}
