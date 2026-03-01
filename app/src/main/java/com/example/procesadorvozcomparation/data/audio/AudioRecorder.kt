package com.example.procesadorvozcomparation.data.audio

import android.Manifest
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

/**
 * Captures raw PCM audio from the device microphone and exposes it as a [Flow].
 *
 * Configuration is fixed for Whisper compatibility:
 *  - Sample rate : 16 000 Hz
 *  - Channel     : MONO
 *  - Encoding    : PCM 16-bit signed
 */
class AudioRecorder(private val context: Context) {

    companion object {
        const val SAMPLE_RATE = 16_000          // Hz — required by Whisper
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        private const val BUFFER_MULTIPLIER = 4 // extra headroom to prevent overruns
    }

    /**
     * Starts capturing audio and emits [ByteArray] chunks on the [Dispatchers.IO] thread.
     *
     * The flow is cold: recording only begins when a collector subscribes, and stops
     * automatically when the collector cancels or the scope is destroyed.
     *
     * @throws AudioRecorderException if the permission is missing or [AudioRecord] fails to init.
     */
    fun startRecording(): Flow<ByteArray> = flow {
        // 1. Permission guard
        val permissionState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        )
        if (permissionState != PackageManager.PERMISSION_GRANTED) {
            throw AudioRecorderException("RECORD_AUDIO permission is not granted.")
        }

        // 2. Calculate the minimum hardware buffer size
        val minBufferBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT
        )
        if (minBufferBytes == AudioRecord.ERROR_BAD_VALUE || minBufferBytes == AudioRecord.ERROR) {
            throw AudioRecorderException(
                "AudioRecord.getMinBufferSize returned an error ($minBufferBytes). " +
                        "The device may not support this audio configuration."
            )
        }

        val bufferSizeBytes = minBufferBytes * BUFFER_MULTIPLIER

        // 3. Build the AudioRecord instance
        val audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            bufferSizeBytes
        )

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            throw AudioRecorderException("AudioRecord failed to initialise. State: ${audioRecord.state}")
        }

        // 4. Record loop — runs on Dispatchers.IO (see flowOn below)
        val buffer = ByteArray(bufferSizeBytes)
        try {
            audioRecord.startRecording()
            while (currentCoroutineContext().isActive) {
                val bytesRead = audioRecord.read(buffer, 0, bufferSizeBytes)
                when {
                    bytesRead > 0 -> emit(buffer.copyOf(bytesRead))
                    bytesRead == AudioRecord.ERROR_INVALID_OPERATION ->
                        throw AudioRecorderException("AudioRecord.read: ERROR_INVALID_OPERATION")
                    bytesRead == AudioRecord.ERROR_BAD_VALUE ->
                        throw AudioRecorderException("AudioRecord.read: ERROR_BAD_VALUE")
                    bytesRead == AudioRecord.ERROR_DEAD_OBJECT ->
                        throw AudioRecorderException("AudioRecord.read: ERROR_DEAD_OBJECT — hardware disconnected")
                    // bytesRead == 0 or other values: skip silently
                }
            }
        } finally {
            // Guaranteed cleanup whether cancelled, completed, or errored
            if (audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                audioRecord.stop()
            }
            audioRecord.release()
        }
    }.flowOn(Dispatchers.IO)
}

/** Thrown when [AudioRecorder] cannot start or encounters a fatal read error. */
class AudioRecorderException(message: String, cause: Throwable? = null) : Exception(message, cause)
