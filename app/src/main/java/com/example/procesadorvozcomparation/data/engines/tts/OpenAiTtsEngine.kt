package com.example.procesadorvozcomparation.data.engines.tts

import android.content.Context
import android.media.MediaPlayer
import android.util.Log
import com.example.procesadorvozcomparation.data.network.llm.OpenAiApi
import com.example.procesadorvozcomparation.data.network.tts.TtsRequest
import com.example.procesadorvozcomparation.domain.engines.TtsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * TTS engine backed by the OpenAI Speech API (tts-1 / nova voice).
 *
 * Pipeline per call:
 *   1. POST /v1/audio/speech → raw MP3 bytes in ResponseBody.
 *   2. Stream bytes to a temp file in the app cache directory.
 *   3. Play the file with [MediaPlayer]; suspend until playback completes.
 *   4. Release [MediaPlayer] and delete the temp file in a finally block.
 *
 * The entire operation runs on [Dispatchers.IO] so blocking calls (file I/O,
 * MediaPlayer.prepare) never touch the main thread.
 */
class OpenAiTtsEngine(
    private val api: OpenAiApi,
    private val context: Context,
) : TtsEngine {

    override suspend fun synthesizeAndPlay(text: String) = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        Log.d(TAG, "Synthesising ${text.length} chars…")

        val responseBody = api.generateSpeech(TtsRequest(input = text))

        val tempFile = File.createTempFile("tts_", ".mp3", context.cacheDir)
        try {
            tempFile.outputStream().use { out ->
                responseBody.byteStream().copyTo(out)
            }
            Log.d(TAG, "Audio saved (${tempFile.length()} bytes, ${System.currentTimeMillis() - startTime} ms)")
            playFile(tempFile.absolutePath)
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Prepares and plays the MP3 at [path], suspending until playback finishes.
     * Cancellation stops playback and releases resources immediately.
     */
    private suspend fun playFile(path: String) {
        val player = MediaPlayer()
        try {
            player.setDataSource(path)
            player.prepare()   // blocking — acceptable on Dispatchers.IO
            suspendCancellableCoroutine { cont ->
                player.setOnCompletionListener {
                    Log.d(TAG, "Playback complete")
                    cont.resume(Unit)
                }
                player.setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                    if (cont.isActive) cont.resumeWithException(
                        Exception("MediaPlayer error ($what / $extra)")
                    )
                    true
                }
                cont.invokeOnCancellation {
                    if (player.isPlaying) player.stop()
                }
                player.start()
            }
        } finally {
            player.release()
        }
    }

    companion object {
        private const val TAG = "OpenAiTtsEngine"
    }
}
