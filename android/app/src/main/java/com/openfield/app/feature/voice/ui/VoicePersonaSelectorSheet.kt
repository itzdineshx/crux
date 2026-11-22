package com.openfield.app.feature.voice.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.feature.voice.SpeechSynthesisManager
import com.openfield.app.feature.voice.VoiceGender
import com.openfield.app.feature.voice.VoicePersona
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicePersonaSelectorSheet(
    speechSynthesisManager: SpeechSynthesisManager,
    onDismiss: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val surfaceColor = if (isDark) Color(0xFF161F2E) else Color.White
    val textPrimary = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)

    val currentPersona by speechSynthesisManager.selectedPersona.collectAsState()
    val currentPitch by speechSynthesisManager.speechPitch.collectAsState()
    val currentRate by speechSynthesisManager.speechRate.collectAsState()

    var tempPersona by remember { mutableStateOf(currentPersona) }
    var tempPitch by remember { mutableStateOf(currentPitch) }
    var tempRate by remember { mutableStateOf(currentRate) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = surfaceColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Voice & Speech Personas",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )
                    Text(
                        text = "Curated offline voices (Zero cloud reliance)",
                        style = MaterialTheme.typography.bodySmall,
                        color = textSecondary
                    )
                }

                IconButton(
                    onClick = {
                        speechSynthesisManager.previewPersona(tempPersona, tempPitch, tempRate)
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color(0xFF38BDF8).copy(alpha = 0.2f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Test Voice Sample",
                        tint = Color(0xFF0284C7)
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 16.dp),
                color = if (isDark) Color(0xFF243247) else Color(0xFFE2E8F0)
            )

            // Persona Cards
            Text(
                text = "SELECT PERSONA",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = textSecondary,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 270.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(VoicePersona.ALL_PERSONAS, key = { it.id }) { persona ->
                    val isSelected = (persona.id == tempPersona.id)
                    val cardBorder = if (isSelected) {
                        BorderStroke(2.dp, Color(0xFF38BDF8))
                    } else {
                        BorderStroke(1.dp, if (isDark) Color(0xFF243247) else Color(0xFFE2E8F0))
                    }

                    val cardBackground = if (isSelected) {
                        Color(0xFF38BDF8).copy(alpha = if (isDark) 0.16f else 0.08f)
                    } else {
                        if (isDark) Color(0xFF131B2A) else Color(0xFFF8FAFC)
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cardBackground,
                        border = cardBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                tempPersona = persona
                                tempPitch = persona.defaultPitch
                                tempRate = persona.defaultRate
                                speechSynthesisManager.previewPersona(persona, persona.defaultPitch, persona.defaultRate)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = persona.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = textPrimary
                                    )

                                    // Gender Badge
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = when (persona.gender) {
                                            VoiceGender.FEMALE -> Color(0xFFF472B6).copy(alpha = 0.2f)
                                            VoiceGender.MALE -> Color(0xFF38BDF8).copy(alpha = 0.2f)
                                            VoiceGender.NEUTRAL -> Color(0xFF94A3B8).copy(alpha = 0.2f)
                                        }
                                    ) {
                                        Text(
                                            text = when (persona.gender) {
                                                VoiceGender.FEMALE -> "♀ Female"
                                                VoiceGender.MALE -> "♂ Male"
                                                VoiceGender.NEUTRAL -> "⚙ Default"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = when (persona.gender) {
                                                VoiceGender.FEMALE -> Color(0xFFDB2777)
                                                VoiceGender.MALE -> Color(0xFF0284C7)
                                                VoiceGender.NEUTRAL -> textSecondary
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = persona.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = textSecondary
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Sample preview button
                                IconButton(
                                    onClick = {
                                        speechSynthesisManager.previewPersona(persona, tempPitch, tempRate)
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Preview ${persona.displayName}",
                                        tint = if (isSelected) Color(0xFF0284C7) else textSecondary
                                    )
                                }

                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .background(Color(0xFF38BDF8), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Sliders: Speech Rate & Pitch
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDark) Color(0xFF131B2A) else Color(0xFFF1F5F9))
                    .padding(16.dp)
            ) {
                // Speech Rate Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Speed: ${String.format(Locale.getDefault(), "%.2fx", tempRate)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = textPrimary
                    )
                    Text(
                        text = if (tempRate < 1.0f) "Slower" else if (tempRate > 1.0f) "Faster" else "Normal",
                        style = MaterialTheme.typography.bodySmall,
                        color = textSecondary
                    )
                }
                Slider(
                    value = tempRate,
                    onValueChange = { tempRate = it },
                    valueRange = 0.8f..1.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFF38BDF8),
                        activeTrackColor = Color(0xFF38BDF8)
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Pitch Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Pitch: ${String.format(Locale.getDefault(), "%.2fx", tempPitch)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = textPrimary
                    )
                    Text(
                        text = if (tempPitch < 1.0f) "Deeper" else if (tempPitch > 1.0f) "Higher" else "Natural",
                        style = MaterialTheme.typography.bodySmall,
                        color = textSecondary
                    )
                }
                Slider(
                    value = tempPitch,
                    onValueChange = { tempPitch = it },
                    valueRange = 0.7f..1.4f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFF472B6),
                        activeTrackColor = Color(0xFFF472B6)
                    )
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Save and Apply Button
            Button(
                onClick = {
                    speechSynthesisManager.setPersona(tempPersona, save = true)
                    speechSynthesisManager.setPitch(tempPitch, save = true)
                    speechSynthesisManager.setSpeechRate(tempRate, save = true)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF0284C7),
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = "Apply Voice Persona",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
