package com.example.procesadorvozcomparation.data.network.tts

import com.google.gson.annotations.SerializedName

data class GoogleTtsSynthesisInput(
    @SerializedName("text") val text: String,
)

data class GoogleTtsVoiceParams(
    @SerializedName("languageCode") val languageCode: String = "es-ES",
    @SerializedName("name")         val name: String = "es-ES-Journey-D",
)

data class GoogleTtsAudioConfig(
    @SerializedName("audioEncoding") val audioEncoding: String = "MP3",
)

data class GoogleTtsRequest(
    @SerializedName("input")       val input: GoogleTtsSynthesisInput,
    @SerializedName("voice")       val voice: GoogleTtsVoiceParams = GoogleTtsVoiceParams(),
    @SerializedName("audioConfig") val audioConfig: GoogleTtsAudioConfig = GoogleTtsAudioConfig(),
)

/** Response from the GCP Text-to-Speech API. [audioContent] is Base64-encoded MP3. */
data class GoogleTtsResponse(
    @SerializedName("audioContent") val audioContent: String,
)
