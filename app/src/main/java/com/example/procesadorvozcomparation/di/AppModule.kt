package com.example.procesadorvozcomparation.di

import android.content.Context
import com.example.procesadorvozcomparation.BuildConfig
import com.example.procesadorvozcomparation.data.audio.AudioRecorder
import com.example.procesadorvozcomparation.data.engines.llm.DeepSeekLlmEngine
import com.example.procesadorvozcomparation.data.engines.llm.GeminiLlmEngine
import com.example.procesadorvozcomparation.data.engines.llm.GroqLlmEngine
import com.example.procesadorvozcomparation.data.engines.llm.OpenAiLlmEngine
import com.example.procesadorvozcomparation.data.engines.realtime.OpenAiRealtimeEngine
import com.example.procesadorvozcomparation.data.engines.stt.DeepgramCloudSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.GoogleLocalSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.OpenAiCloudSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.WhisperLocalSttEngine
import com.example.procesadorvozcomparation.data.engines.tts.DeepgramTtsEngine
import com.example.procesadorvozcomparation.data.engines.tts.ElevenLabsTtsEngine
import com.example.procesadorvozcomparation.data.engines.tts.GoogleTtsEngine
import com.example.procesadorvozcomparation.data.engines.tts.OpenAiTtsEngine
import com.example.procesadorvozcomparation.data.network.llm.DeepSeekApi
import com.example.procesadorvozcomparation.data.network.llm.GeminiApi
import com.example.procesadorvozcomparation.data.network.llm.GroqApi
import com.example.procesadorvozcomparation.data.network.llm.OpenAiApi
import com.example.procesadorvozcomparation.data.network.tts.DeepgramTtsApi
import com.example.procesadorvozcomparation.data.network.tts.ElevenLabsApi
import com.example.procesadorvozcomparation.data.network.tts.GoogleTtsApi
import com.example.procesadorvozcomparation.domain.engines.LlmEngine
import com.example.procesadorvozcomparation.domain.engines.RealtimeEngine
import com.example.procesadorvozcomparation.domain.engines.TtsEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import javax.inject.Singleton

/**
 * Application-level Hilt module.
 *
 * ## STT engines
 * Provided as concrete types; the active engine is selected at runtime by MainViewModel.
 *
 * ## LLM engines
 * Each engine is bound to the [LlmEngine] interface and distinguished by a qualifier
 * ([OpenAiLlm], [DeepSeekLlm], [GeminiLlm]). API keys are read from BuildConfig,
 * which in turn reads them from local.properties (never committed to VCS):
 *
 *   local.properties:
 *     OPENAI_API_KEY=sk-...
 *     DEEPSEEK_API_KEY=sk-...
 *     GEMINI_API_KEY=AIza...
 *     DEEPGRAM_API_KEY=...
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    // ── Infrastructure ───────────────────────────────────────────────────────

    /**
     * Base [OkHttpClient] shared by STT cloud engines.
     * LLM engines each create a client derived from this one via [newBuilder],
     * adding their own auth interceptor without modifying the shared instance.
     */
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }
        )
        .build()

    // ── Audio input ──────────────────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideAudioRecorder(@ApplicationContext context: Context): AudioRecorder =
        AudioRecorder(context)

    // ── STT Engines ──────────────────────────────────────────────────────────

    @Provides
    fun provideGoogleLocalSttEngine(@ApplicationContext context: Context): GoogleLocalSttEngine =
        GoogleLocalSttEngine(context)

    @Provides
    @WhisperTiny
    fun provideWhisperTiny(@ApplicationContext context: Context): WhisperLocalSttEngine =
        WhisperLocalSttEngine(context, modelFilename = "ggml-tiny.bin")

    @Provides
    @WhisperBase
    fun provideWhisperBase(@ApplicationContext context: Context): WhisperLocalSttEngine =
        WhisperLocalSttEngine(context, modelFilename = "ggml-base.bin")

    @Provides
    fun provideOpenAiCloudSttEngine(httpClient: OkHttpClient): OpenAiCloudSttEngine =
        OpenAiCloudSttEngine(httpClient, apiKey = BuildConfig.OPENAI_API_KEY.trim())

    @Provides
    fun provideDeepgramCloudSttEngine(httpClient: OkHttpClient): DeepgramCloudSttEngine =
        DeepgramCloudSttEngine(httpClient, apiKey = BuildConfig.DEEPGRAM_API_KEY.trim())

    // ── LLM Retrofit API interfaces ──────────────────────────────────────────

    /**
     * Retrofit instance for OpenAI.
     * Auth is injected as a request interceptor so the API key never appears in source.
     */
    @Provides
    @Singleton
    fun provideOpenAiApi(base: OkHttpClient): OpenAiApi =
        Retrofit.Builder()
            .baseUrl("https://api.openai.com/")
            .client(
                base.newBuilder()
                    .addInterceptor { chain ->
                        chain.proceed(
                            chain.request().newBuilder()
                                .header("Authorization", "Bearer ${BuildConfig.OPENAI_API_KEY.trim()}")
                                .build()
                        )
                    }
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OpenAiApi::class.java)

    /** Retrofit instance for DeepSeek (OpenAI-compatible format, different base URL). */
    @Provides
    @Singleton
    fun provideDeepSeekApi(base: OkHttpClient): DeepSeekApi =
        Retrofit.Builder()
            .baseUrl("https://api.deepseek.com/")
            .client(
                base.newBuilder()
                    .addInterceptor { chain ->
                        chain.proceed(
                            chain.request().newBuilder()
                                .header("Authorization", "Bearer ${BuildConfig.DEEPSEEK_API_KEY.trim()}")
                                .build()
                        )
                    }
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(DeepSeekApi::class.java)

    /**
     * Retrofit instance for Google Gemini.
     * Auth is via a `?key=` query parameter added inside [GeminiLlmEngine], not a header.
     */
    @Provides
    @Singleton
    fun provideGeminiApi(base: OkHttpClient): GeminiApi =
        Retrofit.Builder()
            .baseUrl("https://generativelanguage.googleapis.com/")
            .client(base)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GeminiApi::class.java)

    /**
     * Retrofit instance for Groq.
     * Wire-compatible with OpenAI format; base URL points to Groq's OpenAI-compatible path.
     */
    @Provides
    @Singleton
    fun provideGroqApi(base: OkHttpClient): GroqApi =
        Retrofit.Builder()
            .baseUrl("https://api.groq.com/openai/")
            .client(
                base.newBuilder()
                    .addInterceptor { chain ->
                        chain.proceed(
                            chain.request().newBuilder()
                                .header("Authorization", "Bearer ${BuildConfig.GROQ_API_KEY.trim()}")
                                .build()
                        )
                    }
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GroqApi::class.java)

    // ── LLM Engines ──────────────────────────────────────────────────────────

    @Provides
    @Singleton
    @OpenAiLlm
    fun provideOpenAiLlmEngine(api: OpenAiApi): LlmEngine =
        OpenAiLlmEngine(api)

    @Provides
    @Singleton
    @DeepSeekLlm
    fun provideDeepSeekLlmEngine(api: DeepSeekApi): LlmEngine =
        DeepSeekLlmEngine(api)

    @Provides
    @Singleton
    @GeminiLlm
    fun provideGeminiLlmEngine(api: GeminiApi): LlmEngine =
        GeminiLlmEngine(api, apiKey = BuildConfig.GEMINI_API_KEY.trim())

    @Provides
    @Singleton
    @GroqLlm
    fun provideGroqLlmEngine(api: GroqApi): LlmEngine =
        GroqLlmEngine(api)

    // ── Realtime Engine ──────────────────────────────────────────────────────

    /**
     * OpenAI Realtime engine uses the shared [OkHttpClient].
     * Auth is added as a per-request header inside [OpenAiRealtimeEngine.connect],
     * so no interceptor is needed here.
     */
    @Provides
    @Singleton
    fun provideRealtimeEngine(base: OkHttpClient): RealtimeEngine =
        OpenAiRealtimeEngine(base, apiKey = BuildConfig.OPENAI_API_KEY.trim())

    // ── TTS Engines ──────────────────────────────────────────────────────────

    /**
     * Retrofit instance for the Google Cloud Text-to-Speech API.
     * Auth is via the `X-Goog-Api-Key` header added per-call inside [GoogleTtsEngine].
     */
    @Provides
    @Singleton
    fun provideGoogleTtsApi(base: OkHttpClient): GoogleTtsApi =
        Retrofit.Builder()
            .baseUrl("https://texttospeech.googleapis.com/")
            .client(base)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GoogleTtsApi::class.java)

    /**
     * OpenAI TTS engine reuses the same [OpenAiApi] Retrofit instance that
     * serves the LLM chat endpoint — same base URL and auth interceptor.
     */
    @Provides
    @Singleton
    @OpenAiTts
    fun provideOpenAiTtsEngine(
        api: OpenAiApi,
        @ApplicationContext context: Context,
    ): TtsEngine = OpenAiTtsEngine(api, context)

    /** Google Cloud TTS engine (es-ES-Journey-D voice). */
    @Provides
    @Singleton
    @GoogleCloudTts
    fun provideGoogleTtsEngine(
        api: GoogleTtsApi,
        @ApplicationContext context: Context,
    ): TtsEngine = GoogleTtsEngine(api, BuildConfig.GOOGLE_CLOUD_API_KEY.trim(), context)

    /**
     * Retrofit instance for Deepgram TTS (Aura).
     * Auth: Authorization: Token <key> — same DEEPGRAM_API_KEY as the STT engine.
     */
    @Provides
    @Singleton
    fun provideDeepgramTtsApi(base: OkHttpClient): DeepgramTtsApi =
        Retrofit.Builder()
            .baseUrl("https://api.deepgram.com/")
            .client(
                base.newBuilder()
                    .addInterceptor { chain ->
                        chain.proceed(
                            chain.request().newBuilder()
                                .header("Authorization", "Token ${BuildConfig.DEEPGRAM_API_KEY.trim()}")
                                .build()
                        )
                    }
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(DeepgramTtsApi::class.java)

    /** Deepgram Aura TTS engine (aura-asteria-en voice, raw audio stream). */
    @Provides
    @Singleton
    @DeepgramTts
    fun provideDeepgramTtsEngine(
        api: DeepgramTtsApi,
        @ApplicationContext context: Context,
    ): TtsEngine = DeepgramTtsEngine(api, context)

    /**
     * Retrofit instance for ElevenLabs TTS.
     * Auth: xi-api-key header.
     */
    @Provides
    @Singleton
    fun provideElevenLabsApi(base: OkHttpClient): ElevenLabsApi =
        Retrofit.Builder()
            .baseUrl("https://api.elevenlabs.io/")
            .client(
                base.newBuilder()
                    .addInterceptor { chain ->
                        chain.proceed(
                            chain.request().newBuilder()
                                .header("xi-api-key", BuildConfig.ELEVENLABS_API_KEY.trim())
                                .build()
                        )
                    }
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ElevenLabsApi::class.java)

    /** ElevenLabs TTS engine (Bella voice, eleven_multilingual_v2, raw audio stream). */
    @Provides
    @Singleton
    @ElevenLabsTts
    fun provideElevenLabsTtsEngine(
        api: ElevenLabsApi,
        @ApplicationContext context: Context,
    ): TtsEngine = ElevenLabsTtsEngine(api, context)
}
