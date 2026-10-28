package com.example.aura.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.aura.data.ConversationEntity
import com.example.aura.data.MessageEntity
import com.example.aura.engine.AuraInferenceCoordinator
import com.example.aura.engine.PipelineTurnResult
import com.example.aura.engine.RouteDecisionType
import com.example.aura.tools.ToolExecutionResult
import com.example.ui.theme.AuraTheme
import com.example.ui.theme.AuraThemeMode
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.IridescentViolet
import com.example.ui.theme.PrismaticCoral
import kotlinx.coroutines.launch

/**
 * Translucent Siri-style assistant overlay launched on power-button long-press (ACTION_ASSIST),
 * VoiceInteractionSession, Quick Settings Tile, Home Screen Widget, or Launcher Shortcut.
 */
class AssistantOverlayActivity : ComponentActivity() {

    companion object {
        const val EXTRA_SCREEN_CONTEXT = "extra_screen_context"
        const val EXTRA_OPEN_CONVERSATION_ID = "extra_open_conversation_id"
        const val EXTRA_OPEN_HUB_TAB = "extra_open_hub_tab"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        triggerWakeHapticAndCue(this)

        val screenContext = intent?.getStringExtra(EXTRA_SCREEN_CONTEXT)

        setContent {
            AuraTheme(themeMode = AuraThemeMode.DARK) {
                AssistantOverlayContent(
                    screenContextTitle = screenContext,
                    onDismiss = { finish() },
                    onOpenInChat = { conversationId, openHub ->
                        val mainIntent = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            if (conversationId != null) {
                                putExtra(EXTRA_OPEN_CONVERSATION_ID, conversationId)
                            }
                            if (openHub) {
                                putExtra(EXTRA_OPEN_HUB_TAB, true)
                            }
                        }
                        startActivity(mainIntent)
                        finish()
                    }
                )
            }
        }
    }

    private fun triggerWakeHapticAndCue(context: Context) {
        runCatching {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(35L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(35L)
            }
        }
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 60)
        }
    }
}

@Composable
fun AssistantOverlayContent(
    screenContextTitle: String?,
    onDismiss: () -> Unit,
    onOpenInChat: (Long?, Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val coordinator = remember { AuraInferenceCoordinator.getInstance(context) }
    val recorder = remember { AudioVadRecorder(scope) }
    val tts = remember { SentenceTtsSpeaker(context) }

    val rmsAmplitude by recorder.rmsAmplitude.collectAsState()
    val isSpeaking by tts.isSpeaking.collectAsState()
    val speakingAmplitude by tts.speakingAmplitude.collectAsState()
    val prefs by coordinator.preferences.preferencesFlow.collectAsState(
        initial = com.example.aura.data.AssistantPreferences()
    )

    var phase by remember { mutableStateOf(SiriOverlayPhase.LISTENING) }
    var transcript by remember { mutableStateOf("") }
    var manualQueryText by remember { mutableStateOf("") }
    var turnResult by remember { mutableStateOf<PipelineTurnResult?>(null) }
    var executedResults by remember { mutableStateOf<List<ToolExecutionResult>>(emptyList()) }
    var streamingChatReply by remember { mutableStateOf("") }
    var noChatModelInstalled by remember { mutableStateOf(false) }
    var undoStatusText by remember { mutableStateOf<String?>(null) }
    var savedConversationId by remember { mutableStateOf<Long?>(null) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    fun handleEvaluatedTurn(result: PipelineTurnResult) {
        turnResult = result
        transcript = result.userTranscript
        when (result.routeEvaluation.decision) {
            RouteDecisionType.ACT -> {
                executedResults = result.executedResults
                phase = SiriOverlayPhase.COMPLETED
                val spoken = result.executedResults.firstOrNull()?.spokenConfirmation
                if (!spoken.isNullOrBlank()) {
                    tts.speakImmediate(spoken)
                }
            }
            RouteDecisionType.CONFIRM -> {
                phase = SiriOverlayPhase.CONFIRMING
                val toolName = result.routeEvaluation.primaryCall?.name ?: "action"
                tts.speakImmediate("Do you want me to run $toolName? Say yes or tap confirm.")
            }
            RouteDecisionType.FALLBACK_TO_CHAT -> {
                if (transcript.isBlank()) {
                    phase = SiriOverlayPhase.COMPLETED
                    return
                }
                scope.launch {
                    val loaded = coordinator.ensureChatModelLoaded()
                    if (loaded.isFailure) {
                        noChatModelInstalled = true
                        phase = SiriOverlayPhase.COMPLETED
                        tts.speakImmediate("No chat model is installed yet. Tap Download Chat Model to pick one from Hugging Face.")
                    } else {
                        noChatModelInstalled = false
                        phase = SiriOverlayPhase.SPEAKING
                        streamingChatReply = ""
                        coordinator.streamChatFallback(
                            history = emptyList(),
                            userPrompt = transcript,
                            settings = prefs.llmSettings
                        ).collect { chunk ->
                            if (chunk.token.isNotEmpty()) {
                                streamingChatReply += chunk.token
                                tts.appendStreamingToken(chunk.token)
                            }
                            if (chunk.isDone) {
                                tts.finishStreamingSpeech()
                                phase = SiriOverlayPhase.COMPLETED
                            }
                        }
                    }
                }
            }
        }
    }

    fun startVoiceCapture() {
        if (!hasMicPermission) return
        phase = SiriOverlayPhase.LISTENING
        turnResult = null
        executedResults = emptyList()
        streamingChatReply = ""
        undoStatusText = null
        recorder.startListening(
            onEndpointCaptured = { pcmFloats ->
                scope.launch {
                    phase = SiriOverlayPhase.THINKING
                    val res = coordinator.evaluateAudioInput(pcmFloats)
                    handleEvaluatedTurn(res)
                }
            },
            onError = {
                phase = SiriOverlayPhase.COMPLETED
            }
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) startVoiceCapture()
    }

    LaunchedEffect(Unit) {
        coordinator.warmStartCompactModels()
        if (hasMicPermission) {
            startVoiceCapture()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            recorder.stopListening()
            coordinator.chatEngine.cancelGeneration()
            tts.shutdown()
        }
    }

    BackHandler {
        recorder.stopListening()
        coordinator.chatEngine.cancelGeneration()
        tts.stop()
        onDismiss()
    }

    val activeAmplitude = if (isSpeaking) speakingAmplitude else rmsAmplitude

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB806080E))
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount > 48f) {
                        recorder.stopListening()
                        tts.stop()
                        onDismiss()
                    }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                recorder.stopListening()
                tts.stop()
                onDismiss()
            }
            .testTag("assistant_overlay_root")
    ) {
        // Full-screen multicolor edge glow
        SiriFullScreenEdgeGlow(
            phase = phase,
            amplitude = activeAmplitude
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { /* consume click inside sheet */ },
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xF2131722))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Header row: status + follow-up toggle + close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = when (phase) {
                                SiriOverlayPhase.LISTENING -> "Aura • Listening…"
                                SiriOverlayPhase.THINKING -> "Aura • Whistle + Needle 3…"
                                SiriOverlayPhase.CONFIRMING -> "Aura • Confirm Action"
                                SiriOverlayPhase.SPEAKING -> "Aura • Speaking…"
                                SiriOverlayPhase.COMPLETED -> "Aura • Ready"
                                SiriOverlayPhase.DISMISSING -> "Closing…"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = ElectricCyan
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = prefs.followUpListening,
                                onClick = {
                                    scope.launch {
                                        coordinator.preferences.setFollowUpListening(!prefs.followUpListening)
                                    }
                                },
                                label = { Text("Follow-up", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("overlay_followup_toggle")
                            )
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("overlay_close_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close overlay", tint = Color.White)
                            }
                        }
                    }

                    if (!screenContextTitle.isNullOrBlank()) {
                        Text(
                            text = "Screen context: $screenContextTitle",
                            style = MaterialTheme.typography.labelSmall,
                            color = IridescentViolet,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Center reactive Siri-style Orb & Waveform
                    SiriCenterOrbWaveform(
                        phase = phase,
                        amplitude = activeAmplitude,
                        orbSize = 116.dp,
                        modifier = Modifier.clickable {
                            if (phase == SiriOverlayPhase.LISTENING) {
                                val pcm = recorder.stopListening()
                                scope.launch {
                                    phase = SiriOverlayPhase.THINKING
                                    handleEvaluatedTurn(coordinator.evaluateAudioInput(pcm))
                                }
                            } else {
                                startVoiceCapture()
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Transcript display or quick text bar
                    if (transcript.isNotBlank()) {
                        Text(
                            text = "\"$transcript\"",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // Quick text input bar (also allows typing or testing in overlay without mic)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = manualQueryText,
                            onValueChange = { manualQueryText = it },
                            placeholder = { Text("Say or type a command (e.g. 'set timer for 5 minutes')…") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("overlay_text_input")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = {
                                val q = manualQueryText.trim()
                                if (q.isNotBlank()) {
                                    recorder.stopListening()
                                    scope.launch {
                                        if (phase == SiriOverlayPhase.CONFIRMING &&
                                            q.equals("yes", ignoreCase = true)
                                        ) {
                                            val calls = turnResult?.routeEvaluation?.allCalls.orEmpty()
                                            executedResults = coordinator.executeConfirmedCalls(calls)
                                            phase = SiriOverlayPhase.COMPLETED
                                        } else {
                                            phase = SiriOverlayPhase.THINKING
                                            handleEvaluatedTurn(coordinator.evaluateTextInput(q))
                                        }
                                        manualQueryText = ""
                                    }
                                } else {
                                    startVoiceCapture()
                                }
                            },
                            modifier = Modifier.testTag("overlay_submit_button")
                        ) {
                            Icon(
                                imageVector = if (manualQueryText.isBlank()) Icons.Default.Mic else Icons.Default.Check,
                                contentDescription = "Submit or Speak",
                                tint = ElectricCyan
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Confirmation Card (Medium confidence OR risky tool like call/SMS)
                    AnimatedVisibility(
                        visible = phase == SiriOverlayPhase.CONFIRMING && turnResult?.routeEvaluation?.primaryCall != null,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        val eval = turnResult?.routeEvaluation
                        val call = eval?.primaryCall
                        if (call != null) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF231C35)),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("overlay_confirm_card")
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.Warning,
                                            contentDescription = "Confirmation required",
                                            tint = PrismaticCoral
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Confirm ${call.name}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Spacer(modifier = Modifier.weight(1f))
                                        Surface(
                                            color = IridescentViolet.copy(alpha = 0.25f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = "Conf ${(eval.confidence * 100).toInt()}%",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = IridescentViolet,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = eval.reason,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFFD0D8E8)
                                    )
                                    Text(
                                        text = call.rawArgumentsJson,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricCyan,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    val results = coordinator.executeConfirmedCalls(eval.allCalls)
                                                    executedResults = results
                                                    phase = SiriOverlayPhase.COMPLETED
                                                    results.firstOrNull()?.spokenConfirmation?.let {
                                                        tts.speakImmediate(it)
                                                    }
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldGlow),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("overlay_confirm_yes_button")
                                        ) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Yes, Run", color = Color.Black, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { phase = SiriOverlayPhase.COMPLETED },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("overlay_confirm_cancel_button")
                                        ) {
                                            Text("Cancel")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Executed Action Result Card (with Undo & Run Again)
                    if (executedResults.isNotEmpty()) {
                        val firstRes = executedResults.first()
                        val confPct = ((turnResult?.routeEvaluation?.confidence ?: 0.92f) * 100).toInt()
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF182232)),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("overlay_executed_card")
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = firstRes.displaySummary,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        color = EmeraldGlow.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            text = "$confPct% conf",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EmeraldGlow,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                if (undoStatusText != null) {
                                    Text(
                                        text = undoStatusText!!,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ElectricCyan,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (firstRes.canUndo && firstRes.undoAction != null) {
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    undoStatusText = coordinator.undoLastAction()
                                                }
                                            },
                                            modifier = Modifier.testTag("overlay_undo_button")
                                        ) {
                                            Icon(Icons.Default.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Undo")
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                val calls = turnResult?.routeEvaluation?.allCalls.orEmpty()
                                                executedResults = coordinator.executeConfirmedCalls(calls)
                                            }
                                        },
                                        modifier = Modifier.testTag("overlay_run_again_button")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Run Again")
                                    }
                                }
                            }
                        }
                    }

                    // Streaming Chat Fallback or "No Chat Model Installed" prompt
                    if (noChatModelInstalled) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1C2230)),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "No GGUF chat model is installed for open conversation.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = { onOpenInChat(null, true) },
                                    modifier = Modifier.testTag("overlay_download_chat_model_button")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Download Chat Model in Hub")
                                }
                            }
                        }
                    } else if (streamingChatReply.isNotBlank()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF182030)),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = SentenceTtsSpeaker.stripMarkdownForSpeech(streamingChatReply),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Bottom bar: Open in Chat + Speak Again
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { startVoiceCapture() },
                            modifier = Modifier.testTag("overlay_listen_again_button")
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Listen")
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    if (transcript.isNotBlank() && savedConversationId == null) {
                                        val convId = coordinator.database.conversationDao().insertConversation(
                                            ConversationEntity(title = transcript.take(40))
                                        )
                                        coordinator.database.conversationDao().insertMessage(
                                            MessageEntity(
                                                conversationId = convId,
                                                role = "USER",
                                                content = transcript
                                            )
                                        )
                                        val assistantSummary = executedResults.firstOrNull()?.displaySummary
                                            ?: streamingChatReply.ifBlank { "Processed via Aura overlay." }
                                        coordinator.database.conversationDao().insertMessage(
                                            MessageEntity(
                                                conversationId = convId,
                                                role = "ASSISTANT",
                                                content = assistantSummary,
                                                toolName = turnResult?.routeEvaluation?.primaryCall?.name,
                                                toolArgsJson = turnResult?.routeEvaluation?.primaryCall?.rawArgumentsJson,
                                                toolResultSummary = executedResults.firstOrNull()?.displaySummary,
                                                confidence = turnResult?.routeEvaluation?.confidence
                                            )
                                        )
                                        savedConversationId = convId
                                    }
                                    onOpenInChat(savedConversationId, false)
                                }
                            },
                            modifier = Modifier.testTag("overlay_open_in_chat_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open in Chat")
                        }
                    }
                }
            }
        }
    }
}
