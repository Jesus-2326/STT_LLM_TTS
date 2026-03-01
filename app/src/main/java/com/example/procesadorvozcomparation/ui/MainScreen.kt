@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.procesadorvozcomparation.ui
import android.Manifest
import androidx.compose.material3.ExperimentalMaterial3Api
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun MainScreen(viewModel: MainViewModel = hiltViewModel()) {
    val uiState       by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedProvider by viewModel.selectedProvider.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        permissionGranted = isGranted
        if (isGranted) viewModel.startRecording()
    }

    val isSessionActive = uiState is MainUiState.Recording || uiState is MainUiState.Transcribing

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "AI Voice Benchmark",
            style = MaterialTheme.typography.headlineMedium,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // ── Engine selector ──────────────────────────────────────────────────
        ProviderDropdown(
            selected = selectedProvider,
            enabled  = !isSessionActive,
            onProviderSelected = { viewModel.selectProvider(it) },
        )

        Spacer(modifier = Modifier.height(24.dp))

        // ── Status card ──────────────────────────────────────────────────────
        StatusCard(uiState = uiState)

        Spacer(modifier = Modifier.height(32.dp))

        // ── Action button ────────────────────────────────────────────────────
        when {
            isSessionActive -> {
                Button(
                    onClick = { viewModel.stopRecording() },
                    colors  = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    ),
                ) { Text("Stop") }
            }
            uiState is MainUiState.Result || uiState is MainUiState.Error -> {
                Button(onClick = { viewModel.reset() }) { Text("Reset") }
            }
            else -> {
                Button(
                    onClick = {
                        if (permissionGranted) viewModel.startRecording()
                        else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                ) {
                    Text(if (permissionGranted) "Start Recording" else "Grant Mic & Record")
                }
            }
        }

        if (uiState is MainUiState.Transcribing) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(onClick = { viewModel.stopRecording() }) { Text("Cancel") }
        }
    }
}

// ---------------------------------------------------------------------------
// Sub-composables
// ---------------------------------------------------------------------------

@Composable
private fun ProviderDropdown(
    selected: SttProvider,
    enabled: Boolean,
    onProviderSelected: (SttProvider) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded  = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = it },
        modifier  = Modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value        = selected.label,
            onValueChange = {},
            readOnly     = true,
            enabled      = enabled,
            label        = { Text("STT Engine") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && enabled) },
            modifier     = Modifier
                .fillMaxWidth()
                .menuAnchor(),
        )
        ExposedDropdownMenu(
            expanded          = expanded && enabled,
            onDismissRequest  = { expanded = false },
        ) {
            SttProvider.entries.forEach { provider ->
                DropdownMenuItem(
                    text    = { Text(provider.label) },
                    onClick = {
                        onProviderSelected(provider)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun StatusCard(uiState: MainUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
    ) {
        Box(
            modifier        = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (uiState) {
                MainUiState.Idle -> Text(
                    text  = "Select an engine and press 'Start Recording'.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.Center,
                )

                MainUiState.Recording -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Listening…", style = MaterialTheme.typography.bodyMedium)
                }

                is MainUiState.Transcribing -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text  = uiState.partialText,
                        style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                        textAlign = TextAlign.Center,
                    )
                }

                is MainUiState.Result -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text  = uiState.text,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text  = "Latency: ${uiState.latencyMs} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }

                is MainUiState.Error -> Text(
                    text  = "Error: ${uiState.message}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
