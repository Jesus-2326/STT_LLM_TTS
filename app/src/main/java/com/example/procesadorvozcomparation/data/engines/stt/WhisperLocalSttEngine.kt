package com.example.procesadorvozcomparation.data.engines.stt

import android.content.Context
import android.util.Log
import com.example.procesadorvozcomparation.domain.engines.SttEngine
import com.example.procesadorvozcomparation.domain.engines.SttResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Local STT engine backed by whisper.cpp (via JNI).
 *
 * ## Model loading
 * The model binary (.bin) must be placed in `app/src/main/assets/`.
 * At transcription time the model is copied to [Context.getFilesDir] on first use,
 * because native code requires a file-system path rather than an asset stream.
 *
 * ## JNI status
 * The C++/JNI bridge is not yet implemented. A placeholder result is returned so
 * the app compiles and the UI selector works end-to-end.
 *
 * @param context Application context used to resolve assets and filesDir.
 * @param modelName Asset filename, e.g. `"whisper-tiny.bin"` or `"whisper-base.bin"`.
 */
class WhisperLocalSttEngine(
    private val context: Context,
    val modelName: String,
) : SttEngine {

    companion object {
        private const val TAG = "WhisperLocalSttEngine"
        /** Maximum time to collect audio before processing begins. */
        private const val MAX_RECORDING_DURATION_MS = 30_000L
    }

    override fun transcribe(audioStream: Flow<ShortArray>): Flow<SttResult> = flow {
        val startTime = System.currentTimeMillis()
        emit(SttResult.Partial("Recording… (max ${MAX_RECORDING_DURATION_MS / 1000}s)"))

        // ── 1. Collect PCM audio ──────────────────────────────────────────────
        val allSamples = mutableListOf<Short>()
        withTimeoutOrNull(MAX_RECORDING_DURATION_MS) {
            audioStream.collect { chunk -> chunk.forEach { allSamples.add(it) } }
        }

        if (allSamples.isEmpty()) {
            emit(SttResult.Error("No audio captured."))
            return@flow
        }

        emit(SttResult.Partial("Processing with Whisper ($modelName)…"))

        // ── 2. Normalise 16-bit PCM → Float32 [-1, 1] (Whisper input format) ─
        val floatSamples = FloatArray(allSamples.size) { i ->
            allSamples[i] / 32768.0f
        }

        // ── 3. Resolve model path in filesDir ─────────────────────────────────
        val modelFile = java.io.File(context.filesDir, modelName)
        if (!modelFile.exists()) {
            // Copy from assets on first use (required for JNI file-path access).
            try {
                context.assets.open(modelName).use { input ->
                    modelFile.outputStream().use { output -> input.copyTo(output) }
                }
                Log.i(TAG, "Model extracted to: ${modelFile.absolutePath}")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to extract model '$modelName' from assets", e)
                emit(SttResult.Error("Model file not found in assets: $modelName"))
                return@flow
            }
        }

        // ── 4. JNI call (not yet implemented) ────────────────────────────────
        // TODO: Implement JNI call to whisper.cpp
        //   val result = WhisperJni.transcribe(
        //       modelPath  = modelFile.absolutePath,
        //       samples    = floatSamples,
        //       sampleRate = AudioRecorder.SAMPLE_RATE
        //   )
        val placeholderText = "[Whisper placeholder — JNI not yet implemented | model: $modelName | samples: ${floatSamples.size}]"
        Log.d(TAG, "JNI TODO reached. Returning placeholder. $placeholderText")

        emit(SttResult.Final(placeholderText, System.currentTimeMillis() - startTime))
    }.flowOn(Dispatchers.Default) // CPU-bound normalisation runs off the Main thread
}
