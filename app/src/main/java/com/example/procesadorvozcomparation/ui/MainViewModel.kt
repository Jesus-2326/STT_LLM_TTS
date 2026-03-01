package com.example.procesadorvozcomparation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.procesadorvozcomparation.data.audio.AudioRecorder
import com.example.procesadorvozcomparation.data.engines.stt.DeepgramCloudSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.GoogleLocalSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.OpenAiCloudSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.WhisperLocalSttEngine
import com.example.procesadorvozcomparation.di.WhisperBase
import com.example.procesadorvozcomparation.di.WhisperTiny
import com.example.procesadorvozcomparation.domain.engines.SttEngine
import com.example.procesadorvozcomparation.domain.engines.SttResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import javax.inject.Inject

// ---------------------------------------------------------------------------
// Provider enum
// ---------------------------------------------------------------------------

/** All supported STT engines, shown in the UI dropdown. */
enum class SttProvider(val label: String) {
    GOOGLE("Google (Hybrid)"),
    WHISPER_LOCAL_TINY("Whisper Tiny (Local)"),
    WHISPER_LOCAL_BASE("Whisper Base (Local)"),
    OPENAI_CLOUD("OpenAI Whisper (Cloud)"),
    DEEPGRAM("Deepgram (Cloud)"),
}

// ---------------------------------------------------------------------------
// ViewModel
// ---------------------------------------------------------------------------

/**
 * Drives the main benchmark screen.
 *
 * All five STT engines are injected as concrete types. [selectProvider] switches
 * the active engine at runtime without restarting the app. The ViewModel decides
 * which audio stream to pass to each engine:
 *
 * - [SttProvider.GOOGLE]             → [emptyFlow] (SpeechRecognizer owns the mic)
 * - All other providers              → [AudioRecorder] stream converted to [ShortArray]
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    private val audioRecorder: AudioRecorder,
    private val googleStt: GoogleLocalSttEngine,
    @WhisperTiny private val whisperTiny: WhisperLocalSttEngine,
    @WhisperBase  private val whisperBase: WhisperLocalSttEngine,
    private val openAiStt: OpenAiCloudSttEngine,
    private val deepgramStt: DeepgramCloudSttEngine,
) : ViewModel() {

    private val _selectedProvider = MutableStateFlow(SttProvider.GOOGLE)
    val selectedProvider: StateFlow<SttProvider> = _selectedProvider.asStateFlow()

    private val _uiState = MutableStateFlow<MainUiState>(MainUiState.Idle)
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var recognitionJob: Job? = null

    /**
     * Flag that controls the audio stream lifecycle for PCM-based engines.
     * Setting it to `false` completes the [AudioRecorder] flow gracefully, allowing
     * batch engines (OpenAI, Whisper) to finish processing before the job ends.
     */
    private val isRecordingFlow = MutableStateFlow(false)

    // ── Public API ───────────────────────────────────────────────────────────

    /**
     * Switches the active engine. Any ongoing session is hard-cancelled first
     * because the user is actively abandoning it to try a different engine.
     * The UI resets to [MainUiState.Idle].
     */
    fun selectProvider(provider: SttProvider) {
        isRecordingFlow.value = false
        recognitionJob?.cancel()
        recognitionJob = null
        _selectedProvider.value = provider
        _uiState.value = MainUiState.Idle
    }

    /** Starts a recording / recognition session with the currently selected engine. */
    fun startRecording() {
        if (_uiState.value is MainUiState.Recording) return
        recognitionJob?.cancel()
        isRecordingFlow.value = true
        recognitionJob = viewModelScope.launch {
            _uiState.value = MainUiState.Recording
            val provider = _selectedProvider.value
            try {
                activeEngine(provider)
                    .transcribe(audioStreamFor(provider))
                    .collect { result ->
                        _uiState.value = when (result) {
                            is SttResult.Partial -> MainUiState.Transcribing(result.text)
                            is SttResult.Final   -> MainUiState.Result(result.text, result.latencyMs)
                            is SttResult.Error   -> MainUiState.Error(result.message)
                        }
                    }
            } catch (e: CancellationException) {
                throw e // must not swallow; lets coroutine cancel cleanly
            } catch (e: Exception) {
                _uiState.value = MainUiState.Error(e.message ?: "Unexpected error")
            }
        }
    }

    /**
     * Stops the audio stream gracefully by flipping [isRecordingFlow] to `false`.
     *
     * This completes the [AudioRecorder] flow naturally, so batch engines
     * (OpenAI, Whisper) can finish uploading / processing the already-captured audio
     * before the job ends. The coroutine is NOT cancelled here.
     *
     * If the UI is still in [MainUiState.Recording] (no partial results yet), it is
     * advanced to [MainUiState.Transcribing] so the user sees feedback while waiting.
     */
    fun stopRecording() {
        isRecordingFlow.value = false
        if (_uiState.value is MainUiState.Recording) {
            _uiState.value = MainUiState.Transcribing("Processing audio…")
        }
    }

    /** Clears a displayed result or error and returns to [MainUiState.Idle]. */
    fun reset() {
        _uiState.value = MainUiState.Idle
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private fun activeEngine(provider: SttProvider): SttEngine = when (provider) {
        SttProvider.GOOGLE             -> googleStt
        SttProvider.WHISPER_LOCAL_TINY -> whisperTiny
        SttProvider.WHISPER_LOCAL_BASE -> whisperBase
        SttProvider.OPENAI_CLOUD       -> openAiStt
        SttProvider.DEEPGRAM           -> deepgramStt
    }

    /**
     * Returns the appropriate audio stream for the given provider.
     *
     * [SttProvider.GOOGLE] receives an empty flow because [GoogleLocalSttEngine]
     * manages the microphone through [android.speech.SpeechRecognizer] internally.
     * Every other engine receives the [AudioRecorder] output converted to [ShortArray].
     *
     * [AudioRecorder.startRecording] is a cold flow — it only opens the hardware mic
     * when the engine starts collecting.
     */
    private fun audioStreamFor(provider: SttProvider): Flow<ShortArray> =
        if (provider == SttProvider.GOOGLE) {
            emptyFlow()
        } else {
            audioRecorder.startRecording()
                .takeWhile { isRecordingFlow.value }
                .map { bytes -> bytes.toPcmShortArray() }
        }

    /** Converts little-endian 16-bit PCM [ByteArray] → [ShortArray]. */
    private fun ByteArray.toPcmShortArray(): ShortArray =
        ShortArray(size / 2) { i ->
            ((this[i * 2].toInt() and 0xFF) or (this[i * 2 + 1].toInt() shl 8)).toShort()
        }
}

// ---------------------------------------------------------------------------
// UI State
// ---------------------------------------------------------------------------

/** Represents every possible state of the main benchmark screen. */
sealed interface MainUiState {
    data object Idle : MainUiState
    data object Recording : MainUiState
    data class Transcribing(val partialText: String) : MainUiState
    data class Result(val text: String, val latencyMs: Long) : MainUiState
    data class Error(val message: String) : MainUiState
}
