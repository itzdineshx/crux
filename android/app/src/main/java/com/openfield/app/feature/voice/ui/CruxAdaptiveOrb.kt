package com.openfield.app.feature.voice.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class CruxOrbState {
    Idle, Listening, Thinking, Speaking
}

/**
 * Adaptive Voice Orb inspired by ChatGPT Voice Mode.
 * Reacts dynamically to live microphone RMS dB and TTS speech synthesis amplitude.
 *
 * Light Mode: Clean Sky Blue & Drifting White Clouds aesthetic.
 * Dark Mode: Dark Sapphire Glass Sphere with Luminous Cyan/White Energy Waves.
 */
@Composable
fun CruxAdaptiveOrb(
    state: CruxOrbState,
    amplitude: Float, // 0.0f to 1.0f (live mic or TTS audio volume)
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    darkTheme: Boolean = isSystemInDarkTheme(),
    onClick: () -> Unit = {}
) {
    // 1. Smooth voice amplitude with spring physics so motion feels fluid
    val smoothAmplitude by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "amplitude"
    )

    // 2. Scale dynamics based on agent state
    val targetScale = when (state) {
        CruxOrbState.Idle -> 1.0f
        CruxOrbState.Listening -> 1.0f + (smoothAmplitude * 0.14f)
        CruxOrbState.Thinking -> 0.94f
        CruxOrbState.Speaking -> 1.0f + (smoothAmplitude * 0.18f)
    }
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "scale"
    )

    // 3. Continuous motion timers (100% compatible with Android 10+ / API 29+)
    val infiniteTransition = rememberInfiniteTransition(label = "orbMotion")
    val cycleMs = if (state == CruxOrbState.Thinking) 2200 else 6000

    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    val breathe by infiniteTransition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )

    val finalScale = if (state == CruxOrbState.Idle) breathe else animatedScale

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = finalScale
                scaleY = finalScale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (darkTheme) {
                drawDarkSapphireWavesOrb(
                    phase = phase,
                    amplitude = smoothAmplitude,
                    isThinking = state == CruxOrbState.Thinking
                )
            } else {
                drawLightSkyCloudsOrb(
                    phase = phase,
                    amplitude = smoothAmplitude
                )
            }
        }
    }
}

/**
 * LIGHT MODE: Clean ChatGPT-style Sky Blue & White Clouds Orb (Exact match to Image 1).
 * Features deep azure base, soft daylight cyan upper sky, and billowy volumetric cumulus clouds.
 */
private fun DrawScope.drawLightSkyCloudsOrb(
    phase: Float,
    amplitude: Float
) {
    val w = size.width
    val h = size.height
    val center = Offset(w / 2f, h / 2f)
    val radius = w / 2f

    // 1. Base vibrant sky gradient (Deep azure at bottom, crisp daylight sky at top)
    val deepCobalt = Color(0xFF0066FF)
    val vibrantAzure = Color(0xFF0A7AFF)
    val daylightBlue = Color(0xFF38A3FF)
    val paleSkyCyan = Color(0xFFA0D7FF)
    val cloudWhite = Color(0xFFFFFFFF)
    val cloudMist = Color(0xFFE0F2FE)
    val cloudShadow = Color(0xFF1E88E5)

    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(paleSkyCyan, daylightBlue, vibrantAzure, deepCobalt),
            startY = 0f,
            endY = h
        )
    )

    // 2. Lower sky deep atmospheric swell
    val swellOffset = Offset(
        x = center.x + cos(phase * 0.7f) * (radius * 0.22f),
        y = center.y + (radius * 0.32f) + sin(phase * 0.8f) * (radius * 0.10f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                deepCobalt.copy(alpha = 0.90f),
                vibrantAzure.copy(alpha = 0.40f),
                Color.Transparent
            ),
            center = swellOffset,
            radius = radius * 1.05f
        ),
        radius = radius * 1.15f,
        center = swellOffset
    )

    // 3. Volumetric cumulus cloudbank across the upper-center (Matching Image 1)
    // Cloud underside shading (gives 3D volume underneath the puffs)
    val shadowOffset = Offset(
        x = center.x + sin(phase * 0.85f) * (radius * 0.25f),
        y = center.y + (radius * 0.05f) + cos(phase * 0.75f) * (radius * 0.08f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                cloudShadow.copy(alpha = 0.32f),
                Color.Transparent
            ),
            center = shadowOffset,
            radius = radius * 0.85f
        ),
        radius = radius * 0.95f,
        center = shadowOffset
    )

    // Primary billowy cumulus puff (Left-Center)
    val puff1Offset = Offset(
        x = center.x - (radius * 0.18f) + cos(phase * 0.9f) * (radius * 0.22f),
        y = center.y - (radius * 0.14f) + sin(phase * 0.7f) * (radius * 0.12f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                cloudWhite.copy(alpha = 0.98f),
                cloudMist.copy(alpha = 0.75f),
                cloudMist.copy(alpha = 0.25f),
                Color.Transparent
            ),
            center = puff1Offset,
            radius = radius * (0.75f + amplitude * 0.16f)
        ),
        radius = radius * 1.05f,
        center = puff1Offset
    )

    // Secondary billowing cumulus puff (Upper-Right)
    val puff2Offset = Offset(
        x = center.x + (radius * 0.20f) - sin(phase * 1.1f) * (radius * 0.24f),
        y = center.y - (radius * 0.24f) - cos(phase * 0.85f) * (radius * 0.10f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                cloudWhite.copy(alpha = 0.96f),
                cloudMist.copy(alpha = 0.60f),
                Color.Transparent
            ),
            center = puff2Offset,
            radius = radius * (0.65f + amplitude * 0.14f)
        ),
        radius = radius * 0.90f,
        center = puff2Offset
    )

    // Tertiary soft vapor veil drifting across middle (connects the puffs into a rolling cloudbank)
    val veilOffset = Offset(
        x = center.x + sin(phase * 0.65f) * (radius * 0.30f),
        y = center.y - (radius * 0.04f) + cos(phase * 0.95f) * (radius * 0.10f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                cloudWhite.copy(alpha = 0.92f),
                cloudMist.copy(alpha = 0.45f),
                Color.Transparent
            ),
            center = veilOffset,
            radius = radius * (0.80f + amplitude * 0.20f)
        ),
        radius = radius * 1.10f,
        center = veilOffset
    )

    // Additional subtle cloud wisp curling towards upper edge
    val wispOffset = Offset(
        x = center.x - (radius * 0.30f) + cos(phase * 1.25f) * (radius * 0.18f),
        y = center.y - (radius * 0.35f) + sin(phase * 1.15f) * (radius * 0.08f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                cloudWhite.copy(alpha = 0.85f),
                cloudMist.copy(alpha = 0.35f),
                Color.Transparent
            ),
            center = wispOffset,
            radius = radius * 0.50f
        ),
        radius = radius * 0.70f,
        center = wispOffset
    )

    // 4. Razor-sharp clean outer rim with subtle specular highlight against white background
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(
                cloudWhite.copy(alpha = 0.70f),
                paleSkyCyan.copy(alpha = 0.30f),
                Color.Transparent,
                vibrantAzure.copy(alpha = 0.35f)
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        ),
        radius = radius - 0.75.dp.toPx(),
        center = center,
        style = Stroke(width = 1.5.dp.toPx())
    )
}

/**
 * DARK MODE: Dark Sapphire Glass Sphere with Luminous Cyan/White Energy Waves (Exact match to Image 2).
 * Features 3D glass spherical lens, specular crescent reflection, and flowing silk energy ribbons.
 */
private fun DrawScope.drawDarkSapphireWavesOrb(
    phase: Float,
    amplitude: Float,
    isThinking: Boolean
) {
    val w = size.width
    val h = size.height
    val center = Offset(w / 2f, h / 2f)
    val radius = w / 2f

    val obsidianBase = Color(0xFF030914)
    val deepSapphireCenter = Color(0xFF0B254E)
    val midNavy = Color(0xFF06142B)
    val electricCyan = Color(0xFF38BDF8)
    val brightIce = Color(0xFFE0F2FE)
    val deepRoyalCyan = Color(0xFF0284C7)

    // 1. Ambient outer aura behind the glass sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                deepRoyalCyan.copy(alpha = 0.22f + amplitude * 0.16f),
                deepRoyalCyan.copy(alpha = 0.08f),
                Color.Transparent
            ),
            center = center,
            radius = radius * 1.30f
        ),
        radius = radius * 1.30f,
        center = center
    )

    // 2. 3D Sapphire glass sphere body
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                deepSapphireCenter,
                midNavy,
                obsidianBase
            ),
            center = Offset(center.x, center.y - radius * 0.12f),
            radius = radius
        ),
        radius = radius,
        center = center
    )

    // 3. Soft internal cyan core nebula behind ribbons
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                electricCyan.copy(alpha = 0.26f + amplitude * 0.24f),
                deepRoyalCyan.copy(alpha = 0.12f),
                Color.Transparent
            ),
            center = center,
            radius = radius * 0.85f
        ),
        radius = radius * 0.85f,
        center = center
    )

    // 4. Flowing silk energy ribbons (Matching Image 2's luminous translucent wave ribbons)
    val baseWaveHeight = radius * (0.12f + amplitude * 0.25f + if (isThinking) 0.08f else 0f)

    // 4a. Broad, glowing cyan outer ribbon halo
    drawEnergyRibbon(
        phase = phase,
        frequency = 1.9f,
        waveHeight = baseWaveHeight * 1.1f,
        verticalOffset = 0f,
        strokeWidth = radius * 0.16f,
        color = deepRoyalCyan.copy(alpha = 0.40f + amplitude * 0.20f)
    )

    // 4b. Secondary counter-weaving silk ribbon
    drawEnergyRibbon(
        phase = -phase * 1.25f + 1.8f,
        frequency = 2.4f,
        waveHeight = baseWaveHeight * 0.90f,
        verticalOffset = -radius * 0.03f,
        strokeWidth = radius * 0.08f,
        color = electricCyan.copy(alpha = 0.70f + amplitude * 0.20f)
    )

    // 4c. Primary vibrant cyan energy ribbon
    drawEnergyRibbon(
        phase = phase * 1.15f + 0.6f,
        frequency = 2.1f,
        waveHeight = baseWaveHeight,
        verticalOffset = radius * 0.02f,
        strokeWidth = radius * 0.045f,
        color = electricCyan.copy(alpha = 0.92f)
    )

    // 4d. Brilliant white-cyan incandescent core ribbon
    drawEnergyRibbon(
        phase = phase * 1.15f + 0.6f,
        frequency = 2.1f,
        waveHeight = baseWaveHeight,
        verticalOffset = radius * 0.02f,
        strokeWidth = radius * 0.018f,
        color = Color.White.copy(alpha = 0.96f)
    )

    // 5. 3D Glass refraction: Inner dark perimeter vignette
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.Transparent,
                obsidianBase.copy(alpha = 0.35f),
                obsidianBase.copy(alpha = 0.75f)
            ),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )

    // 6. 3D Glass specular lens sheen across top rim (Matching Image 2's glass bubble highlight)
    drawCircle(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.42f),
                brightIce.copy(alpha = 0.18f),
                Color.Transparent
            ),
            startY = center.y - radius,
            endY = center.y - radius * 0.35f
        ),
        radius = radius - 1.5.dp.toPx(),
        center = center,
        style = Stroke(width = 3.dp.toPx())
    )

    // 7. Outer luminous glass rim stroke (cyan/ice specular edge)
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(
                brightIce.copy(alpha = 0.75f),
                electricCyan.copy(alpha = 0.50f),
                Color.Transparent,
                electricCyan.copy(alpha = 0.35f),
                brightIce.copy(alpha = 0.60f)
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        ),
        radius = radius - 1.dp.toPx(),
        center = center,
        style = Stroke(width = 2.5.dp.toPx())
    )
}

private fun DrawScope.drawEnergyRibbon(
    phase: Float,
    frequency: Float,
    waveHeight: Float,
    verticalOffset: Float,
    strokeWidth: Float,
    color: Color
) {
    val w = size.width
    val centerY = (size.height / 2f) + verticalOffset
    val path = Path()
    val steps = 64

    for (i in 0..steps) {
        val progress = i / steps.toFloat()
        val x = progress * w
        // Taper the wave smoothly at the left and right edges of the sphere
        val edgeTaper = sin(progress * PI).toFloat()
        val y = centerY + sin(progress * frequency * PI + phase).toFloat() * waveHeight * edgeTaper

        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }

    drawPath(
        path = path,
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                color,
                Color.White.copy(alpha = color.alpha),
                color,
                Color.Transparent
            )
        ),
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round
        )
    )
}

@Preview(showBackground = true)
@Composable
private fun CruxAdaptiveOrbPreview() {
    var darkMode by remember { mutableStateOf(true) }
    var state by remember { mutableStateOf(CruxOrbState.Listening) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (darkMode) Color(0xFF0E131B) else Color.White)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (darkMode) "Dark Mode" else "Light Mode",
                color = if (darkMode) Color.White else Color.Black
            )
            Spacer(Modifier.width(12.dp))
            Switch(checked = darkMode, onCheckedChange = { darkMode = it })
        }

        CruxAdaptiveOrb(
            state = state,
            amplitude = 0.55f,
            size = 200.dp,
            darkTheme = darkMode
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CruxOrbState.entries.forEach { orbState ->
                Button(onClick = { state = orbState }) {
                    Text(orbState.name)
                }
            }
        }
    }
}
