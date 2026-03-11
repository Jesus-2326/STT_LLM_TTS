package com.example.sdk_voz.data.network.tts

import com.google.gson.annotations.SerializedName

/** Request body for the Deepgram TTS (Aura) REST endpoint. */
data class DeepgramTtsRequest(
    @SerializedName("text") val text: String,
)
