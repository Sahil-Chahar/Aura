package com.example.aura.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.aura.assistant.AudioVadRecorder
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.IridescentViolet
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PrismaticCoral
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActionPlaygroundScreen(viewModel: AuraViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.playgroundState.collectAsState()
    val recorder = remember { AudioVadRecorder(scope) }
    val isRecording by recorder.isRecording.collectAsState()
    val rmsAmplitude by recorder.rmsAmplitude.collectAsState()

    var queryInput by remember { mutableStateOf("Set a timer for 10 minutes") }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            recorder.startListening(
                onEndpointCaptured = { pcm -> viewModel.runPlaygroundAudio(pcm) },
                onError = {}
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose { recorder.stopListening() }
    }

    val samplePrompts = listOf(
        "Set an alarm for 6:45 am",
        "Set a timer for 3 minutes",
        "Turn on the flashlight",
        "Set media volume to 65",
        "Call Alex",
        "Send SMS to Mom saying I'm on my way",
        "Take a note: Release v1 APK",
        "What is my battery status?",
        "Explain quantum computing in simple terms"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "PocketPal Benchmark & Action Playground",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Test Whistle STT + Needle 3 tool calling & llama.cpp throughput, inspect raw grammar-constrained JSON, calibrated confidence, router decision, and per-stage latency.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = queryInput,
                onValueChange = { queryInput = it },
                label = { Text("Command or Question") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playground_query_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { viewModel.runPlaygroundText(queryInput) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("playground_run_text_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Run Needle 3 + Router")
                }

                OutlinedButton(
                    onClick = {
                        if (isRecording) {
                            val pcm = recorder.stopListening()
                            viewModel.runPlaygroundAudio(pcm)
                        } else {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) {
                                recorder.startListening(
                                    onEndpointCaptured = { pcm -> viewModel.runPlaygroundAudio(pcm) },
                                    onError = {}
                                )
                            } else {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    modifier = Modifier.testTag("playground_voice_button")
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = "Speak command",
                        tint = if (isRecording) PrismaticCoral else MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isRecording) "Stop (${(rmsAmplitude * 100).toInt()}%)" else "Speak (Whistle)")
                }
            }

            // Preset test chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                samplePrompts.forEachIndexed { idx, sample ->
                    AssistChip(
                        onClick = {
                            queryInput = sample
                            viewModel.runPlaygroundText(sample)
                        },
                        label = { Text(sample) },
                        modifier = Modifier.testTag("playground_preset_$idx")
                    )
                }
            }

            // Per-Stage Latency Telemetry Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playground_latency_card")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Per-Stage Latency Breakdown",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        LatencyStatItem("STT (Whistle)", "${state.sttLatencyMs} ms", MaterialTheme.colorScheme.primary)
                        LatencyStatItem("Needle 3", "${state.needleLatencyMs} ms", IridescentViolet)
                        LatencyStatItem("Execution", "${state.executionLatencyMs} ms", EmeraldGlow)
                        LatencyStatItem(
                            "Decode Speed",
                            String.format(Locale.US, "%.0f tok/s", state.llmTokensPerSec),
                            AmberWarning
                        )
                    }
                }
            }

            // Confidence & Router Decision Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playground_router_card")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Confidence & Router Decision",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        val decisionColor = when (state.routeDecision) {
                            "ACT" -> EmeraldGlow
                            "CONFIRM" -> AmberWarning
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Surface(
                            color = decisionColor.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = state.routeDecision,
                                style = MaterialTheme.typography.labelSmall,
                                color = decisionColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    val confVal = (state.confidence ?: 0f).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { confVal },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = String.format(
                            Locale.US,
                            "Calibrated Confidence: %.2f • %s",
                            confVal,
                            state.routeReason.ifBlank { "Run a command above" }
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (!state.executedSummary.isNullOrBlank()) {
                        Text(
                            text = "Executed Output: ${state.executedSummary}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EmeraldGlow,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            // Raw JSON Tool Call Payload Card
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1117)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playground_json_card")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Raw Needle 3 JSON Output",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = state.rawNeedleJson.ifBlank { "{\n  \"type\": \"call\",\n  \"function_calls\": []\n}" },
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFEAF0F8)
                    )
                }
            }
        }

        // Whistle STT Floating Action Button with live wave animation in Playground as well
        WhistleWaveFab(
            onAudioCaptured = { pcmFloats ->
                viewModel.runPlaygroundAudio(pcmFloats)
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }
}

@Composable
private fun LatencyStatItem(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}
