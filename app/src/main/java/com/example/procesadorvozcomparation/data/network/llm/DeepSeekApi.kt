package com.example.procesadorvozcomparation.data.network.llm

import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Streaming

/**
 * Retrofit interface for the DeepSeek Chat Completions endpoint.
 *
 * DeepSeek's API is wire-compatible with OpenAI's format; only the base URL
 * (https://api.deepseek.com/) and model name (deepseek-chat) differ.
 */
interface DeepSeekApi {

    @POST("v1/chat/completions")
    suspend fun chatCompletion(@Body request: ChatRequest): ChatResponse

    /**
     * Streaming chat completions via SSE (same format as OpenAI).
     */
    @POST("v1/chat/completions")
    @Streaming
    suspend fun chatCompletionStream(@Body request: ChatRequest): ResponseBody
}
