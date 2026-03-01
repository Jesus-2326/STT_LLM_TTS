package com.example.procesadorvozcomparation

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Custom Application class required by Dagger Hilt to generate the
 * application-level dependency injection component.
 */
@HiltAndroidApp
class BenchmarkApplication : Application()
