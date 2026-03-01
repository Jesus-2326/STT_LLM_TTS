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
import java.io.File

/**
 * Local STT engine backed by whisper.cpp via JNI.
 *
 * ## Model loading
 * The model binary (.bin) must be placed in `app/src/main/assets/`. On first use it is
 * copied to [Context.getCacheDir] so the native layer can open it by file-system path.
 *
 * ## Transcription lifecycle (batch)
 * Audio is accumulated for up to [MAX_RECORDING_DURATION_MS], normalised to Float32
 * PCM in [-1, 1], passed to [transcribe] (JNI), then the context is freed.
 * The context pointer is always released in a `finally` block to prevent native leaks.
 *
 * @param context   Application context — used for asset access and cacheDir resolution.
 * @param modelFilename Asset filename, e.g. `"ggml-tiny.bin"` or `"ggml-base.bin"`.
 */
class WhisperLocalSttEngine(
    private val context: Context,
    val modelFilename: String,
) : SttEngine {

    companion object {
        private const val TAG = "WhisperLocalSttEngine"
        private const val MAX_RECORDING_DURATION_MS = 30_000L

        init {
            // Load the shared library produced by the CMake build.
            // Must match the name in add_library(whisper-jni SHARED ...).
            System.loadLibrary("whisper-jni")
        }

        // ── JNI declarations ─────────────────────────────────────────────────
        // @JvmStatic keeps the JNI symbol name as:
        //   Java_..._WhisperLocalSttEngine_<methodName>(JNIEnv*, jclass, ...)
        // without the $Companion infix that would appear without the annotation.

        /** Loads a whisper model and returns an opaque native pointer (0 = failure). */
        @JvmStatic external fun initContext(modelPath: String): Long

        /**
         * Runs inference on [audioData] (Float32 PCM [-1, 1], 16 kHz mono).
         * Uses the context previously created by [initContext].
         * Returns the full transcript string (may be empty on failure).
         */
        @JvmStatic external fun transcribe(contextPtr: Long, audioData: FloatArray): String

        /** Releases the native whisper_context created by [initContext]. */
        @JvmStatic external fun freeContext(contextPtr: Long)
    }

    // ── SttEngine implementation ──────────────────────────────────────────────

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

        emit(SttResult.Partial("Processing with Whisper ($modelFilename)…"))

        // ── 2. Normalise 16-bit PCM → Float32 [-1, 1] (whisper.cpp input format) ─
        val floatSamples = FloatArray(allSamples.size) { i -> allSamples[i] / 32768.0f }

        // ── 3. Ensure the model is available at a file-system path ────────────
        val modelPath = try {
            copyModelToCache(modelFilename)
        } catch (e: Exception) {
            Log.e(TAG, "Could not prepare model '$modelFilename'", e)
            emit(SttResult.Error("Model not available: ${e.message}"))
            return@flow
        }

        // ── 4. Native inference (init → transcribe → free) ───────────────────
        val ctxPtr = initContext(modelPath)
        if (ctxPtr == 0L) {
            emit(SttResult.Error("Failed to load Whisper model: $modelPath"))
            return@flow
        }

        try {
            val text = transcribe(ctxPtr, floatSamples)
            emit(SttResult.Final(text.trim(), System.currentTimeMillis() - startTime))
        } finally {
            // Always free the native context — even if transcribe() throws.
            freeContext(ctxPtr)
        }
    }.flowOn(Dispatchers.Default) // CPU-bound work stays off the Main thread

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Copies [modelFilename] from assets into [Context.getCacheDir] the first time it is
     * requested, then returns the absolute path of the cached file on every call.
     *
     * Using cacheDir (rather than filesDir) signals to the OS that the file is
     * re-creatable and may be evicted under storage pressure.
     */
    private fun copyModelToCache(modelFilename: String): String {
        val cached = File(context.cacheDir, modelFilename)
        if (!cached.exists()) {
            Log.i(TAG, "Copying '$modelFilename' from assets → ${cached.absolutePath}")
            context.assets.open(modelFilename).use { input ->
                cached.outputStream().use { output -> input.copyTo(output) }
            }
            Log.i(TAG, "Model cached successfully (${cached.length()} bytes)")
        }
        return cached.absolutePath
    }
}
