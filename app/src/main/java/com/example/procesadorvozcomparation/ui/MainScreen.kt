@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.procesadorvozcomparation.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import com.example.procesadorvozcomparation.domain.engines.LlmPersona

@Composable
fun MainScreen(viewModel: MainViewModel = hiltViewModel()) {
    // ── Shared state ─────────────────────────────────────────────────────────
    val appMode                 by viewModel.appMode.collectAsStateWithLifecycle()

    // Modular
    val uiState                 by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedSttProvider     by viewModel.selectedProvider.collectAsStateWithLifecycle()
    val selectedLlmProvider     by viewModel.selectedLlmProvider.collectAsStateWithLifecycle()
    val selectedPersona         by viewModel.selectedPersona.collectAsStateWithLifecycle()
    val selectedTtsProvider     by viewModel.selectedTtsProvider.collectAsStateWithLifecycle()
    val llmUiState              by viewModel.llmUiState.collectAsStateWithLifecycle()
    val ttsUiState              by viewModel.ttsUiState.collectAsStateWithLifecycle()

    // Realtime
    val selectedRealtimeProvider by viewModel.selectedRealtimeProvider.collectAsStateWithLifecycle()
    val realtimeUiState          by viewModel.realtimeUiState.collectAsStateWithLifecycle()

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
    ) {
        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text  = "AI Voice Benchmark",
            style = MaterialTheme.typography.headlineMedium,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // ── Mode selector ─────────────────────────────────────────────────────
        TabRow(selectedTabIndex = appMode.ordinal) {
            AppMode.entries.forEach { mode ->
                Tab(
                    selected = appMode == mode,
                    onClick  = { viewModel.selectAppMode(mode) },
                    text     = { Text(mode.label) },
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // ── Panel switches on mode ────────────────────────────────────────────
        when (appMode) {
            AppMode.MODULAR -> ModularPanel(
                uiState              = uiState,
                selectedSttProvider  = selectedSttProvider,
                selectedLlmProvider  = selectedLlmProvider,
                selectedPersona      = selectedPersona,
                selectedTtsProvider  = selectedTtsProvider,
                llmUiState           = llmUiState,
                ttsUiState           = ttsUiState,
                permissionGranted    = permissionGranted,
                onSelectStt          = { idx -> viewModel.selectProvider(SttProvider.entries[idx]) },
                onSelectLlm          = { idx -> viewModel.selectLlmProvider(LlmProvider.entries[idx]) },
                onSelectPersona      = { idx -> viewModel.selectPersona(LlmPersona.entries[idx]) },
                onSelectTts          = { idx -> viewModel.selectTtsProvider(TtsProvider.entries[idx]) },
                onStartRecording     = {
                    if (permissionGranted) viewModel.startRecording()
                    else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onStopRecording      = { viewModel.stopRecording() },
                onReset              = { viewModel.reset() },
            )

            AppMode.REALTIME -> RealtimePanel(
                selectedProvider = selectedRealtimeProvider,
                realtimeUiState  = realtimeUiState,
                onSelectProvider = { idx ->
                    viewModel.selectRealtimeProvider(RealtimeProvider.entries[idx])
                },
                onStartSession   = { viewModel.startRealtimeSession() },
                onStopSession    = { viewModel.stopRealtimeSession() },
            )
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}

// ---------------------------------------------------------------------------
// Mode panels
// ---------------------------------------------------------------------------

/** All modular-pipeline controls, extracted verbatim from the original MainScreen. */
@Composable
private fun ModularPanel(
    uiState:             MainUiState,
    selectedSttProvider: SttProvider,
    selectedLlmProvider: LlmProvider,
    selectedPersona:     LlmPersona,
    selectedTtsProvider: TtsProvider,
    llmUiState:          LlmUiState,
    ttsUiState:          TtsUiState,
    permissionGranted:   Boolean,
    onSelectStt:         (Int) -> Unit,
    onSelectLlm:         (Int) -> Unit,
    onSelectPersona:     (Int) -> Unit,
    onSelectTts:         (Int) -> Unit,
    onStartRecording:    () -> Unit,
    onStopRecording:     () -> Unit,
    onReset:             () -> Unit,
) {
    val isSessionActive = uiState is MainUiState.Recording || uiState is MainUiState.Transcribing

    // ── STT engine selector ───────────────────────────────────────────────────
    ProviderDropdown(
        label    = "STT Engine",
        selected = selectedSttProvider.label,
        entries  = SttProvider.entries.map { it.label },
        enabled  = !isSessionActive,
        onSelect = onSelectStt,
    )

    Spacer(modifier = Modifier.height(12.dp))

    // ── LLM provider selector ─────────────────────────────────────────────────
    ProviderDropdown(
        label    = "LLM Provider",
        selected = selectedLlmProvider.label,
        entries  = LlmProvider.entries.map { it.label },
        enabled  = !isSessionActive,
        onSelect = onSelectLlm,
    )

    Spacer(modifier = Modifier.height(12.dp))

    // ── Personality selector (only relevant when a LLM is active) ─────────────
    ProviderDropdown(
        label    = "Personality",
        selected = selectedPersona.label,
        entries  = LlmPersona.entries.map { it.label },
        enabled  = !isSessionActive && selectedLlmProvider != LlmProvider.NONE,
        onSelect = onSelectPersona,
    )

    Spacer(modifier = Modifier.height(12.dp))

    // ── TTS provider selector ─────────────────────────────────────────────────
    ProviderDropdown(
        label    = "TTS Provider",
        selected = selectedTtsProvider.label,
        entries  = TtsProvider.entries.map { it.label },
        enabled  = !isSessionActive,
        onSelect = onSelectTts,
    )

    Spacer(modifier = Modifier.height(24.dp))

    // ── STT status card ───────────────────────────────────────────────────────
    SttStatusCard(uiState = uiState)

    // ── LLM response card ─────────────────────────────────────────────────────
    if (selectedLlmProvider != LlmProvider.NONE) {
        Spacer(modifier = Modifier.height(12.dp))
        LlmResponseCard(llmUiState = llmUiState)
    }

    // ── TTS status indicator ──────────────────────────────────────────────────
    if (selectedTtsProvider != TtsProvider.NONE) {
        Spacer(modifier = Modifier.height(12.dp))
        TtsStatusCard(ttsUiState = ttsUiState)
    }

    Spacer(modifier = Modifier.height(32.dp))

    // ── Action buttons ────────────────────────────────────────────────────────
    when {
        // AI is currently speaking — let the user interrupt it and start recording.
        // Pressing this calls onStartRecording which already cancels the TTS queue
        // before starting the mic, preventing acoustic echo.
        ttsUiState is TtsUiState.Playing -> {
            Button(
                onClick = onStartRecording,
                colors  = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                ),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector         = Icons.Filled.Stop,
                        contentDescription  = "Interrupt AI speech",
                        modifier            = Modifier.size(18.dp),
                    )
                    Text("Interrupt & Record")
                }
            }
        }
        isSessionActive -> {
            Button(
                onClick = onStopRecording,
                colors  = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                ),
            ) { Text("Stop") }
        }
        uiState is MainUiState.Result || uiState is MainUiState.Error -> {
            Button(onClick = onReset) { Text("Reset") }
        }
        else -> {
            Button(onClick = onStartRecording) {
                Text(if (permissionGranted) "Start Recording" else "Grant Mic & Record")
            }
        }
    }

    if (uiState is MainUiState.Transcribing) {
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(onClick = onStopRecording) { Text("Cancel") }
    }
}

/** Realtime session controls. */
@Composable
private fun RealtimePanel(
    selectedProvider: RealtimeProvider,
    realtimeUiState:  RealtimeUiState,
    onSelectProvider: (Int) -> Unit,
    onStartSession:   () -> Unit,
    onStopSession:    () -> Unit,
) {
    val isActive = realtimeUiState is RealtimeUiState.Connected ||
                   realtimeUiState is RealtimeUiState.Connecting

    // ── Realtime provider selector ────────────────────────────────────────────
    ProviderDropdown(
        label    = "Realtime Provider",
        selected = selectedProvider.label,
        entries  = RealtimeProvider.entries.map { it.label },
        enabled  = !isActive,
        onSelect = onSelectProvider,
    )

    Spacer(modifier = Modifier.height(24.dp))

    // ── Connection status card ────────────────────────────────────────────────
    RealtimeStatusCard(realtimeUiState = realtimeUiState)

    Spacer(modifier = Modifier.height(32.dp))

    // ── Session button ────────────────────────────────────────────────────────
    when (realtimeUiState) {
        RealtimeUiState.Connected -> Button(
            onClick = onStopSession,
            colors  = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error
            ),
        ) { Text("Stop Session") }

        RealtimeUiState.Connecting -> Button(
            onClick  = {},
            enabled  = false,
        ) { Text("Connecting…") }

        else -> Button(onClick = onStartSession) {
            Text("Start Realtime Session")
        }
    }
}

// ---------------------------------------------------------------------------
// Sub-composables
// ---------------------------------------------------------------------------

/**
 * Generic labelled dropdown backed by a flat list of string entries.
 * Using indices avoids exposing enum types to the composable layer.
 */
@Composable
private fun ProviderDropdown(
    label: String,
    selected: String,
    entries: List<String>,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded         = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = it },
        modifier         = Modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value         = selected,
            onValueChange = {},
            readOnly      = true,
            enabled       = enabled,
            label         = { Text(label) },
            trailingIcon  = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && enabled)
            },
            modifier      = Modifier
                .fillMaxWidth()
                .menuAnchor(),
        )
        ExposedDropdownMenu(
            expanded         = expanded && enabled,
            onDismissRequest = { expanded = false },
        ) {
            entries.forEachIndexed { idx, entry ->
                DropdownMenuItem(
                    text    = { Text(entry) },
                    onClick = { onSelect(idx); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun SttStatusCard(uiState: MainUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
    ) {
        Box(
            modifier         = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (uiState) {
                MainUiState.Idle -> Text(
                    text      = "Select an engine and press 'Start Recording'.",
                    style     = MaterialTheme.typography.bodyMedium,
                    color     = MaterialTheme.colorScheme.outline,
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
                        text      = uiState.partialText,
                        style     = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                        textAlign = TextAlign.Center,
                    )
                }

                is MainUiState.Result -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text      = uiState.text,
                        style     = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text  = "STT latency: ${uiState.latencyMs} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }

                is MainUiState.Error -> Text(
                    text      = "STT error: ${uiState.message}",
                    style     = MaterialTheme.typography.bodyMedium,
                    color     = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun TtsStatusCard(ttsUiState: TtsUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        ),
    ) {
        Box(
            modifier         = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (ttsUiState) {
                TtsUiState.Idle -> Text(
                    text      = "TTS will play the response automatically.",
                    style     = MaterialTheme.typography.bodySmall,
                    color     = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                )

                TtsUiState.Playing -> Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color    = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        text  = "Speaking…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }

                is TtsUiState.Error -> Text(
                    text      = "TTS error: ${ttsUiState.message}",
                    style     = MaterialTheme.typography.bodySmall,
                    color     = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun RealtimeStatusCard(realtimeUiState: RealtimeUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
    ) {
        Box(
            modifier         = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (realtimeUiState) {
                RealtimeUiState.Idle -> Text(
                    text      = "Select a provider and press 'Start Realtime Session'.",
                    style     = MaterialTheme.typography.bodyMedium,
                    color     = MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.Center,
                )

                RealtimeUiState.Connecting -> Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Text(
                        text  = "Connecting…",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                RealtimeUiState.Connected -> Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier    = Modifier.size(24.dp),
                        color       = MaterialTheme.colorScheme.primary,
                        strokeWidth = 3.dp,
                    )
                    Text(
                        text  = "Session active — streaming audio",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                is RealtimeUiState.Error -> Text(
                    text      = "Connection error: ${realtimeUiState.message}",
                    style     = MaterialTheme.typography.bodyMedium,
                    color     = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun LlmResponseCard(llmUiState: LlmUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        ),
    ) {
        Box(
            modifier         = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (llmUiState) {
                LlmUiState.Idle -> Text(
                    text      = "LLM response will appear here after transcription.",
                    style     = MaterialTheme.typography.bodyMedium,
                    color     = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                )

                LlmUiState.Thinking -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        color    = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text  = "Thinking…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }

                is LlmUiState.Response -> Column(
                    modifier            = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text  = llmUiState.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    if (llmUiState.latencyMs > 0L) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text  = "LLM latency: ${llmUiState.latencyMs} ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.6f),
                        )
                    }
                }

                is LlmUiState.Error -> Text(
                    text      = "LLM error: ${llmUiState.message}",
                    style     = MaterialTheme.typography.bodyMedium,
                    color     = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
