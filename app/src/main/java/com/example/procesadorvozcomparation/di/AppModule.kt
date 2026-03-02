package com.example.procesadorvozcomparation.di

import android.content.Context
import com.example.procesadorvozcomparation.BuildConfig
import com.example.procesadorvozcomparation.data.audio.AudioRecorder
import com.example.procesadorvozcomparation.data.engines.llm.DeepSeekLlmEngine
import com.example.procesadorvozcomparation.data.engines.llm.GeminiLlmEngine
import com.example.procesadorvozcomparation.data.engines.llm.OpenAiLlmEngine
import com.example.procesadorvozcomparation.data.engines.realtime.OpenAiRealtimeEngine
import com.example.procesadorvozcomparation.data.engines.stt.DeepgramCloudSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.GoogleLocalSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.OpenAiCloudSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.WhisperLocalSttEngine
import com.example.procesadorvozcomparation.data.engines.tts.OpenAiTtsEngine
import com.example.procesadorvozcomparation.data.network.llm.DeepSeekApi
import com.example.procesadorvozcomparation.data.network.llm.GeminiApi
import com.example.procesadorvozcomparation.data.network.llm.OpenAiApi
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
        OpenAiCloudSttEngine(httpClient, apiKey = BuildConfig.OPENAI_API_KEY)

    @Provides
    fun provideDeepgramCloudSttEngine(httpClient: OkHttpClient): DeepgramCloudSttEngine =
        DeepgramCloudSttEngine(httpClient, apiKey = BuildConfig.DEEPGRAM_API_KEY)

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
                                .header("Authorization", "Bearer ${BuildConfig.OPENAI_API_KEY}")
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
                                .header("Authorization", "Bearer ${BuildConfig.DEEPSEEK_API_KEY}")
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
        GeminiLlmEngine(api, apiKey = BuildConfig.GEMINI_API_KEY)

    // ── Realtime Engine ──────────────────────────────────────────────────────

    /**
     * OpenAI Realtime engine uses the shared [OkHttpClient].
     * Auth is added as a per-request header inside [OpenAiRealtimeEngine.connect],
     * so no interceptor is needed here.
     */
    @Provides
    @Singleton
    fun provideRealtimeEngine(base: OkHttpClient): RealtimeEngine =
        OpenAiRealtimeEngine(base, apiKey = BuildConfig.OPENAI_API_KEY)

    // ── TTS Engines ──────────────────────────────────────────────────────────

    /**
     * OpenAI TTS engine reuses the same [OpenAiApi] Retrofit instance that
     * serves the LLM chat endpoint — same base URL and auth interceptor.
     */
    @Provides
    @Singleton
    fun provideOpenAiTtsEngine(
        api: OpenAiApi,
        @ApplicationContext context: Context,
    ): TtsEngine = OpenAiTtsEngine(api, context)
}
