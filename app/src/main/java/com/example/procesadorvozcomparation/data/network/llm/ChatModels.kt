package com.example.procesadorvozcomparation.data.network.llm

import com.google.gson.annotations.SerializedName

// ── Shared request / response models for OpenAI and DeepSeek ─────────────────
// Both APIs are wire-compatible; only the base URL and model name differ.

data class ChatMessage(
    @SerializedName("role")    val role: String,
    @SerializedName("content") val content: String,
)

data class ChatRequest(
    @SerializedName("model")    val model: String,
    @SerializedName("messages") val messages: List<ChatMessage>,
    @SerializedName("stream")   val stream: Boolean = false,
)

data class ChatResponse(
    @SerializedName("choices") val choices: List<ChatChoice>,
)

data class ChatChoice(
    @SerializedName("message") val message: ChatMessage,
)
