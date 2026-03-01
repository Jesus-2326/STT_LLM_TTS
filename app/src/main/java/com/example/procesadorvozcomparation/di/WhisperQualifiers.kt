package com.example.procesadorvozcomparation.di

import javax.inject.Qualifier

/** Qualifier for the Whisper Tiny on-device model. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class WhisperTiny

/** Qualifier for the Whisper Base on-device model. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class WhisperBase
