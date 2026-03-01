package com.example.procesadorvozcomparation.di

import android.content.Context
import com.example.procesadorvozcomparation.data.audio.AudioRecorder
import com.example.procesadorvozcomparation.data.engines.stt.DeepgramCloudSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.GoogleLocalSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.OpenAiCloudSttEngine
import com.example.procesadorvozcomparation.data.engines.stt.WhisperLocalSttEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import javax.inject.Singleton

/**
 * Application-level Hilt module.
 *
 * ## Engine binding strategy
 * All engines are provided as their **concrete types**. The active engine is selected
 * at runtime by [com.example.procesadorvozcomparation.ui.MainViewModel] based on the
 * user's [com.example.procesadorvozcomparation.ui.SttProvider] choice.
 *
 * When a production abstraction layer is needed (e.g. A/B testing, feature flags),
 * add a `@Binds`-based EngineModule that maps [SttProvider] → [SttEngine].
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    // ── Infrastructure ───────────────────────────────────────────────────────

    /**
     * Singleton [OkHttpClient] shared across all cloud engines.
     * BASIC logging only — switch to BODY in debug builds if needed.
     */
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }
        )
        .build()

    // ── Audio input ──────────────────────────────────────────────────────────

    /**
     * Singleton [AudioRecorder]: one instance is enough since only one session can be
     * active at a time and [android.media.AudioRecord] is expensive to create.
     */
    @Provides
    @Singleton
    fun provideAudioRecorder(@ApplicationContext context: Context): AudioRecorder =
        AudioRecorder(context)

    // ── STT Engines ──────────────────────────────────────────────────────────

    /**
     * Google on-device / hybrid engine.
     * Not singleton — [android.speech.SpeechRecognizer] is stateful and single-use.
     */
    @Provides
    fun provideGoogleLocalSttEngine(@ApplicationContext context: Context): GoogleLocalSttEngine =
        GoogleLocalSttEngine(context)

    /**
     * Whisper Tiny — smallest model, fastest inference.
     * Place `whisper-tiny.bin` in `app/src/main/assets/` before running.
     */
    @Provides
    @WhisperTiny
    fun provideWhisperTiny(@ApplicationContext context: Context): WhisperLocalSttEngine =
        WhisperLocalSttEngine(context, modelName = "whisper-tiny.bin")

    /**
     * Whisper Base — better accuracy, higher RAM/CPU cost than Tiny.
     * Place `whisper-base.bin` in `app/src/main/assets/` before running.
     */
    @Provides
    @WhisperBase
    fun provideWhisperBase(@ApplicationContext context: Context): WhisperLocalSttEngine =
        WhisperLocalSttEngine(context, modelName = "whisper-base.bin")

    /** OpenAI Whisper cloud engine — requires OPENAI_API_KEY in local.properties. */
    @Provides
    fun provideOpenAiCloudSttEngine(httpClient: OkHttpClient): OpenAiCloudSttEngine =
        OpenAiCloudSttEngine(httpClient)

    /** Deepgram streaming cloud engine — requires DEEPGRAM_API_KEY in local.properties. */
    @Provides
    fun provideDeepgramCloudSttEngine(httpClient: OkHttpClient): DeepgramCloudSttEngine =
        DeepgramCloudSttEngine(httpClient)
}
