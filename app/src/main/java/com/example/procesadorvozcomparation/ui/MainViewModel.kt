package com.example.procesadorvozcomparation.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.procesadorvozcomparation.BuildConfig
import com.example.procesadorvozcomparation.data.engines.stt.GoogleLocalSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.WhisperLocalSttEngine
import com.example.sdk_voz.ProcesadorVozCore
import com.example.sdk_voz.data.audio.AudioRecorder
import com.example.sdk_voz.data.engines.llm.DeepSeekLlmEngine
import com.example.sdk_voz.data.engines.llm.GeminiLlmEngine
import com.example.sdk_voz.data.engines.llm.GroqLlmEngine
import com.example.sdk_voz.data.engines.llm.OpenAiLlmEngine
import com.example.sdk_voz.data.engines.stt.DeepgramCloudSttEngine
import com.example.sdk_voz.data.engines.stt.OpenAiCloudSttEngine
import com.example.sdk_voz.data.engines.tts.DeepgramTtsEngine
import com.example.sdk_voz.data.engines.tts.ElevenLabsTtsEngine
import com.example.sdk_voz.data.engines.tts.GoogleTtsEngine
import com.example.sdk_voz.data.engines.tts.OpenAiTtsEngine
import com.example.sdk_voz.data.network.llm.DeepSeekApi
import com.example.sdk_voz.data.network.llm.GeminiApi
import com.example.sdk_voz.data.network.llm.GroqApi
import com.example.sdk_voz.data.network.llm.OpenAiApi
import com.example.sdk_voz.data.network.tts.DeepgramTtsApi
import com.example.sdk_voz.data.network.tts.ElevenLabsApi
import com.example.sdk_voz.data.network.tts.GoogleTtsApi
import com.example.sdk_voz.domain.engines.ChatTurn
import com.example.sdk_voz.domain.engines.LlmEngine
import com.example.sdk_voz.domain.engines.LlmPersona
import com.example.sdk_voz.domain.engines.RealtimeConnectionState
import com.example.sdk_voz.domain.engines.RealtimeEngine
import com.example.sdk_voz.domain.engines.SttEngine
import com.example.sdk_voz.domain.engines.TtsEngine
import com.example.sdk_voz.domain.engines.buildSystemPrompt
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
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
    GROQ("Groq (Llama3 8B)"),
}

/** All supported TTS backends, shown in the TTS dropdown. */
enum class TtsProvider(val label: String) {
    NONE("Disabled"),
    OPEN_AI("OpenAI TTS (Nova)"),
    GOOGLE_CLOUD("Google Cloud TTS (Journey-D)"),
    DEEPGRAM("Deepgram TTS (Thalia ES)"),
    ELEVENLABS("ElevenLabs (Bella)"),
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

/**
 * Orchestrates the voice pipeline as a clean consumer of the sdk-voz library.
 *
 * Rather than managing 15 individual engine instances directly, this ViewModel
 * holds a single [ProcesadorVozCore] facade ([asistente]) and delegates all
 * voice pipeline work through its three operations:
 *   - [ProcesadorVozCore.escucharYProcesar] — STT
 *   - [ProcesadorVozCore.pensar]             — LLM
 *   - [ProcesadorVozCore.hablar]             — TTS
 *
 * When the user changes a dropdown, [updateAsistenteConfig] re-instantiates
 * [asistente] with a fresh set of engines matching the new selection. Hilt
 * provides only the shared infrastructure (OkHttpClient, Retrofit API clients);
 * the ViewModel assembles the concrete engine objects itself.
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioRecorder: AudioRecorder,
    private val httpClient: OkHttpClient,
    // Pre-built Retrofit API clients (expensive singleton instances from AppModule)
    private val openAiApi: OpenAiApi,
    private val deepSeekApi: DeepSeekApi,
    private val geminiApi: GeminiApi,
    private val groqApi: GroqApi,
    private val googleTtsApi: GoogleTtsApi,
    private val deepgramTtsApi: DeepgramTtsApi,
    private val elevenLabsApi: ElevenLabsApi,
    // Realtime engine is still a direct dependency — it lives outside ProcesadorVozCore
    private val realtimeEngine: RealtimeEngine,
) : ViewModel() {

    // ── Selection state ───────────────────────────────────────────────────────

    private val _selectedProvider = MutableStateFlow(SttProvider.GOOGLE)
    val selectedProvider: StateFlow<SttProvider> = _selectedProvider.asStateFlow()

    private val _selectedLlmProvider = MutableStateFlow(LlmProvider.NONE)
    val selectedLlmProvider: StateFlow<LlmProvider> = _selectedLlmProvider.asStateFlow()

    private val _selectedPersona = MutableStateFlow(LlmPersona.DIRECT_ASSISTANT)
    val selectedPersona: StateFlow<LlmPersona> = _selectedPersona.asStateFlow()

    private val _selectedTtsProvider = MutableStateFlow(TtsProvider.NONE)
    val selectedTtsProvider: StateFlow<TtsProvider> = _selectedTtsProvider.asStateFlow()

    private val _appMode = MutableStateFlow(AppMode.MODULAR)
    val appMode: StateFlow<AppMode> = _appMode.asStateFlow()

    private val _selectedRealtimeProvider = MutableStateFlow(RealtimeProvider.OPENAI_REALTIME)
    val selectedRealtimeProvider: StateFlow<RealtimeProvider> =
        _selectedRealtimeProvider.asStateFlow()

    // ── UI state ──────────────────────────────────────────────────────────────

    private val _uiState = MutableStateFlow<MainUiState>(MainUiState.Idle)
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _llmUiState = MutableStateFlow<LlmUiState>(LlmUiState.Idle)
    val llmUiState: StateFlow<LlmUiState> = _llmUiState.asStateFlow()

    private val _ttsUiState = MutableStateFlow<TtsUiState>(TtsUiState.Idle)
    val ttsUiState: StateFlow<TtsUiState> = _ttsUiState.asStateFlow()

    private val _realtimeUiState = MutableStateFlow<RealtimeUiState>(RealtimeUiState.Idle)
    val realtimeUiState: StateFlow<RealtimeUiState> = _realtimeUiState.asStateFlow()

    // ── The Facade ────────────────────────────────────────────────────────────

    /**
     * The single ProcesadorVozCore instance the UI interacts with.
     *
     * Exposed as a StateFlow so the TTS state collectors in [init] can switch
     * to the new facade's observables whenever [updateAsistenteConfig] replaces it.
     * The app module never accesses [_asistente] directly — it always goes through
     * [escucharYProcesar], [pensar], and [hablar] via the public API below.
     */
    private val _asistente = MutableStateFlow(
        // Placeholder satisfying the non-null StateFlow requirement.
        // Replaced immediately by updateAsistenteConfig() in init{}.
        ProcesadorVozCore(sttEngine = GoogleLocalSttEngine(context))
    )

    // ── Engine caches ─────────────────────────────────────────────────────────
    // Local STT engines load native model files from assets — expensive to build.
    // TTS engines hold an audio track and a coroutine-based queue — expensive to restart.
    // Both are cached so selecting the same provider twice reuses the existing instance.
    // Cloud STT and LLM engines are cheap wrappers; they are rebuilt on each config change.

    private val sttEngineCache = mutableMapOf<SttProvider, SttEngine>()
    private val ttsEngineCache = mutableMapOf<TtsProvider, TtsEngine>()

    // ── In-flight jobs ────────────────────────────────────────────────────────

    private var recognitionJob: Job? = null
    private var llmJob: Job? = null
    private val isRecordingFlow = MutableStateFlow(false)
    private val chatHistory = mutableListOf<ChatTurn>()

    // ── Initialisation ────────────────────────────────────────────────────────

    init {
        // Mirror the realtime engine's connection state.
        viewModelScope.launch {
            realtimeEngine.connectionState.collect { state ->
                _realtimeUiState.value = when (state) {
                    RealtimeConnectionState.Idle       -> RealtimeUiState.Idle
                    RealtimeConnectionState.Connecting -> RealtimeUiState.Connecting
                    RealtimeConnectionState.Connected  -> RealtimeUiState.Connected
                    is RealtimeConnectionState.Error   -> RealtimeUiState.Error(state.message)
                }
            }
        }

        // Whenever asistente is replaced, re-subscribe to the new facade's TTS state.
        // flatMapLatest automatically cancels the previous inner collection.
        viewModelScope.launch {
            _asistente.flatMapLatest { it.isHablando }
                .collect { active ->
                    _ttsUiState.value = if (active) TtsUiState.Playing else TtsUiState.Idle
                }
        }

        // Surface TTS errors from whichever facade is currently active.
        viewModelScope.launch {
            _asistente.flatMapLatest { it.erroresTts }
                .collect { error -> _ttsUiState.value = TtsUiState.Error(error) }
        }

        // Build the first real facade using the default dropdown selections.
        updateAsistenteConfig()
    }

    override fun onCleared() {
        super.onCleared()
        realtimeEngine.disconnect()
        // Cancel every cached TTS engine so audio tracks are released immediately.
        ttsEngineCache.values.forEach { it.cancelAndClearQueue() }
    }

    // ── Public API — dropdown selection ───────────────────────────────────────

    fun selectProvider(provider: SttProvider) {
        _selectedProvider.value = provider
        updateAsistenteConfig()
    }

    fun selectLlmProvider(provider: LlmProvider) {
        _selectedLlmProvider.value = provider
        updateAsistenteConfig()
    }

    fun selectPersona(persona: LlmPersona) {
        _selectedPersona.value = persona
        chatHistory.clear()
        _llmUiState.value = LlmUiState.Idle
    }

    fun selectTtsProvider(provider: TtsProvider) {
        _selectedTtsProvider.value = provider
        updateAsistenteConfig()
    }

    fun selectAppMode(mode: AppMode) {
        if (mode == _appMode.value) return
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

    // ── Public API — realtime session ─────────────────────────────────────────

    fun startRealtimeSession() { realtimeEngine.connect() }
    fun stopRealtimeSession()  { realtimeEngine.disconnect() }

    // ── Public API — recording ────────────────────────────────────────────────

    fun startRecording() {
        if (_uiState.value is MainUiState.Recording) return
        recognitionJob?.cancel()
        llmJob?.cancel(); llmJob = null
        _llmUiState.value = LlmUiState.Idle

        // Ask the current asistente to stop speaking before we open the mic.
        _asistente.value.callar()
        isRecordingFlow.value = true

        recognitionJob = viewModelScope.launch {
            _uiState.value = MainUiState.Recording
            try {
                val startMs = System.currentTimeMillis()

                // Single call into the SDK facade — no engine routing in the ViewModel.
                val transcript = _asistente.value.escucharYProcesar(
                    audioStream = audioStreamFor(_selectedProvider.value)
                )

                _uiState.value = MainUiState.Result(
                    text      = transcript,
                    latencyMs = System.currentTimeMillis() - startMs,
                )

                if (transcript.isNotBlank() && _selectedLlmProvider.value != LlmProvider.NONE) {
                    callLlm(transcript)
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
        recognitionJob?.cancel(); recognitionJob = null
        llmJob?.cancel();         llmJob         = null
        chatHistory.clear()
        _asistente.value.callar()
        _uiState.value    = MainUiState.Idle
        _llmUiState.value = LlmUiState.Idle
    }

    // ── Core config update ────────────────────────────────────────────────────

    /**
     * Rebuilds [ProcesadorVozCore] using the currently selected providers.
     *
     * Called automatically by every [selectProvider], [selectLlmProvider], and
     * [selectTtsProvider] invocation, and once during [init]. Any in-flight STT
     * or LLM job is cancelled first; the previous TTS engine is silenced via
     * [ProcesadorVozCore.callar] before the new facade takes over.
     */
    private fun updateAsistenteConfig() {
        // Silence the outgoing facade before replacing it.
        _asistente.value.callar()
        recognitionJob?.cancel(); recognitionJob = null
        llmJob?.cancel();         llmJob         = null
        chatHistory.clear()

        _asistente.value = ProcesadorVozCore(
            sttEngine = buildSttEngine(_selectedProvider.value),
            llmEngine = buildLlmEngine(_selectedLlmProvider.value),
            ttsEngine = buildTtsEngine(_selectedTtsProvider.value),
        )

        _uiState.value    = MainUiState.Idle
        _llmUiState.value = LlmUiState.Idle
    }

    // ── Engine factory helpers ────────────────────────────────────────────────

    /**
     * Returns the [SttEngine] for [provider], using the cache for expensive
     * local engines (Whisper loads a GGML model from assets on first use).
     * Cloud engines are cheap wrappers and are recreated on each call.
     */
    private fun buildSttEngine(provider: SttProvider): SttEngine = when (provider) {
        SttProvider.GOOGLE ->
            sttEngineCache.getOrPut(provider) { GoogleLocalSttEngine(context) }

        SttProvider.WHISPER_LOCAL_TINY ->
            sttEngineCache.getOrPut(provider) { WhisperLocalSttEngine(context, "ggml-tiny.bin") }

        SttProvider.WHISPER_LOCAL_BASE ->
            sttEngineCache.getOrPut(provider) { WhisperLocalSttEngine(context, "ggml-base.bin") }

        SttProvider.OPENAI_CLOUD ->
            OpenAiCloudSttEngine(httpClient, apiKey = BuildConfig.OPENAI_API_KEY.trim())

        SttProvider.DEEPGRAM ->
            DeepgramCloudSttEngine(httpClient, apiKey = BuildConfig.DEEPGRAM_API_KEY.trim())
    }

    /**
     * Returns the [LlmEngine] for [provider], or `null` when [LlmProvider.NONE]
     * is selected. [ProcesadorVozCore.pensar] will return [emptyFlow] for null.
     * LLM engines are stateless HTTP wrappers — they are recreated on each call.
     */
    private fun buildLlmEngine(provider: LlmProvider): LlmEngine? = when (provider) {
        LlmProvider.NONE     -> null
        LlmProvider.OPENAI   -> OpenAiLlmEngine(openAiApi)
        LlmProvider.DEEPSEEK -> DeepSeekLlmEngine(deepSeekApi)
        LlmProvider.GEMINI   -> GeminiLlmEngine(geminiApi, apiKey = BuildConfig.GEMINI_API_KEY.trim())
        LlmProvider.GROQ     -> GroqLlmEngine(groqApi)
    }

    /**
     * Returns the [TtsEngine] for [provider], or `null` when [TtsProvider.NONE]
     * is selected. TTS engines hold an audio track and internal coroutine queue;
     * they are cached so the audio infrastructure is not restarted on re-selection.
     */
    private fun buildTtsEngine(provider: TtsProvider): TtsEngine? = when (provider) {
        TtsProvider.NONE         -> null
        TtsProvider.OPEN_AI      -> ttsEngineCache.getOrPut(provider) { OpenAiTtsEngine(openAiApi, context) }
        TtsProvider.GOOGLE_CLOUD -> ttsEngineCache.getOrPut(provider) { GoogleTtsEngine(googleTtsApi, BuildConfig.GOOGLE_CLOUD_API_KEY.trim(), context) }
        TtsProvider.DEEPGRAM     -> ttsEngineCache.getOrPut(provider) { DeepgramTtsEngine(deepgramTtsApi, context) }
        TtsProvider.ELEVENLABS   -> ttsEngineCache.getOrPut(provider) { ElevenLabsTtsEngine(elevenLabsApi, context) }
    }

    // ── LLM streaming with sentence-buffered TTS ──────────────────────────────

    /**
     * Collects the LLM token stream via [ProcesadorVozCore.pensar] and flushes
     * complete sentences to [ProcesadorVozCore.hablar] as they arrive, so TTS
     * playback can start before the full response is ready.
     */
    private fun callLlm(userMessage: String) {
        val systemPrompt    = buildSystemPrompt(_selectedPersona.value)
        val accumulator     = StringBuilder()
        val fullTextBuilder = StringBuilder()
        val startTime       = System.currentTimeMillis()

        llmJob = viewModelScope.launch {
            _llmUiState.value = LlmUiState.Thinking
            try {
                _asistente.value.pensar(userMessage, systemPrompt).collect { token ->
                    accumulator.append(token)
                    fullTextBuilder.append(token)
                    _llmUiState.value = LlmUiState.Response(fullTextBuilder.toString(), 0L)

                    if (endsWithSentenceBoundary(accumulator.toString())) {
                        val sentence = accumulator.toString().trim()
                        accumulator.clear()
                        if (sentence.isNotBlank()) {
                            _asistente.value.hablar(sentence)
                        }
                    }
                }

                // Flush any tail fragment that didn't end with a sentence boundary.
                val remaining = accumulator.toString().trim()
                if (remaining.isNotBlank()) {
                    _asistente.value.hablar(remaining)
                }

                val fullText = fullTextBuilder.toString()
                _llmUiState.value = LlmUiState.Response(fullText, System.currentTimeMillis() - startTime)
                chatHistory.add(ChatTurn("user", userMessage))
                chatHistory.add(ChatTurn("assistant", fullText))

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _llmUiState.value = LlmUiState.Error(e.message ?: "LLM error")
            }
        }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun audioStreamFor(provider: SttProvider): Flow<ShortArray> =
        if (provider == SttProvider.GOOGLE) {
            // Google's SpeechRecognizer manages the microphone internally;
            // the audio stream parameter is unused for this engine.
            emptyFlow()
        } else {
            audioRecorder.startRecording()
                .takeWhile { isRecordingFlow.value }
                .map { bytes -> bytes.toPcmShortArray() }
        }

    private fun endsWithSentenceBoundary(text: String): Boolean {
        val trimmed = text.trimEnd()
        if (trimmed.length < 10) return false
        return trimmed.last() in setOf('.', '?', '!', '\n')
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
    data object Idle : LlmUiState
    data object Thinking : LlmUiState
    data class Response(val text: String, val latencyMs: Long) : LlmUiState
    data class Error(val message: String) : LlmUiState
}

sealed interface TtsUiState {
    data object Idle : TtsUiState
    data object Playing : TtsUiState
    data class Error(val message: String) : TtsUiState
}

sealed interface RealtimeUiState {
    data object Idle : RealtimeUiState
    data object Connecting : RealtimeUiState
    data object Connected : RealtimeUiState
    data class Error(val message: String) : RealtimeUiState
}
