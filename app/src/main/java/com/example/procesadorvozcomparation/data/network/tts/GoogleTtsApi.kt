package com.example.procesadorvozcomparation.data.network.tts

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query

/** Retrofit interface for the Google Cloud Text-to-Speech REST API. */
interface GoogleTtsApi {
    /**
     * POST https://texttospeech.googleapis.com/v1/text:synthesize
     *
     * Returns `Response<T>` so callers can inspect [Response.isSuccessful] and
     * extract [Response.errorBody] for detailed error reporting.
     * Auth is passed as a `?key=` query parameter (no interceptor needed).
     */
    @POST("v1/text:synthesize")
    suspend fun synthesize(
        @Query("key") apiKey: String,
        @Body request: GoogleTtsRequest,
    ): Response<GoogleTtsResponse>
}
