package com.example.procesadorvozcomparation.data.network.llm

import com.google.gson.annotations.SerializedName

// ── Gemini REST API v1beta models ─────────────────────────────────────────────
// POST https://generativelanguage.googleapis.com/v1beta/models/<model>:generateContent?key=KEY

data class GeminiPart(
    @SerializedName("text") val text: String,
)

data class GeminiContent(
    @SerializedName("parts") val parts: List<GeminiPart>,
    @SerializedName("role")  val role: String = "user",
)

data class GeminiRequest(
    // Optional system-level instructions injected before the conversation.
    // Gemini uses the snake_case key "system_instruction" in the JSON body.
    @SerializedName("system_instruction") val systemInstruction: GeminiContent? = null,
    @SerializedName("contents")           val contents: List<GeminiContent>,
)

data class GeminiCandidate(
    @SerializedName("content") val content: GeminiContent,
)

data class GeminiResponse(
    @SerializedName("candidates") val candidates: List<GeminiCandidate>,
)
