package com.example.procesadorvozcomparation.data.network.llm

import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Streaming

/**
 * Retrofit interface for the Google Gemini REST API.
 *
 * Base URL: https://generativelanguage.googleapis.com/
 * Auth: query parameter `key` (not a Bearer header).
 */
interface GeminiApi {

    @POST("v1beta/models/gemini-1.5-flash:generateContent")
    suspend fun generateContent(
        @Query("key") apiKey: String,
        @Body request: GeminiRequest,
    ): GeminiResponse

    /**
     * Streaming variant — returns a JSON array of [GeminiResponse] objects
     * streamed incrementally. Use brace-counting to extract each complete object.
     */
    @POST("v1beta/models/gemini-1.5-flash:streamGenerateContent")
    @Streaming
    suspend fun streamGenerateContent(
        @Query("key") apiKey: String,
        @Body request: GeminiRequest,
    ): ResponseBody
}
