package com.example.procesadorvozcomparation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.example.procesadorvozcomparation.ui.MainScreen
import com.example.procesadorvozcomparation.ui.theme.ProcesadorVozComparationTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Single-activity entry point.
 *
 * [@AndroidEntryPoint] allows Hilt to inject dependencies into this activity
 * and into any composable that calls [hiltViewModel] within the composition tree.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ProcesadorVozComparationTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    // innerPadding is passed via Modifier.padding in MainScreen's root layout
                    // when a top/bottom bar is added. Currently suppressed via unused parameter.
                    @Suppress("UNUSED_VARIABLE")
                    val padding = innerPadding
                    MainScreen()
                }
            }
        }
    }
}
