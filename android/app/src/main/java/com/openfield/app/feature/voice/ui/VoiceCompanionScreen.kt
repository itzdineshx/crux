package com.openfield.app.feature.voice.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.openfield.app.feature.voice.VoiceLanguageManager
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.feature.voice.call.VoiceCallManager
import com.openfield.app.feature.voice.call.VoiceCallState
import com.openfield.app.feature.voice.call.VoiceCallTurn
import java.text.SimpleDateFormat
import java.util.*

/**
 * Subtle hardware haptic tick for turn transitions and button presses.
 * Eliminates continuous or heavy motor buzzing.
 */
private fun performSubtleHapticTick(context: Context) {
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator?.hasVibrator() == true) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(12)
            }
        }
    } catch (_: Exception) {}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceCompanionScreen(
    voiceCallManager: VoiceCallManager,
    onClose: () -> Unit
) {
    val palette = com.openfield.app.core.theme.LocalCruxPalette.current
    val isDark = palette.isDark
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val callState by voiceCallManager.callState.collectAsState()
    val turns by voiceCallManager.turns.collectAsState()
    val durationSeconds by voiceCallManager.durationSeconds.collectAsState()
    val isMuted by voiceCallManager.isMuted.collectAsState()
    val isSpeakerphoneOn by voiceCallManager.isSpeakerphoneOn.collectAsState()
    val statusNote by voiceCallManager.statusNote.collectAsState()
    val isUsingOnlineFallback by voiceCallManager.isUsingOnlineFallback.collectAsState()

    var showTranscriptSheet by remember { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }
    var showVoiceSelectorSheet by remember { mutableStateOf(false) }
    var showCallEndedSheet by remember { mutableStateOf(false) }
    var isDismissing by remember { mutableStateOf(false) }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
    }

    val voiceLanguageManager = voiceCallManager.voiceInputManager.languageManager
    val selectedVoiceLang by voiceLanguageManager.selectedLanguage.collectAsState()
    val selectedVoiceTags by voiceLanguageManager.selectedLanguageTags.collectAsState()

    // Start call automatically once microphone permission is ready
    LaunchedEffect(hasAudioPermission) {
        if (hasAudioPermission) {
            voiceCallManager.startCall()
        }
    }

    // Re-check microphone permission when returning from App Settings
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasAudioPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Single-guarded safe close to prevent double-pop blank screen
    val safeCloseToChatOrHome: () -> Unit = {
        if (!isDismissing) {
            isDismissing = true
            voiceCallManager.endCall()
            onClose()
        }
    }

    // Trigger end options when call finishes
    LaunchedEffect(callState) {
        if (callState is VoiceCallState.Ended) {
            if (turns.isNotEmpty()) {
                showCallEndedSheet = true
            } else {
                safeCloseToChatOrHome()
            }
        }
    }

    // Clean background and surface adapting strictly to in-app CruxPalette
    val backgroundColor = if (isDark) palette.background else Color.White
    val surfaceColor = if (isDark) palette.cardBackground else Color.White
    val textPrimary = if (isDark) palette.navyText else Color(0xFF0F172A)
    val textSecondary = if (isDark) palette.secondaryText else Color(0xFF64748B)

    // Map callState to CruxOrbState
    val orbState = remember(callState) {
        when (callState) {
            is VoiceCallState.Listening -> CruxOrbState.Listening
            is VoiceCallState.Thinking -> CruxOrbState.Thinking
            is VoiceCallState.Speaking -> CruxOrbState.Speaking
            else -> CruxOrbState.Idle
        }
    }

    // Subtle discrete haptic feedback only on major phase transitions (e.g. Listening -> Thinking -> Speaking)
    // NEVER vibrates continuously during listening or speaking
    var previousOrbState by remember { mutableStateOf<CruxOrbState?>(null) }
    LaunchedEffect(orbState) {
        if (previousOrbState != null && previousOrbState != orbState) {
            if (orbState == CruxOrbState.Thinking || orbState == CruxOrbState.Speaking) {
                performSubtleHapticTick(context)
            }
        }
        previousOrbState = orbState
    }

    // Dynamic speaking wave modulation
    val infiniteTransition = rememberInfiniteTransition(label = "VoiceCompanionDynamics")
    val speakingBreath by infiniteTransition.animateFloat(
        initialValue = 0.50f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speakingBreath"
    )

    val orbAmplitude = when (val state = callState) {
        is VoiceCallState.Listening -> {
            val normalized = ((state.rmsDb + 2f) / 10f).coerceIn(0f, 1f)
            if (state.userSpeech.isNotBlank()) (normalized * 1.25f).coerceIn(0.18f, 1f) else normalized * 0.45f
        }
        is VoiceCallState.Speaking -> speakingBreath
        is VoiceCallState.Thinking -> 0.15f
        else -> 0f
    }

    val formattedDuration = remember(durationSeconds) {
        val minutes = durationSeconds / 60
        val seconds = durationSeconds % 60
        String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }

    Scaffold(
        containerColor = backgroundColor,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { safeCloseToChatOrHome() },
                    modifier = Modifier
                        .size(44.dp)
                        .background(surfaceColor.copy(alpha = 0.8f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Minimize or End Call",
                        tint = textPrimary
                    )
                }

                // Call status header
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when (callState) {
                                        is VoiceCallState.Paused -> Color(0xFFF59E0B)
                                        is VoiceCallState.Speaking -> Color(0xFF38BDF8)
                                        is VoiceCallState.Listening -> Color(0xFF10B981)
                                        else -> Color(0xFF94A3B8)
                                    }
                                )
                        )
                        Text(
                            text = "CRUX AI Voice",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary
                        )
                    }
                    Text(
                        text = when {
                            callState is VoiceCallState.Paused -> "Paused • $formattedDuration"
                            isUsingOnlineFallback -> "Online Voice (${selectedVoiceLang.displayName}) • $formattedDuration"
                            else -> "Offline (${selectedVoiceLang.displayName}) • $formattedDuration"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = textSecondary
                    )
                }

                // Top Options Menu (3 dots)
                Box {
                    IconButton(
                        onClick = { showTopMenu = true },
                        modifier = Modifier
                            .size(44.dp)
                            .background(surfaceColor.copy(alpha = 0.8f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Voice Call Options",
                            tint = textPrimary
                        )
                    }

                    DropdownMenu(
                        expanded = showTopMenu,
                        onDismissRequest = { showTopMenu = false },
                        modifier = Modifier.background(surfaceColor)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Change Voice (Male / Female)") },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                            },
                            onClick = {
                                showTopMenu = false
                                showVoiceSelectorSheet = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("View Full Transcript") },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null)
                            },
                            onClick = {
                                showTopMenu = false
                                showTranscriptSheet = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isSpeakerphoneOn) "Switch to Earpiece" else "Switch to Speakerphone") },
                            leadingIcon = {
                                Icon(if (isSpeakerphoneOn) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                            },
                            onClick = {
                                showTopMenu = false
                                voiceCallManager.toggleSpeakerphone()
                            }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("End Voice Call", color = Color(0xFFEF4444)) },
                            leadingIcon = {
                                Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFFEF4444))
                            },
                            onClick = {
                                showTopMenu = false
                                voiceCallManager.endCall()
                            }
                        )
                    }
                }
            }
        },
        bottomBar = {
            // Call Action Dock - ChatGPT-style controls with End Call on the last right
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(36.dp),
                    color = surfaceColor.copy(alpha = if (isDark) 0.94f else 0.98f),
                    shadowElevation = 10.dp,
                    border = BorderStroke(1.dp, if (isDark) Color(0xFF243247) else Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. Mute / Unmute
                        IconButton(
                            onClick = {
                                performSubtleHapticTick(context)
                                voiceCallManager.toggleMute()
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .background(
                                    if (isMuted) Color(0xFFEF4444).copy(alpha = 0.2f)
                                    else if (isDark) Color(0xFF243247) else Color(0xFFF1F5F9),
                                    CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                tint = if (isMuted) Color(0xFFEF4444) else textPrimary
                            )
                        }

                        // 2. Speakerphone Toggle
                        IconButton(
                            onClick = {
                                performSubtleHapticTick(context)
                                voiceCallManager.toggleSpeakerphone()
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .background(
                                    if (isSpeakerphoneOn) Color(0xFF38BDF8).copy(alpha = 0.2f)
                                    else if (isDark) Color(0xFF243247) else Color(0xFFF1F5F9),
                                    CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = if (isSpeakerphoneOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                contentDescription = if (isSpeakerphoneOn) "Speakerphone On" else "Earpiece",
                                tint = if (isSpeakerphoneOn) Color(0xFF0284C7) else textPrimary
                            )
                        }

                        // 3. Transcript Drawer Button with Badge
                        IconButton(
                            onClick = {
                                performSubtleHapticTick(context)
                                showTranscriptSheet = true
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .background(
                                    if (isDark) Color(0xFF243247) else Color(0xFFF1F5F9),
                                    CircleShape
                                )
                        ) {
                            BadgedBox(
                                badge = {
                                    if (turns.isNotEmpty()) {
                                        Badge(
                                            containerColor = Color(0xFF38BDF8),
                                            contentColor = Color.White
                                        ) {
                                            Text(turns.size.toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Chat,
                                    contentDescription = "View Transcript",
                                    tint = textPrimary
                                )
                            }
                        }

                        // 4. End Call Button (On the LAST RIGHT: Prominent Red Circular Button with Close "X" Icon)
                        IconButton(
                            onClick = {
                                performSubtleHapticTick(context)
                                voiceCallManager.endCall()
                            },
                            modifier = Modifier
                                .size(56.dp)
                                .shadow(8.dp, CircleShape)
                                .background(Color(0xFFEF4444), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "End Call",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            if (!hasAudioPermission) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = surfaceColor),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, if (isDark) Color(0xFF243247) else Color(0xFFE2E8F0)),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.MicOff,
                                contentDescription = null,
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Microphone Permission Required",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = textPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Voice Companion requires microphone access so you can speak hands-free with CRUX.\n\nAll voice processing happens 100% offline on your device.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = textSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                            Button(
                                onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Allow Microphone", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    try {
                                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.fromParts("package", context.packageName, null)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) {}
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open App Settings", color = textPrimary)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(
                                onClick = { safeCloseToChatOrHome() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Close", color = textSecondary)
                            }
                        }
                    }
                }
            } else {
                // State Pill Indicator
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = when {
                        callState is VoiceCallState.Listening && statusNote != null ->
                            Color(0xFFF59E0B).copy(alpha = if (isDark) 0.25f else 0.15f)
                        callState is VoiceCallState.Listening ->
                            Color(0xFF10B981).copy(alpha = if (isDark) 0.25f else 0.15f)
                        callState is VoiceCallState.Thinking ->
                            Color(0xFFF59E0B).copy(alpha = if (isDark) 0.25f else 0.15f)
                        callState is VoiceCallState.Speaking ->
                            Color(0xFF38BDF8).copy(alpha = if (isDark) 0.25f else 0.15f)
                        else -> Color(0xFF64748B).copy(alpha = if (isDark) 0.25f else 0.15f)
                    },
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Text(
                        text = when (callState) {
                            is VoiceCallState.Connecting -> "Connecting Voice Engine..."
                            is VoiceCallState.Listening -> when (statusNote) {
                                "Starting the microphone..." -> "Starting microphone..."
                                "Finishing speech recognition..." -> "Processing speech..."
                                null -> "Listening to you..."
                                else -> "Voice Notice"
                            }
                            is VoiceCallState.Thinking -> "CRUX is thinking..."
                            is VoiceCallState.Speaking -> "CRUX is speaking"
                            is VoiceCallState.Paused -> "Call on hold"
                            is VoiceCallState.Ended -> "Call Ended"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            callState is VoiceCallState.Listening && statusNote != null ->
                                if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
                            callState is VoiceCallState.Listening ->
                                if (isDark) Color(0xFF34D399) else Color(0xFF059669)
                            callState is VoiceCallState.Thinking ->
                                if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
                            callState is VoiceCallState.Speaking ->
                                if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
                            else -> textSecondary
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                // Center Stage: ChatGPT-Style Adaptive Voice Orb
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CruxAdaptiveOrb(
                        state = orbState,
                        amplitude = orbAmplitude,
                        size = 250.dp,
                        darkTheme = isDark,
                        onClick = {
                            if (callState is VoiceCallState.Speaking || callState is VoiceCallState.Thinking) {
                                performSubtleHapticTick(context)
                                voiceCallManager.interrupt()
                            } else if (statusNote != null) {
                                performSubtleHapticTick(context)
                                voiceCallManager.retryListening()
                            }
                        }
                    )
                }

                // Multi-language quick switcher when user selected multiple languages in Settings
                if (selectedVoiceTags.size > 1) {
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 10.dp)
                    ) {
                        items(selectedVoiceTags.toList()) { tag ->
                            val lang = VoiceLanguageManager.findByTag(tag)
                            val active = lang.tag == selectedVoiceLang.tag
                            FilterChip(
                                selected = active,
                                onClick = { voiceCallManager.switchLanguage(lang.tag) },
                                label = { Text(lang.displayName, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                // Live Floating Subtitle / Transcript Bubble
                AnimatedContent(
                    targetState = callState to statusNote,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "SubtitleAnimation"
                ) { (state, activeNote) ->
                    val subtitleText = when (state) {
                        is VoiceCallState.Listening -> {
                            when {
                                state.userSpeech.isNotBlank() -> state.userSpeech
                                activeNote != null -> activeNote
                                else -> "Speak naturally. CRUX is listening..."
                            }
                        }
                        is VoiceCallState.Thinking -> "Thinking about: \"${state.query}\""
                        is VoiceCallState.Speaking -> {
                            if (state.spokenSentence.isNotBlank()) state.spokenSentence else state.fullResponse
                        }
                        is VoiceCallState.Paused -> "Conversation paused. Tap play to resume."
                        is VoiceCallState.Connecting -> "Starting the microphone..."
                        is VoiceCallState.Ended -> "Call concluded."
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = surfaceColor.copy(alpha = if (isDark) 0.85f else 0.90f),
                        border = BorderStroke(1.dp, if (isDark) Color(0xFF243247) else Color(0xFFE2E8F0)),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = textPrimary,
                                textAlign = TextAlign.Center,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (state is VoiceCallState.Speaking) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Tap orb to interrupt",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textSecondary.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    // Modal Transcript Sheet
    if (showTranscriptSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTranscriptSheet = false },
            containerColor = surfaceColor,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Call Transcript (${turns.size} turns)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )

                    if (turns.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                val transcript = turns.joinToString("\n\n") { turn ->
                                    val speaker = if (turn.role == "user") "You" else "CRUX"
                                    "[$speaker]: ${turn.text}"
                                }
                                clipboard.setText(AnnotatedString(transcript))
                                Toast.makeText(context, "Transcript copied to clipboard", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy Transcript",
                                tint = textSecondary
                            )
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
                )

                if (turns.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No speech turns recorded yet in this call.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = textSecondary
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(turns, key = { it.id }) { turn ->
                            val isUser = turn.role == "user"
                            val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(turn.timestamp))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isUser) {
                                            if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.35f) else Color(0xFFE0F2FE)
                                        } else {
                                            if (isDark) Color(0xFF334155).copy(alpha = 0.35f) else Color(0xFFF1F5F9)
                                        }
                                    )
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (isUser) "You" else "CRUX",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isUser) Color(0xFF38BDF8) else Color(0xFFF472B6)
                                    )
                                    Text(
                                        text = timeStr,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = textSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = turn.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Modal Call Ended Options Sheet (ChatGPT Style)
    if (showCallEndedSheet) {
        ModalBottomSheet(
            onDismissRequest = { safeCloseToChatOrHome() },
            containerColor = surfaceColor,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(Color(0xFF10B981).copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Voice Call Concluded",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = textPrimary
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Duration: $formattedDuration • ${turns.size} speech turns recorded",
                    style = MaterialTheme.typography.bodyMedium,
                    color = textSecondary
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Option 1: Continue in Chat (ChatGPT style)
                Button(
                    onClick = {
                        showCallEndedSheet = false
                        safeCloseToChatOrHome()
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
                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Continue in Chat", fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Option 2: Start New Call
                OutlinedButton(
                    onClick = {
                        showCallEndedSheet = false
                        voiceCallManager.startCall()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1))
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = textPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Start New Call", color = textPrimary, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Option 3: Return to Home
                TextButton(
                    onClick = {
                        showCallEndedSheet = false
                        safeCloseToChatOrHome()
                    }
                ) {
                    Text("Done", color = textSecondary)
                }
            }
        }
    }

    // Modal Voice Persona Selector Sheet (Male/Female voices & pitch/speed tuning)
    if (showVoiceSelectorSheet) {
        VoicePersonaSelectorSheet(
            speechSynthesisManager = voiceCallManager.speechSynthesis,
            onDismiss = { showVoiceSelectorSheet = false }
        )
    }
}
