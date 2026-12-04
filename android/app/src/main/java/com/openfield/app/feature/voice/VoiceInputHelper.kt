package com.openfield.app.feature.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.data.repository.OpenFieldRepository

class VoiceInputHandle internal constructor(
    private val inputState: State<VoiceInputState>,
    val toggle: () -> Unit,
    val stop: () -> Unit,
    val cancel: () -> Unit
) {
    val isListening: Boolean get() = when (inputState.value) {
        VoiceInputState.Starting, VoiceInputState.Listening, VoiceInputState.Processing -> true
        else -> false
    }

    val recordingHint: String get() = when (inputState.value) {
        VoiceInputState.Starting -> "Starting microphone..."
        VoiceInputState.Processing -> "Recognizing speech..."
        else -> "Listening... (speak clearly)"
    }
}

/**
 * Clean microphone dictation for any text field:
 * - Checks RECORD_AUDIO permission and shows an offline-privacy explanation if denied.
 * - Starts recognition immediately on tap if audio permission is granted.
 * - Informs the user cleanly via Toast if a language pack is missing or an error occurs.
 * - Appends recognized speech through [onText].
 * - On-device recognition by default, with separately opted-in online fallback.
 */
@Composable
fun rememberVoiceInput(onText: (String) -> Unit): VoiceInputHandle {
    val context = LocalContext.current
    val repository = remember { OpenFieldRepository.getInstance() }
    val languageManager = repository.voiceLanguageManager
    val manager = remember { VoiceInputManager(context, languageManager) }

    val inputState = manager.state.collectAsState()
    val state by inputState
    val latestOnText by rememberUpdatedState(onText)

    var showPermissionRationale by remember { mutableStateOf(false) }
    var showNoSpeechServiceDialog by remember { mutableStateOf(false) }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, manager) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) manager.cancelListening()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            manager.release()
        }
    }

    LaunchedEffect(state) {
        when (val current = state) {
            is VoiceInputState.Error -> {
                Toast.makeText(context, current.message, Toast.LENGTH_SHORT).show()
            }
            is VoiceInputState.PackMissing -> {
                val lang = VoiceLanguageManager.findByTag(current.languageTag)
                val isEnglish = lang.tag.startsWith("en", ignoreCase = true)
                if (isEnglish && languageManager.getNetworkState() == VoiceNetworkState.UNMETERED) {
                    if (languageManager.getStatus(lang.tag) !is VoiceLanguageStatus.Downloading) {
                        languageManager.startDownload(lang.tag, forceOnMetered = false)
                    }
                    Toast.makeText(
                        context,
                        "Preparing offline English voice…",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        "${lang.displayName} voice pack missing. Manage languages in Settings.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            is VoiceInputState.NoSpeechService -> {
                showNoSpeechServiceDialog = true
            }
            else -> {}
        }
    }

    val startRecognizing: () -> Unit = {
        manager.startListening { latestOnText(it) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startRecognizing()
        } else {
            showPermissionRationale = true
        }
    }

    // ── Permission Rationale Dialog ──────────────────────────────────────────
    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showPermissionRationale = false },
            icon = { Icon(Icons.Default.MicOff, contentDescription = null, tint = OpenFieldNavyText) },
            title = {
                Text(
                    text = "Microphone Access Required",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = OpenFieldNavyText
                )
            },
            text = {
                Text(
                    text = "OpenField needs microphone access to turn speech into text. Recognition runs on your phone by default.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenFieldSecondaryText
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPermissionRationale = false
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
                ) {
                    Text("Allow Microphone", color = Color.White)
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showPermissionRationale = false
                            try {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {}
                        }
                    ) {
                        Text("App Settings", color = OpenFieldSecondaryText)
                    }
                    TextButton(onClick = { showPermissionRationale = false }) {
                        Text("Cancel", color = OpenFieldSecondaryText)
                    }
                }
            }
        )
    }

    // ── No Speech Service Dialog ─────────────────────────────────────────────
    if (showNoSpeechServiceDialog) {
        AlertDialog(
            onDismissRequest = { showNoSpeechServiceDialog = false },
            icon = { Icon(Icons.Default.Settings, contentDescription = null, tint = OpenFieldNavyText) },
            title = {
                Text(
                    text = "Speech Service Not Found",
                    fontWeight = FontWeight.Bold,
                    color = OpenFieldNavyText
                )
            },
            text = {
                Text(
                    text = "Android did not provide a compatible speech recognition service. Check the installed speech service and offline language in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenFieldSecondaryText
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNoSpeechServiceDialog = false
                        languageManager.openSystemSpeechSettings()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
                ) {
                    Text("Open Settings", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoSpeechServiceDialog = false }) {
                    Text("Close", color = OpenFieldSecondaryText)
                }
            }
        )
    }

    return remember {
        VoiceInputHandle(
            inputState = inputState,
            toggle = {
                if (manager.state.value is VoiceInputState.Listening) {
                    manager.stopListening()
                } else if (manager.state.value is VoiceInputState.Starting || manager.state.value is VoiceInputState.Processing) {
                    manager.cancelListening()
                } else {
                    val hasPerm = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasPerm) {
                        startRecognizing()
                    } else {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            },
            stop = { manager.stopListening() },
            cancel = { manager.cancelListening() }
        )
    }
}
