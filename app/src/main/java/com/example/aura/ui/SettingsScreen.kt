package com.example.aura.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.aura.assistant.AssistantRoleHelper
import com.example.ui.theme.AuraThemeMode
import com.example.ui.theme.AuraThemePalette
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.IridescentViolet
import com.example.ui.theme.PrismaticCoral
import java.util.Locale

@Composable
fun SettingsScreen(viewModel: AuraViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs by viewModel.preferences.collectAsState()
    val isDefaultAssistant by viewModel.isDefaultAssistant.collectAsState()
    val notes by viewModel.notes.collectAsState()

    var showWipeConfirmDialog by remember { mutableStateOf(false) }

    // Re-check default digital assistant role automatically whenever the user returns from Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAssistantRoleState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val allTools = viewModel.coordinator.toolRegistry.allTools
    val oemGuides = remember { AssistantRoleHelper.getOemSideKeyGuides() }
    val activePalette = AuraThemePalette.fromId(prefs.themePaletteId)
    val activeThemeMode = AuraThemeMode.fromId(prefs.themeModeId)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Settings & Themes",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        // 0. Multi-Theme Picker (Orange + White, Sky Blue + White, Gray + White in Light & Dark Mode)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_theme_card")
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Theme & Color Combinations",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Choose between Orange + White, Sky Blue + White, and Gray + White in Light, Dark, or System mode.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Light / Dark / System Mode Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuraThemeMode.entries.forEach { mode ->
                        val selected = mode == activeThemeMode
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setThemeMode(mode.id) },
                            label = { Text("${mode.label} Mode") },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            modifier = Modifier.testTag("settings_theme_mode_${mode.id}")
                        )
                    }
                }

                // 3 Color Combination Cards
                AuraThemePalette.entries.forEach { palette ->
                    val isSelected = palette == activePalette
                    Surface(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.setThemePalette(palette.id) }
                            .testTag("settings_theme_palette_${palette.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Dual swatch preview (Primary + Crisp White)
                                Row {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(palette.primaryPreviewColor)
                                            .border(1.dp, Color.White, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(palette.secondaryPreviewColor)
                                            .border(1.dp, palette.primaryPreviewColor, CircleShape)
                                    )
                                }
                                Column {
                                    Text(
                                        text = palette.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = palette.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected theme",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // 1. Default Digital Assistant Role & OEM Side-Key Guides
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Power-Button Digital Assistant",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isDefaultAssistant) "ACTIVE" else "NOT DEFAULT",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDefaultAssistant) EmeraldGlow else PrismaticCoral
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Setting Aura as your default assistant lets Android launch Aura's overlay on power-button long-press. Replaces Gemini or Bixby on that gesture and is 100% reversible anytime.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { AssistantRoleHelper.openDefaultAssistantSettings(context) },
                    modifier = Modifier.testTag("settings_open_voice_input_button")
                ) {
                    Text("Open Android Voice Input Settings")
                }

                Spacer(modifier = Modifier.height(12.dp))
                oemGuides.forEach { guide ->
                    Text(
                        text = guide.brandTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    guide.steps.forEach { step ->
                        Text(text = step, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // 2. Confidence Router Thresholds & Download Settings
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Needle 3 Confidence Router & Hub",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = String.format(
                        Locale.US,
                        "Auto-Execute Threshold: %.2f (Confirm Threshold: %.2f)",
                        prefs.highConfidenceThreshold,
                        prefs.confirmConfidenceThreshold
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = prefs.highConfidenceThreshold,
                    onValueChange = {
                        viewModel.setConfidenceThresholds(it, prefs.confirmConfidenceThreshold)
                    },
                    valueRange = 0.50f..0.95f
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Wi-Fi-Only Model Downloads", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = prefs.wifiOnlyDownloads,
                        onCheckedChange = { viewModel.setWifiOnlyDownloads(it) },
                        modifier = Modifier.testTag("settings_wifi_only_switch")
                    )
                }
            }
        }

        // 3. Chat Engine (llama.cpp GGUF) Parameters
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val llm = prefs.llmSettings
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Chat Engine (llama.cpp GGUF)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))

                Text(String.format(Locale.US, "Temperature: %.2f", llm.temperature))
                Slider(
                    value = llm.temperature,
                    onValueChange = { viewModel.updateLlmSettings(llm.copy(temperature = it)) },
                    valueRange = 0.05f..1.50f
                )

                Text(String.format(Locale.US, "Top-P: %.2f • Min-P: %.2f • Repeat Penalty: %.2f", llm.topP, llm.minP, llm.repeatPenalty))
                Slider(
                    value = llm.topP,
                    onValueChange = { viewModel.updateLlmSettings(llm.copy(topP = it)) },
                    valueRange = 0.10f..1.00f
                )

                Text("Max New Tokens: ${llm.maxTokens} • Context Window: ${llm.contextSize} • CPU Threads: ${llm.threads}")
                Slider(
                    value = llm.maxTokens.toFloat(),
                    onValueChange = { viewModel.updateLlmSettings(llm.copy(maxTokens = it.toInt())) },
                    valueRange = 128f..2048f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Experimental GPU Acceleration", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Off by default; automatically falls back to ARM64 NEON CPU cores.",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Switch(
                        checked = llm.gpuEnabled,
                        onCheckedChange = { viewModel.updateLlmSettings(llm.copy(gpuEnabled = it)) }
                    )
                }
            }
        }

        // 4. Enable / Disable Individual Device Tools (17 Tools)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "On-Device Tools (${allTools.size - prefs.disabledTools.size}/${allTools.size} Enabled)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                allTools.forEach { tool ->
                    val isEnabled = tool.name !in prefs.disabledTools
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(text = tool.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                if (tool.isHighRisk) {
                                    Text(
                                        text = " • Confirm Required",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = IridescentViolet
                                    )
                                }
                            }
                            Text(
                                text = "${tool.name}: ${tool.description}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setToolEnabled(tool.name, enabled)
                            },
                            modifier = Modifier.testTag("tool_toggle_${tool.name}")
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }

        // 5. Local Notes (created via `take_note` tool)
        if (notes.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Saved Voice Notes (${notes.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    notes.forEach { note ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(note.title, fontWeight = FontWeight.SemiBold)
                                Text(note.content, style = MaterialTheme.typography.bodyMedium)
                            }
                            OutlinedButton(onClick = { viewModel.deleteNote(note.id) }) {
                                Text("Delete")
                            }
                        }
                    }
                }
            }
        }

        // 6. Privacy & Wipe All Data
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            ),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Privacy & Zero-Telemetry Guarantee",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "All speech recognition, tool calling, and LLM chat run 100% on-device. Aura never logs transcripts or tokens and makes network requests only to Hugging Face when you browse or download models.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { showWipeConfirmDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = PrismaticCoral),
                    modifier = Modifier.testTag("settings_wipe_all_data_button")
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null)
                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                    Text("Wipe All Local Data", color = Color.White)
                }
            }
        }
    }

    if (showWipeConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showWipeConfirmDialog = false },
            title = { Text("Wipe All Local Data?") },
            text = {
                Text("This permanently deletes all downloaded .cact and .gguf models, conversations, notes, and stored Hugging Face credentials.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.wipeAllLocalData()
                        showWipeConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrismaticCoral),
                    modifier = Modifier.testTag("confirm_wipe_all_button")
                ) {
                    Text("Wipe Everything", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
