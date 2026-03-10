package com.example.procesadorvozcomparation.di

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class OpenAiTts

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GoogleCloudTts

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DeepgramTts

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ElevenLabsTts
