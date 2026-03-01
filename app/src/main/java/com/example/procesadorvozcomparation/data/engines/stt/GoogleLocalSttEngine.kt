package com.example.procesadorvozcomparation.data.engines.stt

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.procesadorvozcomparation.domain.engines.SttEngine
import com.example.procesadorvozcomparation.domain.engines.SttResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

/**
 * Baseline STT engine powered by Android's built-in [SpeechRecognizer].
 *
 * ## Important implementation note
 * [SpeechRecognizer] manages the microphone internally through its own Intent-based
 * pipeline. For this reason, **the [audioStream] parameter is intentionally ignored** in
 * this implementation — the recogniser captures audio directly from the hardware mic.
 * All other implementations of [SttEngine] that accept raw PCM (e.g. Whisper, Deepgram)
 * will consume [audioStream] normally.
 *
 * ## Threading
 * [SpeechRecognizer] must be created, used, and destroyed on the **Main thread**.
 * This class uses [withContext] + [Handler] to guarantee that invariant regardless of
 * which dispatcher the collector uses.
 *
 * @param context Application context — must not be an Activity context to avoid leaks.
 */
class GoogleLocalSttEngine(private val context: Context) : SttEngine {

    companion object {
        private const val TAG = "GoogleLocalSttEngine"
    }

    override fun transcribe(audioStream: Flow<ShortArray>): Flow<SttResult> = callbackFlow {
        val startTime = System.currentTimeMillis()
        var recognizer: SpeechRecognizer? = null

        // RecognitionListener callbacks are delivered on the Main thread by the OS.
        val listener = object : RecognitionListener {

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?: return
                trySend(SttResult.Partial(partial))
            }

            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?: ""
                trySend(SttResult.Final(text, System.currentTimeMillis() - startTime))
                close()
            }

            override fun onError(errorCode: Int) {
                Log.e(TAG, "SpeechRecognizer.onError — code: $errorCode | reason: ${mapSpeechError(errorCode)}")
                trySend(SttResult.Error(mapSpeechError(errorCode)))
                close()
            }
        }

        // SpeechRecognizer must be set up on the Main thread.
        withContext(Dispatchers.Main) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer?.setRecognitionListener(listener)
            recognizer?.startListening(buildRecognizerIntent())
        }

        // awaitClose is called when the collector cancels. Cleanup must also be on Main.
        awaitClose {
            Handler(Looper.getMainLooper()).post {
                recognizer?.stopListening()
                recognizer?.destroy()
                recognizer = null
            }
        }
    }

    // ---------------------------------------------------------------------------
    // Private helpers
    // ---------------------------------------------------------------------------

    private fun buildRecognizerIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        // Explicit locale — avoids ERROR_LANGUAGE_NOT_SUPPORTED (code 12) on devices
        // that lack a default offline language pack.
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
        // DISABLED: pure offline mode (ERROR 12 on this device even with es-MX pack installed).
        // Re-enable when Whisper.cpp is integrated as the true offline engine.
        // putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        // Emit partial results so the UI can show live transcription.
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    }

    /** Maps [SpeechRecognizer] error codes to human-readable messages. */
    private fun mapSpeechError(errorCode: Int): String = when (errorCode) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
        SpeechRecognizer.ERROR_CLIENT -> "Client-side error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Insufficient permissions"
        SpeechRecognizer.ERROR_NETWORK -> "Network error"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech match found"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer is busy"
        SpeechRecognizer.ERROR_SERVER -> "Server error"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech input detected (timeout)"
        else -> "Unknown speech recognizer error (code $errorCode)"
    }
}
