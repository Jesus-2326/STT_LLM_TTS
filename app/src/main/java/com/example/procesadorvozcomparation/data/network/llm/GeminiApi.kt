package com.example.procesadorvozcomparation.data.network.llm

import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Retrofit interface for the Google Gemini generateContent REST endpoint.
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
}
