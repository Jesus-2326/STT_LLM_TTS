package com.example.procesadorvozcomparation.di

import android.content.Context
import com.example.procesadorvozcomparation.BuildConfig
import com.example.sdk_voz.data.audio.AudioRecorder
import com.example.sdk_voz.data.engines.realtime.OpenAiRealtimeEngine
import com.example.sdk_voz.data.network.llm.DeepSeekApi
import com.example.sdk_voz.data.network.llm.GeminiApi
import com.example.sdk_voz.data.network.llm.GroqApi
import com.example.sdk_voz.data.network.llm.OpenAiApi
import com.example.sdk_voz.data.network.tts.DeepgramTtsApi
import com.example.sdk_voz.data.network.tts.ElevenLabsApi
import com.example.sdk_voz.data.network.tts.GoogleTtsApi
import com.example.sdk_voz.domain.engines.RealtimeEngine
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
 * Responsibilities after the ProcesadorVozCore refactor
 * ─────────────────────────────────────────────────────
 * This module now provides only **shared infrastructure**: the HTTP client,
 * audio recorder, all Retrofit API service interfaces, and the realtime engine.
 *
 * Individual STT / LLM / TTS engine instances are no longer singletons provided
 * here. [MainViewModel] constructs them on demand via [buildSttEngine],
 * [buildLlmEngine], and [buildTtsEngine], then composes them into a single
 * [com.example.sdk_voz.ProcesadorVozCore] facade. This proves the app module
 * can act as a simple, stateless consumer of the sdk-voz library.
 *
 * API keys are read from BuildConfig, which sources them from local.properties:
 *   OPENAI_API_KEY, DEEPSEEK_API_KEY, GEMINI_API_KEY, DEEPGRAM_API_KEY,
 *   GOOGLE_CLOUD_API_KEY, GROQ_API_KEY, ELEVENLABS_API_KEY
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    // ── Shared HTTP infrastructure ────────────────────────────────────────────

    /**
     * Base [OkHttpClient] shared by all API service interfaces and cloud STT engines.
     * Each Retrofit instance derives its own client via [OkHttpClient.newBuilder],
     * adding only its own auth interceptor without mutating this shared instance.
     */
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }
        )
        .build()

    // ── Audio input ───────────────────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideAudioRecorder(@ApplicationContext context: Context): AudioRecorder =
        AudioRecorder(context)

    // ── LLM API service interfaces ────────────────────────────────────────────
    // Auth interceptors are added per-client so the API key is injected once here
    // and never duplicated in the ViewModel or engine constructors.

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
     * Gemini auth uses a `?key=` query parameter added inside [GeminiLlmEngine],
     * not a header, so no interceptor is needed on the client here.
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

    // ── TTS API service interfaces ────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideGoogleTtsApi(base: OkHttpClient): GoogleTtsApi =
        Retrofit.Builder()
            .baseUrl("https://texttospeech.googleapis.com/")
            .client(base)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GoogleTtsApi::class.java)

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

    // ── Realtime engine ───────────────────────────────────────────────────────

    /**
     * The realtime engine is still provided as a singleton here because it manages
     * a persistent WebSocket connection whose lifecycle matches the app's, not an
     * individual pipeline run. It is injected directly into [MainViewModel] and is
     * not routed through [com.example.sdk_voz.ProcesadorVozCore].
     */
    @Provides
    @Singleton
    fun provideRealtimeEngine(base: OkHttpClient): RealtimeEngine =
        OpenAiRealtimeEngine(base, apiKey = BuildConfig.OPENAI_API_KEY.trim())
}
