package com.example.procesadorvozcomparation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.procesadorvozcomparation.data.audio.AudioRecorder
import com.example.procesadorvozcomparation.data.engines.stt.DeepgramCloudSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.GoogleLocalSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.OpenAiCloudSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.WhisperLocalSttEngine
import com.example.procesadorvozcomparation.di.DeepSeekLlm
import com.example.procesadorvozcomparation.di.GeminiLlm
import com.example.procesadorvozcomparation.di.OpenAiLlm
import com.example.procesadorvozcomparation.di.WhisperBase
import com.example.procesadorvozcomparation.di.WhisperTiny
import com.example.procesadorvozcomparation.domain.engines.ChatTurn
import com.example.procesadorvozcomparation.domain.engines.LlmEngine
import com.example.procesadorvozcomparation.domain.engines.LlmPersona
import com.example.procesadorvozcomparation.domain.engines.LlmResult
import com.example.procesadorvozcomparation.domain.engines.RealtimeConnectionState
import com.example.procesadorvozcomparation.domain.engines.RealtimeEngine
import com.example.procesadorvozcomparation.domain.engines.SttEngine
import com.example.procesadorvozcomparation.domain.engines.SttResult
import com.example.procesadorvozcomparation.domain.engines.TtsEngine
import com.example.procesadorvozcomparation.domain.engines.buildSystemPrompt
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
// Provider enums
// ---------------------------------------------------------------------------

/** All supported STT engines, shown in the STT dropdown. */
enum class SttProvider(val label: String) {
    GOOGLE("Google (Hybrid)"),
    WHISPER_LOCAL_TINY("Whisper Tiny (Local)"),
    WHISPER_LOCAL_BASE("Whisper Base (Local)"),
    OPENAI_CLOUD("OpenAI Whisper (Cloud)"),
    DEEPGRAM("Deepgram (Cloud)"),
}

/** All supported LLM backends, shown in the LLM dropdown. */
enum class LlmProvider(val label: String) {
    NONE("Disabled"),
    OPENAI("OpenAI GPT-4o mini"),
    DEEPSEEK("DeepSeek Chat"),
    GEMINI("Google Gemini 1.5 Flash"),
}

/** All supported TTS backends, shown in the TTS dropdown. */
enum class TtsProvider(val label: String) {
    NONE("Disabled"),
    OPEN_AI("OpenAI TTS (Nova)"),
}

/** Top-level pipeline mode selector. */
enum class AppMode(val label: String) {
    MODULAR("Modular"),
    REALTIME("Realtime"),
}

/** All supported end-to-end realtime providers. */
enum class RealtimeProvider(val label: String) {
    OPENAI_REALTIME("OpenAI Realtime"),
}

// ---------------------------------------------------------------------------
// ViewModel
// ---------------------------------------------------------------------------

@HiltViewModel
class MainViewModel @Inject constructor(
    private val audioRecorder: AudioRecorder,
    // STT engines
    private val googleStt: GoogleLocalSttEngine,
    @WhisperTiny private val whisperTiny: WhisperLocalSttEngine,
    @WhisperBase  private val whisperBase: WhisperLocalSttEngine,
    private val openAiStt: OpenAiCloudSttEngine,
    private val deepgramStt: DeepgramCloudSttEngine,
    // LLM engines
    @OpenAiLlm   private val openAiLlm: LlmEngine,
    @DeepSeekLlm private val deepSeekLlm: LlmEngine,
    @GeminiLlm   private val geminiLlm: LlmEngine,
    // TTS engine
    private val ttsEngine: TtsEngine,
    // Realtime engine
    private val realtimeEngine: RealtimeEngine,
) : ViewModel() {

    init {
        // Mirror the realtime engine's connection state into realtimeUiState so the
        // UI never has to import the domain-level RealtimeConnectionState directly.
        viewModelScope.launch {
            realtimeEngine.connectionState.collect { state ->
                _realtimeUiState.value = when (state) {
                    RealtimeConnectionState.Idle        -> RealtimeUiState.Idle
                    RealtimeConnectionState.Connecting  -> RealtimeUiState.Connecting
                    RealtimeConnectionState.Connected   -> RealtimeUiState.Connected
                    is RealtimeConnectionState.Error    -> RealtimeUiState.Error(state.message)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        realtimeEngine.disconnect()
    }

    // ── STT state ────────────────────────────────────────────────────────────

    private val _selectedProvider = MutableStateFlow(SttProvider.GOOGLE)
    val selectedProvider: StateFlow<SttProvider> = _selectedProvider.asStateFlow()

    private val _uiState = MutableStateFlow<MainUiState>(MainUiState.Idle)
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var recognitionJob: Job? = null
    private val isRecordingFlow = MutableStateFlow(false)

    // ── LLM state ────────────────────────────────────────────────────────────

    private val _selectedLlmProvider = MutableStateFlow(LlmProvider.NONE)
    val selectedLlmProvider: StateFlow<LlmProvider> = _selectedLlmProvider.asStateFlow()

    private val _selectedPersona = MutableStateFlow(LlmPersona.DIRECT_ASSISTANT)
    val selectedPersona: StateFlow<LlmPersona> = _selectedPersona.asStateFlow()

    private val _llmUiState = MutableStateFlow<LlmUiState>(LlmUiState.Idle)
    val llmUiState: StateFlow<LlmUiState> = _llmUiState.asStateFlow()

    private var llmJob: Job? = null

    /** Ordered conversation turns; cleared on persona/provider change and reset. */
    private val chatHistory = mutableListOf<ChatTurn>()

    // ── TTS state ─────────────────────────────────────────────────────────────

    private val _selectedTtsProvider = MutableStateFlow(TtsProvider.NONE)
    val selectedTtsProvider: StateFlow<TtsProvider> = _selectedTtsProvider.asStateFlow()

    private val _ttsUiState = MutableStateFlow<TtsUiState>(TtsUiState.Idle)
    val ttsUiState: StateFlow<TtsUiState> = _ttsUiState.asStateFlow()

    // ── App mode + Realtime state ──────────────────────────────────────────────

    private val _appMode = MutableStateFlow(AppMode.MODULAR)
    val appMode: StateFlow<AppMode> = _appMode.asStateFlow()

    private val _selectedRealtimeProvider = MutableStateFlow(RealtimeProvider.OPENAI_REALTIME)
    val selectedRealtimeProvider: StateFlow<RealtimeProvider> =
        _selectedRealtimeProvider.asStateFlow()

    private val _realtimeUiState = MutableStateFlow<RealtimeUiState>(RealtimeUiState.Idle)
    val realtimeUiState: StateFlow<RealtimeUiState> = _realtimeUiState.asStateFlow()

    // ── Public API ───────────────────────────────────────────────────────────

    fun selectProvider(provider: SttProvider) {
        isRecordingFlow.value = false
        recognitionJob?.cancel()
        recognitionJob = null
        llmJob?.cancel()
        llmJob = null
        _selectedProvider.value = provider
        _uiState.value = MainUiState.Idle
        _llmUiState.value = LlmUiState.Idle
    }

    fun selectLlmProvider(provider: LlmProvider) {
        llmJob?.cancel()
        llmJob = null
        chatHistory.clear()
        _selectedLlmProvider.value = provider
        _llmUiState.value = LlmUiState.Idle
    }

    fun selectPersona(persona: LlmPersona) {
        llmJob?.cancel()
        llmJob = null
        chatHistory.clear()
        _selectedPersona.value = persona
        _llmUiState.value = LlmUiState.Idle
    }

    fun selectTtsProvider(provider: TtsProvider) {
        _selectedTtsProvider.value = provider
        _ttsUiState.value = TtsUiState.Idle
    }

    fun selectAppMode(mode: AppMode) {
        if (mode == _appMode.value) return
        // Clean up whichever side we're leaving.
        if (_appMode.value == AppMode.MODULAR) {
            isRecordingFlow.value = false
            recognitionJob?.cancel(); recognitionJob = null
            llmJob?.cancel();         llmJob         = null
        } else {
            realtimeEngine.disconnect()
        }
        _appMode.value = mode
    }

    fun selectRealtimeProvider(provider: RealtimeProvider) {
        realtimeEngine.disconnect()
        _selectedRealtimeProvider.value = provider
    }

    fun startRealtimeSession() {
        realtimeEngine.connect()
    }

    fun stopRealtimeSession() {
        realtimeEngine.disconnect()
    }

    fun startRecording() {
        if (_uiState.value is MainUiState.Recording) return
        recognitionJob?.cancel()
        llmJob?.cancel()
        llmJob = null
        _llmUiState.value = LlmUiState.Idle
        _ttsUiState.value = TtsUiState.Idle
        isRecordingFlow.value = true

        recognitionJob = viewModelScope.launch {
            _uiState.value = MainUiState.Recording
            val provider = _selectedProvider.value
            try {
                activeSttEngine(provider)
                    .transcribe(audioStreamFor(provider))
                    .collect { result ->
                        when (result) {
                            is SttResult.Partial -> _uiState.value = MainUiState.Transcribing(result.text)
                            is SttResult.Final   -> {
                                _uiState.value = MainUiState.Result(result.text, result.latencyMs)
                                // Auto-pipe the transcription into the active LLM engine.
                                if (_selectedLlmProvider.value != LlmProvider.NONE) {
                                    callLlm(result.text)
                                }
                            }
                            is SttResult.Error   -> _uiState.value = MainUiState.Error(result.message)
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = MainUiState.Error(e.message ?: "Unexpected error")
            }
        }
    }

    fun stopRecording() {
        isRecordingFlow.value = false
        if (_uiState.value is MainUiState.Recording) {
            _uiState.value = MainUiState.Transcribing("Processing audio…")
        }
    }

    fun reset() {
        isRecordingFlow.value = false
        recognitionJob?.cancel()
        recognitionJob = null
        llmJob?.cancel()
        llmJob = null
        chatHistory.clear()
        _uiState.value = MainUiState.Idle
        _llmUiState.value = LlmUiState.Idle
        _ttsUiState.value = TtsUiState.Idle
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private fun activeSttEngine(provider: SttProvider): SttEngine = when (provider) {
        SttProvider.GOOGLE             -> googleStt
        SttProvider.WHISPER_LOCAL_TINY -> whisperTiny
        SttProvider.WHISPER_LOCAL_BASE -> whisperBase
        SttProvider.OPENAI_CLOUD       -> openAiStt
        SttProvider.DEEPGRAM           -> deepgramStt
    }

    private fun activeLlmEngine(): LlmEngine = when (_selectedLlmProvider.value) {
        LlmProvider.OPENAI    -> openAiLlm
        LlmProvider.DEEPSEEK  -> deepSeekLlm
        LlmProvider.GEMINI    -> geminiLlm
        LlmProvider.NONE      -> error("callLlm must not be called when provider is NONE")
    }

    private fun activeTtsEngine(): TtsEngine = when (_selectedTtsProvider.value) {
        TtsProvider.OPEN_AI -> ttsEngine
        TtsProvider.NONE    -> error("activeTtsEngine must not be called when provider is NONE")
    }

    private fun audioStreamFor(provider: SttProvider): Flow<ShortArray> =
        if (provider == SttProvider.GOOGLE) {
            emptyFlow()
        } else {
            audioRecorder.startRecording()
                .takeWhile { isRecordingFlow.value }
                .map { bytes -> bytes.toPcmShortArray() }
        }

    /**
     * Launches the LLM call in a dedicated job so it runs concurrently with
     * the STT result being displayed. Cancelling [llmJob] stops it cleanly.
     *
     * A snapshot of [chatHistory] is taken before the call so that concurrent
     * resets cannot corrupt the in-flight request. Turns are appended only on
     * a successful [LlmResult.Complete] to keep history consistent.
     */
    private fun callLlm(userMessage: String) {
        val systemPrompt = buildSystemPrompt(_selectedPersona.value)
        val historySnapshot = chatHistory.toList()

        llmJob = viewModelScope.launch {
            _llmUiState.value = LlmUiState.Thinking
            try {
                activeLlmEngine()
                    .sendMessage(systemPrompt, historySnapshot, userMessage)
                    .collect { result ->
                        when (result) {
                            is LlmResult.Token    -> {
                                val current = (_llmUiState.value as? LlmUiState.Response)?.text ?: ""
                                _llmUiState.value = LlmUiState.Response(current + result.text, 0L)
                            }
                            is LlmResult.Complete -> {
                                _llmUiState.value =
                                    LlmUiState.Response(result.fullText, result.latencyMs)
                                // Append turns only after a confirmed success.
                                chatHistory.add(ChatTurn("user", userMessage))
                                chatHistory.add(ChatTurn("assistant", result.fullText))
                                // Pipe LLM output into TTS if a provider is selected.
                                if (_selectedTtsProvider.value != TtsProvider.NONE) {
                                    _ttsUiState.value = TtsUiState.Playing
                                    try {
                                        activeTtsEngine().synthesizeAndPlay(result.fullText)
                                        _ttsUiState.value = TtsUiState.Idle
                                    } catch (e: Exception) {
                                        _ttsUiState.value = TtsUiState.Error(e.message ?: "TTS error")
                                    }
                                }
                            }
                            is LlmResult.Error    -> _llmUiState.value =
                                LlmUiState.Error(result.message)
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _llmUiState.value = LlmUiState.Error(e.message ?: "LLM error")
            }
        }
    }

    private fun ByteArray.toPcmShortArray(): ShortArray =
        ShortArray(size / 2) { i ->
            ((this[i * 2].toInt() and 0xFF) or (this[i * 2 + 1].toInt() shl 8)).toShort()
        }
}

// ---------------------------------------------------------------------------
// UI State
// ---------------------------------------------------------------------------

sealed interface MainUiState {
    data object Idle : MainUiState
    data object Recording : MainUiState
    data class Transcribing(val partialText: String) : MainUiState
    data class Result(val text: String, val latencyMs: Long) : MainUiState
    data class Error(val message: String) : MainUiState
}

sealed interface LlmUiState {
    /** No LLM call in progress; card is shown in placeholder state. */
    data object Idle : LlmUiState

    /** Waiting for the API to respond. */
    data object Thinking : LlmUiState

    /** Response received successfully. */
    data class Response(val text: String, val latencyMs: Long) : LlmUiState

    /** An error occurred during the LLM call. */
    data class Error(val message: String) : LlmUiState
}

sealed interface TtsUiState {
    /** No TTS playback in progress. */
    data object Idle : TtsUiState

    /** Audio is currently being synthesised or played. */
    data object Playing : TtsUiState

    /** An error occurred during TTS synthesis or playback. */
    data class Error(val message: String) : TtsUiState
}

sealed interface RealtimeUiState {
    /** No active session. */
    data object Idle : RealtimeUiState

    /** WebSocket handshake in progress. */
    data object Connecting : RealtimeUiState

    /** Session is open and ready to stream audio. */
    data object Connected : RealtimeUiState

    /** Connection failed or was lost unexpectedly. */
    data class Error(val message: String) : RealtimeUiState
}
