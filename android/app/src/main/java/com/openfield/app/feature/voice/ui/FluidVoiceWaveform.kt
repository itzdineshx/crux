package com.openfield.app.feature.voice.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.openfield.app.feature.voice.call.VoiceCallState
import kotlin.math.PI
import kotlin.math.sin

/**
 * Tri-color fluid harmonic wave visualizer blending subtle sky blue, soft pink, and warm orange.
 * Highly tuned for both Light Mode (soft luminous prism glow) and Dark Mode (radiant cosmic neon bloom).
 * Reacts to user voice amplitude (rmsDb) in real-time when listening, and breathes expressively
 * when thinking and speaking.
 */
@Composable
fun FluidVoiceWaveform(
    callState: VoiceCallState,
    modifier: Modifier = Modifier,
    onTap: () -> Unit = {}
) {
    val isDark = isSystemInDarkTheme()

    // Continuous time oscillator for smooth harmonic motion
    val infiniteTransition = rememberInfiniteTransition(label = "WaveformOscillator")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 2f * PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phaseAnimation"
    )

    // Breathing pulse for thinking & speaking states
    val breathScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathAnimation"
    )

    // Normalize amplitude from callState
    val targetAmplitude = when (callState) {
        is VoiceCallState.Listening -> {
            // rmsDb typically ranges from -2 to 10+ dB
            val normalizedRms = ((callState.rmsDb + 2f) / 12f).coerceIn(0.08f, 1.0f)
            if (callState.userSpeech.isNotBlank()) normalizedRms * 1.3f else 0.12f
        }
        is VoiceCallState.Thinking -> 0.28f * breathScale
        is VoiceCallState.Speaking -> 0.65f * breathScale
        is VoiceCallState.Paused -> 0.06f
        is VoiceCallState.Connecting -> 0.18f * breathScale
        is VoiceCallState.Ended -> 0.02f
    }

    val animatedAmplitude by animateFloatAsState(
        targetValue = targetAmplitude.coerceIn(0.05f, 1.0f),
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "amplitudeSpring"
    )

    // Tri-color palette: Subtle Bluish, Pinkish, Orangish combination
    val blueColor = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val pinkColor = if (isDark) Color(0xFFF472B6) else Color(0xFFDB2777)
    val orangeColor = if (isDark) Color(0xFFFB923C) else Color(0xFFEA580C)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap
            )
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val width = size.width
            val height = size.height
            val centerY = height / 2f

            // Sweep/Linear gradient across the canvas fusing Blue -> Pink -> Orange
            val waveBrush = Brush.linearGradient(
                colors = listOf(
                    blueColor.copy(alpha = if (isDark) 0.85f else 0.65f),
                    pinkColor.copy(alpha = if (isDark) 0.90f else 0.70f),
                    orangeColor.copy(alpha = if (isDark) 0.85f else 0.65f)
                ),
                start = Offset(0f, centerY),
                end = Offset(width, centerY)
            )

            val ambientGlowBrush = Brush.radialGradient(
                colors = listOf(
                    pinkColor.copy(alpha = if (isDark) 0.22f else 0.12f),
                    blueColor.copy(alpha = if (isDark) 0.15f else 0.08f),
                    Color.Transparent
                ),
                center = Offset(width / 2f, centerY),
                radius = width * 0.45f
            )

            // Draw soft background aura
            drawCircle(
                brush = ambientGlowBrush,
                radius = width * 0.45f * (0.8f + animatedAmplitude * 0.3f),
                center = Offset(width / 2f, centerY)
            )

            // Draw 3 layered harmonic waves with varying frequencies and phase shifts
            drawHarmonicWave(
                width = width,
                height = height,
                centerY = centerY,
                brush = waveBrush,
                amplitude = animatedAmplitude * 48.dp.toPx(),
                frequency = 1.0f,
                phase = phase,
                strokeWidth = if (isDark) 3.5.dp.toPx() else 3.0.dp.toPx(),
                blendMode = if (isDark) BlendMode.Screen else BlendMode.SrcOver
            )

            drawHarmonicWave(
                width = width,
                height = height,
                centerY = centerY,
                brush = Brush.linearGradient(
                    colors = listOf(
                        orangeColor.copy(alpha = if (isDark) 0.75f else 0.55f),
                        pinkColor.copy(alpha = if (isDark) 0.80f else 0.60f),
                        blueColor.copy(alpha = if (isDark) 0.75f else 0.55f)
                    ),
                    start = Offset(0f, centerY),
                    end = Offset(width, centerY)
                ),
                amplitude = animatedAmplitude * 36.dp.toPx(),
                frequency = 1.618f, // Golden ratio harmonic
                phase = phase + 1.2f,
                strokeWidth = if (isDark) 2.8.dp.toPx() else 2.4.dp.toPx(),
                blendMode = if (isDark) BlendMode.Screen else BlendMode.SrcOver
            )

            drawHarmonicWave(
                width = width,
                height = height,
                centerY = centerY,
                brush = Brush.linearGradient(
                    colors = listOf(
                        blueColor.copy(alpha = if (isDark) 0.60f else 0.40f),
                        orangeColor.copy(alpha = if (isDark) 0.65f else 0.45f),
                        pinkColor.copy(alpha = if (isDark) 0.60f else 0.40f)
                    ),
                    start = Offset(0f, centerY),
                    end = Offset(width, centerY)
                ),
                amplitude = animatedAmplitude * 24.dp.toPx(),
                frequency = 2.4f,
                phase = phase + 2.6f,
                strokeWidth = if (isDark) 2.0.dp.toPx() else 1.8.dp.toPx(),
                blendMode = if (isDark) BlendMode.Screen else BlendMode.SrcOver
            )
        }
    }
}

/**
 * Draws a tapered, phase-shifted harmonic sine wave across the canvas.
 * Applies a smooth sinusoidal window envelope so wave amplitudes gently taper to zero at horizontal edges.
 */
private fun DrawScope.drawHarmonicWave(
    width: Float,
    height: Float,
    centerY: Float,
    brush: Brush,
    amplitude: Float,
    frequency: Float,
    phase: Float,
    strokeWidth: Float,
    blendMode: BlendMode
) {
    val path = Path()
    val step = 4f
    var x = 0f

    var isFirst = true
    while (x <= width) {
        // Normalization [0..1]
        val progress = x / width
        // Hann/Sine window envelope to taper wave gracefully at edges
        val envelope = sin(progress * PI.toFloat())

        val y = centerY + sin(2f * PI.toFloat() * frequency * progress + phase) * amplitude * envelope

        if (isFirst) {
            path.moveTo(x, y)
            isFirst = false
        } else {
            path.lineTo(x, y)
        }
        x += step
    }

    drawPath(
        path = path,
        brush = brush,
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        ),
        blendMode = blendMode
    )
}
