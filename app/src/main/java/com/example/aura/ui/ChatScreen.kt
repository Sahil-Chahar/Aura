package com.example.aura.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.aura.assistant.AssistantOverlayActivity
import com.example.aura.assistant.AssistantRoleHelper
import com.example.aura.data.ConversationEntity
import com.example.aura.data.MessageEntity
import com.example.aura.data.ModelSlot
import com.example.ui.theme.AuraThemeMode
import com.example.ui.theme.AuraThemePalette
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.IridescentViolet
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PrismaticCoral
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    viewModel: AuraViewModel,
    onNavigateToHub: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val prefs by viewModel.preferences.collectAsState()
    val conversations by viewModel.conversations.collectAsState()
    val activeMessages by viewModel.activeMessages.collectAsState()
    val installedModels by viewModel.installedModels.collectAsState()
    val drawerSearchQuery by viewModel.drawerSearchQuery.collectAsState()
    val isStreaming by viewModel.isStreaming.collectAsState()
    val streamingPartial by viewModel.streamingPartialText.collectAsState()
    val streamingTps by viewModel.streamingTps.collectAsState()
    val pendingConfirm by viewModel.pendingConfirmationTurn.collectAsState()
    val isDefaultAssistant by viewModel.isDefaultAssistant.collectAsState()

    var inputText by remember { mutableStateOf("") }
    var editingMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var editedText by remember { mutableStateOf("") }
    var renamingConv by remember { mutableStateOf<ConversationEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var showModelPickerSheet by remember { mutableStateOf(false) }

    val activeChatModel = installedModels.firstOrNull { it.slot == ModelSlot.CHAT.name && it.isDefault }
        ?: installedModels.firstOrNull { it.slot == ModelSlot.CHAT.name }
    val hasStarterPack = installedModels.any { it.slot == ModelSlot.ACTION.name } &&
        installedModels.any { it.slot == ModelSlot.SPEECH.name }

    val activePal = DefaultPocketPalPersonas.firstOrNull { it.id == prefs.activePalId }
        ?: DefaultPocketPalPersonas.first()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.widthIn(max = 336.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(16.dp)
                ) {
                    // PocketPal AI style drawer header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Aura • PocketPal",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "llama.cpp + Needle 3 + Whistle",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Button(
                            onClick = {
                                viewModel.createNewConversation()
                                scope.launch { drawerState.close() }
                            },
                            modifier = Modifier.testTag("drawer_new_chat_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Quick Theme & Mode Switcher inside Drawer
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.Palette,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Theme Palette & Mode",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AuraThemePalette.entries.forEach { pal ->
                                    val selected = prefs.themePaletteId == pal.id
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.setThemePalette(pal.id) },
                                        label = {
                                            Text(
                                                text = pal.title.substringBefore(" +"),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        leadingIcon = {
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .clip(CircleShape)
                                                    .background(pal.primaryPreviewColor)
                                                    .border(1.dp, Color.White, CircleShape)
                                            )
                                        },
                                        modifier = Modifier.testTag("drawer_palette_${pal.id}")
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AuraThemeMode.entries.forEach { mode ->
                                    val selected = prefs.themeModeId == mode.id
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.setThemeMode(mode.id) },
                                        label = {
                                            Text(mode.label, style = MaterialTheme.typography.labelSmall)
                                        },
                                        modifier = Modifier.testTag("drawer_mode_${mode.id}")
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = drawerSearchQuery,
                        onValueChange = { viewModel.setDrawerSearchQuery(it) },
                        placeholder = { Text("Search sessions & messages…") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("drawer_search_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider()

                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(conversations, key = { it.id }) { conv ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable {
                                        viewModel.selectConversation(conv.id)
                                        scope.launch { drawerState.close() }
                                    }
                                    .testTag("drawer_conv_item_${conv.id}"),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = conv.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1
                                        )
                                        if (conv.isPinned) {
                                            Text(
                                                text = "Pinned",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    IconButton(onClick = { viewModel.togglePinConversation(conv) }) {
                                        Icon(
                                            Icons.Default.PushPin,
                                            contentDescription = "Pin conversation",
                                            tint = if (conv.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            renamingConv = conv
                                            renameText = conv.title
                                        }
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "Rename conversation")
                                    }
                                    IconButton(onClick = { viewModel.deleteConversation(conv.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete conversation")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // PocketPal AI Top Bar with Model Selector Pill + RAM/TPS Telemetry
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Aura", fontWeight = FontWeight.Bold)
                            AssistChip(
                                onClick = { showModelPickerSheet = true },
                                label = {
                                    Text(
                                        text = activeChatModel?.fileName?.take(18) ?: "Load GGUF ▾",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                modifier = Modifier.testTag("chat_model_picker_chip")
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { scope.launch { drawerState.open() } },
                            modifier = Modifier.testTag("chat_open_drawer_button")
                        ) {
                            Icon(Icons.Default.Menu, contentDescription = "Open PocketPal drawer")
                        }
                    },
                    actions = {
                        // PocketPal RAM & TPS status badge
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .clickable { showModelPickerSheet = true }
                                .padding(end = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Default.Memory,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%.1f/%.0fG",
                                        viewModel.memoryProfile.availableRamGb,
                                        viewModel.memoryProfile.totalRamGb
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                context.startActivity(
                                    Intent(context, AssistantOverlayActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            },
                            modifier = Modifier.testTag("chat_launch_overlay_button")
                        ) {
                            Icon(
                                Icons.Default.Mic,
                                contentDescription = "Launch Siri-style voice overlay",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                )

                // PocketPal AI "Pals" (Persona & Role Selector Bar)
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(DefaultPocketPalPersonas, key = { it.id }) { persona ->
                        val isSelected = activePal.id == persona.id
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.selectPocketPalPersona(persona) },
                            label = {
                                Text(
                                    text = "${persona.title} • ${persona.badge}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            leadingIcon = if (isSelected) {
                                {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            } else null,
                            modifier = Modifier.testTag("pal_chip_${persona.id}")
                        )
                    }
                }

                // Message feed or Empty Onboarding State
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!hasStarterPack || !isDefaultAssistant) {
                        item {
                            OnboardingCardsSection(
                                hasStarterPack = hasStarterPack,
                                isDefaultAssistant = isDefaultAssistant,
                                onDownloadStarterPack = { viewModel.downloadStarterPack() },
                                onOpenAssistantSettings = {
                                    AssistantRoleHelper.openDefaultAssistantSettings(context)
                                }
                            )
                        }
                    }

                    if (activeMessages.isEmpty() && !isStreaming) {
                        item {
                            EmptyChatStateSection(
                                activePal = activePal,
                                currentPalette = AuraThemePalette.fromId(prefs.themePaletteId),
                                currentMode = AuraThemeMode.fromId(prefs.themeModeId),
                                onSelectPalette = { viewModel.setThemePalette(it.id) },
                                onSelectMode = { viewModel.setThemeMode(it.id) },
                                onSuggestionSelected = { suggestion ->
                                    viewModel.sendUserMessage(suggestion)
                                }
                            )
                        }
                    }

                    items(activeMessages, key = { it.id }) { msg ->
                        ChatMessageBubble(
                            message = msg,
                            onCopy = { copyToClipboard(context, msg.content) },
                            onShare = { shareText(context, msg.content) },
                            onEdit = {
                                editingMessage = msg
                                editedText = msg.content
                            },
                            onRegenerate = { viewModel.regenerateLastResponse() },
                            onUndoTool = { viewModel.undoLastToolAction() },
                            onRerunTool = { toolName, argsJson ->
                                viewModel.rerunToolCall(toolName, argsJson)
                            }
                        )
                    }

                    // Live streaming partial bubble
                    if (isStreaming && streamingPartial.isNotEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                ),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    MarkdownRichContent(text = streamingPartial)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = String.format(Locale.US, "llama.cpp Streaming • %.1f tok/s", streamingTps),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // Pending Confirmation Bar if Needle returned medium confidence or high-risk tool
                AnimatedVisibility(
                    visible = pendingConfirm != null,
                    enter = fadeIn() + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    val eval = pendingConfirm?.routeEvaluation
                    val call = eval?.primaryCall
                    if (eval != null && call != null) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .testTag("chat_confirm_action_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = PrismaticCoral)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Confirm ${call.name} (${(eval.confidence * 100).toInt()}% confidence)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "${eval.reason}\nArgs: ${call.rawArgumentsJson}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { viewModel.confirmPendingAction() },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.testTag("chat_confirm_yes_button")
                                    ) {
                                        Text(
                                            "Confirm & Run",
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.dismissPendingConfirmation() },
                                        modifier = Modifier.testTag("chat_confirm_fallback_button")
                                    ) {
                                        Text("Ask Chat LLM Instead")
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom composer bar
                Surface(
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                context.startActivity(
                                    Intent(context, AssistantOverlayActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            },
                            modifier = Modifier.testTag("chat_mic_button")
                        ) {
                            Icon(
                                Icons.Default.Mic,
                                contentDescription = "Voice overlay",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = { Text(context.getString(R.string.chat_input_placeholder)) },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input")
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        if (isStreaming) {
                            FilledIconButton(
                                onClick = { viewModel.stopStreaming() },
                                modifier = Modifier.testTag("chat_stop_button")
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop generation")
                            }
                        } else {
                            FilledIconButton(
                                onClick = {
                                    if (inputText.isNotBlank()) {
                                        viewModel.sendUserMessage(inputText)
                                        inputText = ""
                                    }
                                },
                                modifier = Modifier.testTag("chat_send_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message")
                            }
                        }
                    }
                }
            }

            // Floating Action Button (FAB) that triggers the Whistle STT recording state
            // with a live 60fps visual wave animation to indicate microphone input
            WhistleWaveFab(
                onAudioCaptured = { pcmFloats ->
                    viewModel.sendVoiceMessageFromFab(pcmFloats)
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 78.dp)
            )
        }
    }

    // PocketPal AI Model Switcher & Memory Bottom Sheet
    if (showModelPickerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showModelPickerSheet = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "PocketPal Model Manager",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "Device RAM: %.1f GB free of %.1f GB total",
                                viewModel.memoryProfile.availableRamGb,
                                viewModel.memoryProfile.totalRamGb
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.unloadActiveChatModel() },
                        modifier = Modifier.testTag("sheet_offload_model_button")
                    ) {
                        Text("Offload RAM")
                    }
                }

                HorizontalDivider()

                val chatModels = installedModels.filter { it.slot == ModelSlot.CHAT.name }
                if (chatModels.isEmpty()) {
                    Text(
                        text = "No GGUF chat models installed yet. Download Qwen, Llama, or Gemma from the Model Hub.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    chatModels.forEach { model ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (model.isDefault) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setDefaultModel(model)
                                    showModelPickerSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = model.fileName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${model.quantization} • ${(model.sizeBytes / (1024 * 1024))} MB • ctx ${model.contextLength}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                if (model.isDefault) {
                                    Text(
                                        text = "ACTIVE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        showModelPickerSheet = false
                        onNavigateToHub()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sheet_open_hub_button")
                ) {
                    Text("Browse Hugging Face Model Hub")
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Edit user message dialog
    if (editingMessage != null) {
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Edit Message") },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        editingMessage?.let { viewModel.editUserMessage(it, editedText) }
                        editingMessage = null
                    }
                ) {
                    Text("Save & Regenerate")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) { Text("Cancel") }
            }
        )
    }

    // Rename conversation dialog
    if (renamingConv != null) {
        AlertDialog(
            onDismissRequest = { renamingConv = null },
            title = { Text("Rename Conversation") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        renamingConv?.let { viewModel.renameConversation(it.id, renameText) }
                        renamingConv = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingConv = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun OnboardingCardsSection(
    hasStarterPack: Boolean,
    isDefaultAssistant: Boolean,
    onDownloadStarterPack: () -> Unit,
    onOpenAssistantSettings: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!hasStarterPack) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("starter_pack_card")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "One-Tap Starter Pack (~46 MB)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Downloads Cactus Needle 3 (29 MB action/tool model) + Whistle (17 MB 7-language speech model) from Hugging Face.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onDownloadStarterPack,
                        modifier = Modifier.testTag("download_starter_pack_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download Needle 3 + Whistle")
                    }
                }
            }
        }

        if (!isDefaultAssistant) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("make_aura_assistant_card")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Make Aura Your Default Assistant",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Summon Aura on power-button long-press from any screen. Replaces Gemini/Bixby on that gesture and is reversible anytime.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenAssistantSettings,
                        modifier = Modifier.testTag("open_assistant_settings_button")
                    ) {
                        Text("Configure Default Assistant")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChatStateSection(
    activePal: PocketPalPersona,
    currentPalette: AuraThemePalette,
    currentMode: AuraThemeMode,
    onSelectPalette: (AuraThemePalette) -> Unit,
    onSelectMode: (AuraThemeMode) -> Unit,
    onSuggestionSelected: (String) -> Unit
) {
    val suggestions = listOf(
        "Set a timer for 5 minutes",
        "Turn on the flashlight",
        "What is my battery status?",
        "Set an alarm for 7:30 am",
        "Take a note: Buy coffee beans",
        "Write a Kotlin coroutine example"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_aura_hero_banner),
            contentDescription = "Aura PocketPal on-device assistant hero illustration",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .clip(RoundedCornerShape(22.dp))
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "${activePal.title} • ${activePal.badge}",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = activePal.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Quick Theme Palette & Light/Dark Switcher Card right on the home screen
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
            ),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("chat_theme_switcher_card")
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Theme: ${currentPalette.title} (${currentMode.label})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuraThemePalette.entries.forEach { pal ->
                        val selected = pal == currentPalette
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectPalette(pal) },
                            label = { Text(pal.title, style = MaterialTheme.typography.labelSmall) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(pal.primaryPreviewColor)
                                        .border(1.dp, Color.White, CircleShape)
                                )
                            },
                            modifier = Modifier.testTag("home_theme_palette_${pal.id}")
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuraThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = mode == currentMode,
                            onClick = { onSelectMode(mode) },
                            label = { Text("${mode.label} Mode", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("home_theme_mode_${mode.id}")
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            suggestions.forEachIndexed { idx, chipText ->
                AssistChip(
                    onClick = { onSuggestionSelected(chipText) },
                    label = { Text(chipText) },
                    modifier = Modifier.testTag("suggestion_chip_$idx")
                )
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: MessageEntity,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onUndoTool: () -> Unit,
    onRerunTool: (String, String?) -> Unit
) {
    val isUser = message.role == "USER"
    var showThinking by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (isUser) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (isUser) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            ),
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isUser) 20.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 20.dp
            ),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                // Collapsible <think> reasoning block
                if (!message.thinkingContent.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clickable { showThinking = !showThinking }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Reasoning (<think>)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (showThinking) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = "Toggle reasoning"
                                )
                            }
                            AnimatedVisibility(
                                visible = showThinking,
                                enter = fadeIn() + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Text(
                                    text = message.thinkingContent,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontStyle = FontStyle.Italic,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Executed Tool Action Card inside bubble
                if (!message.toolName.isNullOrBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .testTag("executed_tool_card_${message.toolName}")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Build,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = message.toolName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (message.confidence != null) {
                                    Surface(
                                        color = EmeraldGlow.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "${(message.confidence * 100).toInt()}% conf",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EmeraldGlow,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            if (!message.toolArgsJson.isNullOrBlank()) {
                                Text(
                                    text = "Args: ${message.toolArgsJson}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            if (!message.toolResultSummary.isNullOrBlank()) {
                                Text(
                                    text = message.toolResultSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (message.canUndo) {
                                    OutlinedButton(
                                        onClick = onUndoTool,
                                        modifier = Modifier.testTag("tool_card_undo_button")
                                    ) {
                                        Icon(Icons.Default.Undo, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Undo", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onRerunTool(message.toolName, message.toolArgsJson) },
                                    modifier = Modifier.testTag("tool_card_rerun_button")
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Run Again", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                MarkdownRichContent(text = message.content)

                if (message.tokensPerSecond != null && message.tokensPerSecond > 0f) {
                    Text(
                        text = String.format(Locale.US, "llama.cpp • %.1f tokens/s", message.tokensPerSecond),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                // Message Actions Row
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Copy message",
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    IconButton(onClick = onShare, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = "Share message",
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (isUser) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Edit message",
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    } else {
                        IconButton(onClick = onRegenerate, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Regenerate response",
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Renders Markdown with syntax-highlighted fenced code blocks + one-tap Copy button.
 */
@Composable
fun MarkdownRichContent(text: String) {
    val context = LocalContext.current
    val parts = remember(text) { splitMarkdownSegments(text) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (part in parts) {
            if (part.isCodeBlock) {
                Surface(
                    color = Color(0xFF0E1117),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = part.language.ifBlank { "code" },
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan
                            )
                            TextButton(onClick = { copyToClipboard(context, part.content) }) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = "Copy code",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy", style = MaterialTheme.typography.labelSmall, color = Color.White)
                            }
                        }
                        Text(
                            text = highlightSyntax(part.content),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        )
                    }
                }
            } else {
                Text(
                    text = formatInlineMarkdown(part.content),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}

private data class MarkdownSegment(
    val isCodeBlock: Boolean,
    val language: String = "",
    val content: String
)

private fun splitMarkdownSegments(raw: String): List<MarkdownSegment> {
    val regex = Regex("""```([a-zA-Z0-9_-]*)\n([\s\S]*?)```""")
    val result = mutableListOf<MarkdownSegment>()
    var lastIdx = 0
    for (match in regex.findAll(raw)) {
        if (match.range.first > lastIdx) {
            val prose = raw.substring(lastIdx, match.range.first).trim()
            if (prose.isNotEmpty()) result.add(MarkdownSegment(false, content = prose))
        }
        result.add(
            MarkdownSegment(
                isCodeBlock = true,
                language = match.groupValues[1],
                content = match.groupValues[2].trimEnd()
            )
        )
        lastIdx = match.range.last + 1
    }
    if (lastIdx < raw.length) {
        val tail = raw.substring(lastIdx).trim()
        if (tail.isNotEmpty()) result.add(MarkdownSegment(false, content = tail))
    }
    return if (result.isEmpty()) listOf(MarkdownSegment(false, content = raw)) else result
}

private fun formatInlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    val boldRegex = Regex("""\*\*(.*?)\*\*""")
    var cursor = 0
    for (m in boldRegex.findAll(text)) {
        if (m.range.first > cursor) {
            append(text.substring(cursor, m.range.first))
        }
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
            append(m.groupValues[1])
        }
        cursor = m.range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}

private fun highlightSyntax(code: String): AnnotatedString = buildAnnotatedString {
    val keywords = setOf(
        "fun", "val", "var", "suspend", "class", "object", "interface", "return",
        "if", "else", "when", "for", "while", "import", "package", "def", "async", "await"
    )
    val tokens = Regex("""(\w+|\s+|[^\w\s]+)""").findAll(code)
    for (tok in tokens) {
        val word = tok.value
        when {
            word in keywords -> withStyle(SpanStyle(color = IridescentViolet, fontWeight = FontWeight.Bold)) {
                append(word)
            }
            word.startsWith("\"") -> withStyle(SpanStyle(color = EmeraldGlow)) {
                append(word)
            }
            word.all { it.isDigit() } -> withStyle(SpanStyle(color = ElectricCyan)) {
                append(word)
            }
            else -> withStyle(SpanStyle(color = Color(0xFFEAF0F8))) {
                append(word)
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("Aura", text))
}

private fun shareText(context: Context, text: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(sendIntent, "Share from Aura").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(chooser) }
}
