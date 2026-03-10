package com.example.procesadorvozcomparation.data.network.tts

import com.google.gson.annotations.SerializedName

/** Request body for the ElevenLabs text-to-speech streaming endpoint. */
data class ElevenLabsTtsRequest(
    @SerializedName("text")     val text: String,
    @SerializedName("model_id") val modelId: String = "eleven_multilingual_v2",
)
