package com.example.aura.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.aura.assistant.AudioVadRecorder
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * PocketPal AI inspired "Pals" (Persona & System Prompt presets).
 */
data class PocketPalPersona(
    val id: String,
    val title: String,
    val badge: String,
    val description: String,
    val systemPrompt: String,
    val defaultTemperature: Float
)

val DefaultPocketPalPersonas = listOf(
    PocketPalPersona(
        id = "aura_assistant",
        title = "Aura Assistant",
        badge = "Tools + Chat",
        description = "Full voice assistant with 17 device actions + local GGUF chat.",
        systemPrompt = "You are Aura, a privacy-first on-device voice assistant and chatbot.",
        defaultTemperature = 0.7f
    ),
    PocketPalPersona(
        id = "code_pal",
        title = "Code Pal",
        badge = "Developer",
        description = "Concise, production-grade Kotlin, C++, Python, and Rust code.",
        systemPrompt = "You are Code Pal, a senior software engineer running locally on llama.cpp. Write clean, complete, well-structured code with brief explanations.",
        defaultTemperature = 0.25f
    ),
    PocketPalPersona(
        id = "reasoning_pal",
        title = "Reasoning Pal",
        badge = "Deep Think",
        description = "Structured step-by-step analysis using <think> blocks.",
        systemPrompt = "You are Reasoning Pal. Enclose your step-by-step analytical reasoning inside <think>...</think> tags before giving a clear final answer.",
        defaultTemperature = 0.5f
    ),
    PocketPalPersona(
        id = "writing_pal",
        title = "Writing Pal",
        badge = "Creative",
        description = "Polished drafting, summarizing, and tone refinement.",
        systemPrompt = "You are Writing Pal, an articulate editor and creative writer. Produce vivid, clear, and well-paced prose.",
        defaultTemperature = 0.85f
    )
)

/**
 * Floating Action Button (FAB) that triggers the Whistle STT recording state
 * and morphs smoothly into a live audio wave visualizer pill.
 */
@Composable
fun WhistleWaveFab(
    onAudioCaptured: (FloatArray) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember { AudioVadRecorder(scope) }

    val isRecording by recorder.isRecording.collectAsState()
    val rawRms by recorder.rmsAmplitude.collectAsState()

    var elapsedTenths by remember { mutableLongStateOf(0L) }
    var errorHint by remember { mutableStateOf<String?>(null) }

    // Smooth spring-interpolated microphone energy so waveform never jumps abruptly
    val smoothAmplitude by animateFloatAsState(
        targetValue = if (isRecording) (rawRms * 2.2f).coerceIn(0.08f, 1.0f) else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "whistleFabRms"
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            errorHint = null
            recorder.startListening(
                onEndpointCaptured = { pcm ->
                    if (pcm.isNotEmpty()) onAudioCaptured(pcm)
                },
                onError = { msg -> errorHint = msg }
            )
        } else {
            errorHint = "Mic permission required for Whistle STT"
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            elapsedTenths = 0L
            while (true) {
                delay(100L)
                elapsedTenths += 1L
            }
        } else {
            elapsedTenths = 0L
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            recorder.stopListening()
        }
    }

    val startWhistleRecording = {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            errorHint = null
            recorder.startListening(
                onEndpointCaptured = { pcm ->
                    if (pcm.isNotEmpty()) onAudioCaptured(pcm)
                },
                onError = { msg -> errorHint = msg }
            )
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val stopAndSubmitRecording = {
        val pcm = recorder.stopListening()
        if (pcm.isNotEmpty()) {
            onAudioCaptured(pcm)
        }
    }

    val cancelRecording: () -> Unit = {
        recorder.stopListening()
    }

    AnimatedContent(
        targetState = isRecording,
        transitionSpec = {
            (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.88f, animationSpec = spring(stiffness = Spring.StiffnessMedium)))
                .togetherWith(
                    fadeOut(tween(180)) +
                        scaleOut(targetScale = 0.88f)
                )
                .using(SizeTransform(clip = false))
        },
        modifier = modifier,
        label = "whistleFabMorph"
    ) { recording ->
        if (!recording) {
            // Idle FAB with subtle breathing aura ring
            val infiniteTransition = rememberInfiniteTransition(label = "fabPulse")
            val haloScale by infiniteTransition.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.08f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1600, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "haloScale"
            )

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                tonalElevation = 8.dp,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .scale(haloScale)
                    .clip(RoundedCornerShape(28.dp))
                    .clickable { startWhistleRecording() }
                    .testTag("whistle_stt_fab")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = "Start Whistle STT voice recording",
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Whistle STT",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            // Active Recording Pill with Smooth 60fps Live Audio Waveform
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 12.dp,
                shadowElevation = 14.dp,
                modifier = Modifier
                    .testTag("whistle_stt_active_pill")
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Cancel button
                    IconButton(
                        onClick = cancelRecording,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("whistle_stt_cancel_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel Whistle recording",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Live Waveform Visualizer + Status
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            val secs = elapsedTenths / 10
                            val tenths = elapsedTenths % 10
                            Text(
                                text = String.format(Locale.US, "Whistle Listening • %d.%ds", secs, tenths),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        WhistleLiveWaveformCanvas(
                            amplitude = smoothAmplitude,
                            primaryColor = MaterialTheme.colorScheme.primary,
                            secondaryColor = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .width(176.dp)
                                .height(36.dp)
                                .testTag("whistle_stt_wave_canvas")
                        )
                    }

                    // Stop & Transcribe button
                    FilledIconButton(
                        onClick = stopAndSubmitRecording,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("whistle_stt_stop_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "Stop & Transcribe with Whistle"
                        )
                    }
                }
            }
        }
    }
}

/**
 * 60fps continuous phase-integrated audio wave visualizer combining:
 * 1) A flowing dual-ribbon harmonic sine wave
 * 2) Symmetrical rounded vertical equalizer bars responsive to live microphone RMS energy
 */
@Composable
fun WhistleLiveWaveformCanvas(
    amplitude: Float,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "whistleWavePhase")
    val phaseRad by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phaseRad"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val centerY = h / 2f
        val activeAmp = amplitude.coerceIn(0.08f, 1.0f)

        // 1. Draw flowing background harmonic sine ribbon
        val ribbonPath1 = Path()
        val ribbonPath2 = Path()
        val steps = 48
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = t * w
            // Window envelope so ends taper smoothly to 0
            val envelope = sin(t * Math.PI).toFloat()
            val y1 = centerY + sin(t * 10f + phaseRad) * (h * 0.42f) * activeAmp * envelope
            val y2 = centerY + cos(t * 7.5f - phaseRad * 1.25f) * (h * 0.32f) * activeAmp * envelope
            if (i == 0) {
                ribbonPath1.moveTo(x, y1)
                ribbonPath2.moveTo(x, y2)
            } else {
                ribbonPath1.lineTo(x, y1)
                ribbonPath2.lineTo(x, y2)
            }
        }

        drawPath(
            path = ribbonPath2,
            color = secondaryColor.copy(alpha = 0.42f),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = ribbonPath1,
            brush = Brush.horizontalGradient(
                listOf(
                    primaryColor.copy(alpha = 0.25f),
                    primaryColor,
                    secondaryColor,
                    primaryColor.copy(alpha = 0.25f)
                )
            ),
            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
        )

        // 2. Draw 17 symmetrical vertical rounded wave bars
        val barCount = 17
        val totalSpacing = w * 0.44f
        val barWidth = ((w - totalSpacing) / barCount).coerceAtLeast(2.5.dp.toPx())
        val gap = if (barCount > 1) totalSpacing / (barCount - 1) else 0f

        for (i in 0 until barCount) {
            val normalizedIndex = (i - barCount / 2f) / (barCount / 2f)
            val centerWeight = (1f - abs(normalizedIndex) * 0.65f).coerceIn(0.25f, 1f)
            val waveMod = 0.55f + 0.45f * sin(phaseRad * 1.6f + i * 0.65f)
            val barFraction = (activeAmp * centerWeight * waveMod).coerceIn(0.14f, 0.96f)
            val barHeight = (h * barFraction).coerceAtLeast(4.dp.toPx())

            val x = i * (barWidth + gap)
            val top = centerY - barHeight / 2f

            drawRoundRect(
                color = if (i % 2 == 0) primaryColor else secondaryColor.copy(alpha = 0.85f),
                topLeft = Offset(x, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
