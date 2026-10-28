package com.example.aura.assistant

import android.graphics.RuntimeShader
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AuraGlowColors
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.IridescentViolet
import com.example.ui.theme.PrismaticCoral
import org.intellij.lang.annotations.Language
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class SiriOverlayPhase {
    LISTENING,
    THINKING,
    CONFIRMING,
    SPEAKING,
    COMPLETED,
    DISMISSING
}

@Language("AGSL")
private const val SIRI_EDGE_GLOW_AGSL = """
    uniform float2 uResolution;
    uniform float uTime;
    uniform float uAmplitude;
    uniform float uPhase;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / uResolution;
        float2 centered = uv * 2.0 - 1.0;

        float distEdge = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
        float glowThickness = 0.045 + uAmplitude * 0.055;
        float edgeMask = smoothstep(glowThickness, 0.0, distEdge);

        float angle = atan(centered.y, centered.x);
        float wave = sin(angle * 3.0 + uTime * 2.8) * 0.5 + 0.5;
        float wave2 = cos(angle * 2.0 - uTime * 2.1) * 0.5 + 0.5;

        half3 c1 = half3(0.0, 0.898, 1.0);   // Electric Cyan
        half3 c2 = half3(0.486, 0.302, 1.0); // Iridescent Violet
        half3 c3 = half3(1.0, 0.251, 0.506); // Prismatic Coral
        half3 c4 = half3(0.0, 0.902, 0.463); // Emerald Glow

        half3 color = mix(mix(c1, c2, wave), mix(c3, c4, wave2), 0.5 + 0.3 * sin(uTime + uPhase));
        half alpha = half(edgeMask * (0.65 + uAmplitude * 0.35));
        return half4(color * alpha, alpha);
    }
"""

@Composable
fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
        }.getOrDefault(1.0f)
        scale == 0.0f
    }
}

/**
 * Full-screen Siri-style flowing multicolor edge glow around the display perimeter.
 * Uses AGSL RuntimeShader on Android 13 (API 33+) with a smooth Compose Canvas sweep-gradient
 * fallback on API 29–32, respecting system reduced-motion settings.
 */
@Composable
fun SiriFullScreenEdgeGlow(
    phase: SiriOverlayPhase,
    amplitude: Float,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotionEnabled()
    val transition = rememberInfiniteTransition(label = "siri_edge_glow")
    val timeSec by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (reducedMotion) 0f else (2f * PI.toFloat()),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "edge_time"
    )

    val smoothAmplitude by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "siri_edge_amp"
    )

    val phaseFloat = when (phase) {
        SiriOverlayPhase.LISTENING -> 0f
        SiriOverlayPhase.THINKING -> 1.5f
        SiriOverlayPhase.CONFIRMING -> 2.5f
        SiriOverlayPhase.SPEAKING -> 3.5f
        SiriOverlayPhase.COMPLETED -> 4.5f
        SiriOverlayPhase.DISMISSING -> 5.5f
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(SIRI_EDGE_GLOW_AGSL) }
        Canvas(modifier = modifier.fillMaxSize()) {
            shader.setFloatUniform("uResolution", size.width, size.height)
            shader.setFloatUniform("uTime", timeSec)
            shader.setFloatUniform("uAmplitude", smoothAmplitude)
            shader.setFloatUniform("uPhase", phaseFloat)
            drawRect(brush = ShaderBrush(shader))
        }
    } else {
        Canvas(modifier = modifier.fillMaxSize()) {
            val strokePx = (14.dp.toPx() + smoothAmplitude * 18.dp.toPx())
            val degrees = (timeSec * 180f / PI.toFloat()) % 360f
            rotate(degrees = degrees, pivot = center) {
                drawRoundRect(
                    brush = Brush.sweepGradient(colors = AuraGlowColors, center = center),
                    topLeft = Offset(strokePx / 2f, strokePx / 2f),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(36.dp.toPx(), 36.dp.toPx()),
                    style = Stroke(width = strokePx)
                )
            }
        }
    }
}

/**
 * Central Siri-style reactive orb and waveform that responds to mic RMS amplitude (LISTENING),
 * swirls during inference (THINKING), and animates a live voice waveform during TTS (SPEAKING).
 */
@Composable
fun SiriCenterOrbWaveform(
    phase: SiriOverlayPhase,
    amplitude: Float,
    orbSize: Dp = 132.dp,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotionEnabled()
    val smoothAmp by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "siri_orb_amp"
    )
    val transition = rememberInfiniteTransition(label = "siri_orb")
    val spinAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (reducedMotion) 0f else 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (phase == SiriOverlayPhase.THINKING) 1400 else 2800,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_spin"
    )

    Canvas(modifier = modifier.size(orbSize)) {
        val baseRadius = size.minDimension * 0.30f
        val pulseBoost = smoothAmp * (size.minDimension * 0.16f)
        val outerRadius = baseRadius + pulseBoost

        // Outer soft aura halos
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    ElectricCyan.copy(alpha = 0.42f),
                    IridescentViolet.copy(alpha = 0.22f),
                    Color.Transparent
                ),
                center = center,
                radius = outerRadius * 1.45f
            ),
            radius = outerRadius * 1.45f,
            center = center
        )

        rotate(degrees = spinAngle, pivot = center) {
            drawCircle(
                brush = Brush.sweepGradient(colors = AuraGlowColors, center = center),
                radius = outerRadius,
                center = center,
                style = Stroke(width = 6.dp.toPx())
            )
        }

        drawCircle(
            color = Color(0xFF0E1320),
            radius = baseRadius * 0.88f,
            center = center
        )

        // Inner waveform bars
        val barCount = 5
        val spacing = (baseRadius * 1.1f) / barCount
        val startX = center.x - spacing * (barCount - 1) / 2f
        val rad = spinAngle * (PI.toFloat() / 180f)

        for (i in 0 until barCount) {
            val phaseWave = when (phase) {
                SiriOverlayPhase.LISTENING -> 0.25f + amplitude * (0.5f + 0.5f * sin(rad * 2f + i))
                SiriOverlayPhase.SPEAKING -> 0.35f + 0.55f * kotlin.math.abs(sin(rad * 3f + i * 0.9f))
                SiriOverlayPhase.THINKING -> 0.30f + 0.40f * cos(rad * 2f + i * 1.1f)
                else -> 0.22f
            }.coerceIn(0.15f, 1.0f)

            val barHeight = baseRadius * 1.15f * phaseWave
            val x = startX + i * spacing
            val barColor = when (i % 3) {
                0 -> ElectricCyan
                1 -> IridescentViolet
                else -> if (phase == SiriOverlayPhase.COMPLETED) EmeraldGlow else PrismaticCoral
            }

            drawLine(
                color = barColor,
                start = Offset(x, center.y - barHeight / 2f),
                end = Offset(x, center.y + barHeight / 2f),
                strokeWidth = 4.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}
