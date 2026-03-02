package com.example.procesadorvozcomparation.data.network.tts

import com.google.gson.annotations.SerializedName

// ── OpenAI TTS REST API models ────────────────────────────────────────────────
// POST https://api.openai.com/v1/audio/speech
// Response: raw MP3 bytes (ResponseBody)

data class TtsRequest(
    @SerializedName("model") val model: String = "tts-1",
    @SerializedName("input") val input: String,
    @SerializedName("voice") val voice: String = "nova",
)
