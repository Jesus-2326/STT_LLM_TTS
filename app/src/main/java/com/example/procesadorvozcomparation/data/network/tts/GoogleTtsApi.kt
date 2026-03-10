package com.example.procesadorvozcomparation.data.network.tts

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/** Retrofit interface for the Google Cloud Text-to-Speech REST API. */
interface GoogleTtsApi {
    /**
     * POST https://texttospeech.googleapis.com/v1/text:synthesize
     *
     * Returns `Response<T>` so callers can inspect [Response.isSuccessful] and
     * extract [Response.errorBody] for detailed error reporting.
     * Auth is passed via the `X-Goog-Api-Key` header (avoids URL-encoding issues
     * that can invalidate the key when passed as a query parameter).
     */
    @POST("v1/text:synthesize")
    suspend fun synthesize(
        @Header("X-Goog-Api-Key") apiKey: String,
        @Body request: GoogleTtsRequest,
    ): Response<GoogleTtsResponse>
}
