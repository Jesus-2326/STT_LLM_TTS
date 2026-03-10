package com.example.procesadorvozcomparation.di

import javax.inject.Qualifier

/** Qualifier for the OpenAI GPT LLM engine. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class OpenAiLlm

/** Qualifier for the DeepSeek Chat LLM engine. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DeepSeekLlm

/** Qualifier for the Google Gemini LLM engine. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GeminiLlm

/** Qualifier for the Groq LLM engine. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GroqLlm
