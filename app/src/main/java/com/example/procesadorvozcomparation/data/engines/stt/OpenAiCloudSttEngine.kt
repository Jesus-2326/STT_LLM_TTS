package com.example.procesadorvozcomparation.data.engines.stt

import android.util.Log
import com.example.procesadorvozcomparation.domain.engines.SttEngine
import com.example.procesadorvozcomparation.domain.engines.SttResult
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Cloud STT engine that sends accumulated PCM audio to the OpenAI Whisper API.
 *
 * ## Lifecycle
 * The engine records audio for up to [MAX_RECORDING_DURATION_MS] seconds (or until
 * the audio stream ends), then builds a WAV file and POSTs it to the transcriptions
 * endpoint. Cancelling the coroutine before collection ends aborts the request.
 *
 * ## API Key
 * Set `val apiKey` inside [transcribe] to your OpenAI key for testing.
 *
 * @param httpClient Shared [OkHttpClient] injected from [com.example.procesadorvozcomparation.di.AppModule].
 */
class OpenAiCloudSttEngine(private val httpClient: OkHttpClient) : SttEngine {

    companion object {
        private const val TAG = "OpenAiCloudSttEngine"
        private const val ENDPOINT = "https://api.openai.com/v1/audio/transcriptions"
        private const val WHISPER_MODEL = "whisper-1"
        private const val SAMPLE_RATE = 16_000
        private const val MAX_RECORDING_DURATION_MS = 30_000L
    }

    override fun transcribe(audioStream: Flow<ShortArray>): Flow<SttResult> = flow {
        val apiKey = "" // TODO: inject via BuildConfig.OPENAI_API_KEY
        val startTime = System.currentTimeMillis()

        emit(SttResult.Partial("Recording… (max ${MAX_RECORDING_DURATION_MS / 1000}s)"))

        // ── 1. Accumulate PCM bytes ───────────────────────────────────────────
        val chunks = mutableListOf<ByteArray>()
        withTimeoutOrNull(MAX_RECORDING_DURATION_MS) {
            audioStream.collect { shorts -> chunks.add(shorts.toPcmBytes()) }
        }

        if (chunks.isEmpty()) {
            emit(SttResult.Error("No audio captured."))
            return@flow
        }

        emit(SttResult.Partial("Sending to OpenAI Whisper…"))

        val pcmBytes = chunks.concat()
        val wavBytes = buildWavBytes(pcmBytes)

        // ── 2. Build multipart request ────────────────────────────────────────
        val requestBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", WHISPER_MODEL)
            .addFormDataPart(
                name     = "file",
                filename = "audio.wav",
                body     = wavBytes.toRequestBody("audio/wav".toMediaType()),
            )
            .addFormDataPart("language", "es")
            .build()

        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Authorization", "Bearer $apiKey")
            .post(requestBody)
            .build()

        // ── 3. Execute and parse ──────────────────────────────────────────────
        val response = httpClient.executeSuspend(request)
        response.use { res ->
            val body = res.body?.string() ?: ""
            if (!res.isSuccessful) {
                Log.e(TAG, "HTTP ${res.code}: $body")
                emit(SttResult.Error("OpenAI error ${res.code}: $body"))
                return@flow
            }
            val text = com.google.gson.Gson()
                .fromJson(body, OpenAiTranscriptionResponse::class.java)
                .text
                .orEmpty()
            emit(SttResult.Final(text, System.currentTimeMillis() - startTime))
        }
    }.flowOn(Dispatchers.IO)

    // ---------------------------------------------------------------------------
    // Private helpers
    // ---------------------------------------------------------------------------

    /** Wraps [OkHttpClient.newCall] in a suspendable coroutine. */
    private suspend fun OkHttpClient.executeSuspend(request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) =
                    cont.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) =
                    cont.resume(response)
            })
        }

    /** Converts a [ShortArray] of 16-bit PCM samples to a little-endian [ByteArray]. */
    private fun ShortArray.toPcmBytes(): ByteArray = ByteArray(size * 2) { i ->
        val sample = this[i / 2]
        if (i % 2 == 0) (sample.toInt() and 0xFF).toByte()
        else (sample.toInt() shr 8 and 0xFF).toByte()
    }

    /** Flattens a list of byte arrays into one contiguous array. */
    private fun List<ByteArray>.concat(): ByteArray {
        val total = sumOf { it.size }
        val result = ByteArray(total)
        var offset = 0
        forEach { chunk -> chunk.copyInto(result, offset); offset += chunk.size }
        return result
    }

    /**
     * Builds a valid RIFF/WAV container around raw 16-bit mono PCM data.
     * Header is 44 bytes; total file = 44 + [pcmBytes].size.
     */
    private fun buildWavBytes(pcmBytes: ByteArray): ByteArray {
        val numChannels: Short = 1
        val bitsPerSample: Short = 16
        val byteRate = SAMPLE_RATE * numChannels * bitsPerSample / 8
        val blockAlign = (numChannels * bitsPerSample / 8).toShort()
        return ByteArray(44 + pcmBytes.size).also { wav ->
            ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(36 + pcmBytes.size)         // ChunkSize
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)                         // Subchunk1Size (PCM)
                putShort(1)                        // AudioFormat   (PCM = 1)
                putShort(numChannels)
                putInt(SAMPLE_RATE)
                putInt(byteRate)
                putShort(blockAlign)
                putShort(bitsPerSample)
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(pcmBytes.size)              // Subchunk2Size
                put(pcmBytes)
            }
        }
    }

    // ── Response models ─────────────────────────────────────────────────────

    private data class OpenAiTranscriptionResponse(
        @SerializedName("text") val text: String?,
    )
}
