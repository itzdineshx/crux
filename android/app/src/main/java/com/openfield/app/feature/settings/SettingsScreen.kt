package com.openfield.app.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.widget.Toast
import com.openfield.app.BuildConfig
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.ShortText
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.openfield.app.feature.voice.VoiceLanguageManager
import com.openfield.app.feature.voice.VoiceLanguageStatus
import com.openfield.app.feature.voice.VoiceNetworkState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.openfield.app.data.local.BackupManager
import androidx.compose.ui.unit.sp
import com.openfield.app.core.components.ScreenTopBar
import com.openfield.app.core.theme.CardShape
import com.openfield.app.feature.ai.memory.MemoryCategory
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldError
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldSuccess
import com.openfield.app.core.util.PerformanceTracker
import com.openfield.app.data.repository.OpenFieldRepository
import com.openfield.app.feature.ai.model.ModelInstallationState
import com.openfield.app.feature.ai.model.ModelManagementDialog
import com.openfield.app.feature.voice.SpeechSynthesisManager
import com.openfield.app.feature.voice.VoicePersona
import com.openfield.app.feature.voice.ui.VoicePersonaSelectorSheet
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToAbout: () -> Unit,
    modifier: Modifier = Modifier,
    repository: OpenFieldRepository = OpenFieldRepository.getInstance()
) {
    val context = LocalContext.current
    val settings by repository.settings.collectAsState()
    val packs by repository.knowledgePacks.collectAsState()
    val installedPacksCount = packs.count { it.isInstalled }
    val documents by repository.documents.collectAsState()
    val modelState by repository.modelRepository.installationState.collectAsState()
    val metrics by PerformanceTracker.metrics.collectAsState()

    LaunchedEffect(Unit) {
        repository.modelRepository.refreshState()
    }

    var showModelDialog by remember { mutableStateOf(false) }
    var isVerifyingModel by remember { mutableStateOf(false) }
    var showMemoryDialog by remember { mutableStateOf(false) }
    var showVoiceSettingsSheet by remember { mutableStateOf(false) }
    val speechManager = remember { SpeechSynthesisManager(context) }
    DisposableEffect(speechManager) {
        onDispose { speechManager.release() }
    }
    var showClearAllDataDialog by remember { mutableStateOf(false) }
    var editedMemory by remember(settings.userCustomMemory) { mutableStateOf(settings.userCustomMemory) }
    val structuredMemories by repository.localMemoryManager.memories.collectAsState()
    var showAddMemoryDialog by remember { mutableStateOf(false) }
    var newMemoryText by remember { mutableStateOf("") }
    var selectedMemoryCategory by remember { mutableStateOf(MemoryCategory.PREFERENCES) }
    var meteredConfirmLang by remember { mutableStateOf<String?>(null) }

    var showExportBackupDialog by remember { mutableStateOf(false) }
    var exportPassphrase by remember { mutableStateOf("") }
    var exportPassphraseConfirm by remember { mutableStateOf("") }
    var pendingExportPassphrase by remember { mutableStateOf<String?>(null) }
    var pendingEncryptedBackupJson by remember { mutableStateOf<String?>(null) }
    var restorePassphrase by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val passphrase = pendingExportPassphrase
        pendingExportPassphrase = null
        if (uri != null) {
            scope.launch {
                val result = repository.backupManager.exportBackup(context, uri, passphrase)
                result.onSuccess { count ->
                    val mode = if (!passphrase.isNullOrEmpty()) "encrypted" else "unencrypted"
                    Toast.makeText(context, "Backup exported ($count records, $mode)", Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    Toast.makeText(context, "Export failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val rawResult = repository.backupManager.readBackupText(context, uri)
                rawResult.onSuccess { rawText ->
                    if (BackupManager.isEncryptedBackup(rawText)) {
                        restorePassphrase = ""
                        pendingEncryptedBackupJson = rawText
                    } else {
                        val result = repository.backupManager.importBackup(rawText)
                        result.onSuccess { count ->
                            Toast.makeText(context, "Restored $count records from backup", Toast.LENGTH_LONG).show()
                        }.onFailure { err ->
                            Toast.makeText(context, "Restore failed: ${err.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }.onFailure { err ->
                    Toast.makeText(context, "Restore failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // Computed model info
    val modelDisplayName = when (val s = modelState) {
        is ModelInstallationState.Installed -> s.activeModel.displayName
        else -> "Gemma 4 E2B IT"
    }
    val modelStatusLabel = when (val s = modelState) {
        is ModelInstallationState.Installed -> "Ready"
        is ModelInstallationState.Downloading -> "${s.progressPercent}%"
        is ModelInstallationState.Verifying -> "Verifying"
        is ModelInstallationState.Error -> "Error"
        else -> "Not installed"
    }
    val isModelReady = modelState is ModelInstallationState.Installed

    val modelDownloadProgress = (modelState as? ModelInstallationState.Downloading)?.progressPercent

    val modelBytes = when (val s = modelState) {
        is ModelInstallationState.Installed -> s.activeFile.length()
        is ModelInstallationState.Downloading -> s.bytesDownloaded
        else -> 0L
    }
    val packsDocsBytes = remember(packs, documents) {
        packs.filter { it.isInstalled }.sumOf { StorageCalculator.parseFormattedSize(it.size) } +
            documents.sumOf { StorageCalculator.parseFormattedSize(it.size) }
    }
    var cacheRefreshKey by remember { mutableStateOf(0) }
    val cacheBytes by produceState(initialValue = 0L, key1 = cacheRefreshKey) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            }.getOrDefault(0L)
        }
    }
    val storageBreakdown = remember(modelBytes, packsDocsBytes, cacheBytes) {
        StorageCalculator.calculateBreakdown(modelBytes, packsDocsBytes, cacheBytes)
    }

    // Computed setting values for display
    val currentThemeValue = when {
        settings.themeMode.contains("Dark", ignoreCase = true) ||
        settings.themeMode.contains("AMOLED", ignoreCase = true) -> "Dark (AMOLED)"
        settings.themeMode.equals("Light", ignoreCase = true) -> "Light"
        else -> "System Default"
    }
    val currentThemeLabel = when (currentThemeValue) {
        "Dark (AMOLED)" -> "Dark"
        "System Default" -> "System"
        else -> currentThemeValue
    }
    val currentLevel = settings.preferredExplanationLevel.ifBlank { "Intermediate" }
    val currentLength = settings.preferredResponseLength.ifBlank { "Balanced" }

    var showThemePicker by remember { mutableStateOf(false) }
    var showLevelPicker by remember { mutableStateOf(false) }
    var showLengthPicker by remember { mutableStateOf(false) }

    val themeOptions = listOf(
        SettingsOption(Icons.Default.Lightbulb, "Light", "Clean white interface", "Light"),
        SettingsOption(Icons.Default.Bedtime, "Dark (AMOLED)", "Pure black, easy on the eyes", "Dark (AMOLED)"),
        SettingsOption(Icons.Default.Brightness6, "System Default", "Follows your phone's dark mode", "System Default")
    )
    val levelOptions = listOf(
        SettingsOption(Icons.Default.People, "Beginner", "Simple explanations, no jargon", "Beginner"),
        SettingsOption(Icons.Default.School, "Intermediate", "Balanced, with some technical terms", "Intermediate"),
        SettingsOption(Icons.Default.Psychology, "Advanced", "Deep, technical explanations", "Advanced")
    )
    val lengthOptions = listOf(
        SettingsOption(Icons.AutoMirrored.Filled.ShortText, "Concise", "Brief, direct answers", "Concise"),
        SettingsOption(Icons.AutoMirrored.Filled.FormatListBulleted, "Balanced", "Moderate depth and detail", "Balanced"),
        SettingsOption(Icons.AutoMirrored.Filled.Article, "Detailed", "Thorough, comprehensive answers", "Detailed")
    )

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = "Settings",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack
            )
        },
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(OpenFieldBackground)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // ── HERO STATUS CARD ───────────────────────────────────────────
            ModelHeroCard(
                modelDisplayName = modelDisplayName,
                modelStatusLabel = modelStatusLabel,
                isModelReady = isModelReady,
                installedPacksCount = installedPacksCount,
                documentCount = documents.size,
                storageBreakdown = storageBreakdown,
                modelDownloadProgress = modelDownloadProgress
            )

            Spacer(modifier = Modifier.height(16.dp))

            // ── AI MODEL ───────────────────────────────────────────────────
            SettingsSectionHeader("AI MODEL")
            SettingsCard {
                SettingsToggleRow(
                    icon = Icons.Default.WifiOff,
                    title = "Offline Mode",
                    subtitle = "Require on-device speech recognition. AI generation always runs locally.",
                    checked = settings.offlineMode,
                    onCheckedChange = { repository.updateOfflineMode(it) }
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Default.Memory,
                    title = "Active Model",
                    value = modelStatusLabel,
                    onClick = { showModelDialog = true }
                )
                SettingsDivider()
                val inferencePrefs = remember { context.getSharedPreferences("openfield_prefs", Context.MODE_PRIVATE) }
                var selectedBackend by remember {
                    mutableStateOf(
                        inferencePrefs.getString("inference_backend", "CPU") ?: "CPU"
                    )
                }
                var selectedThreads by remember {
                    mutableStateOf(
                        inferencePrefs.getInt(
                            "inference_cpu_threads",
                            com.openfield.app.feature.ai.engine.LiteRtLmEngine.DEFAULT_CPU_THREADS
                        )
                    )
                }
                var showBackendPicker by remember { mutableStateOf(false) }
                var showThreadsPicker by remember { mutableStateOf(false) }
                val availableCores = remember { Runtime.getRuntime().availableProcessors().coerceIn(2, 4) }

                SettingsValueRow(
                    icon = Icons.Default.Speed,
                    title = "Inference Backend",
                    value = if (selectedBackend == "GPU") "GPU (Exp.)" else "CPU",
                    onClick = { showBackendPicker = true }
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Default.Tune,
                    title = "CPU Threads",
                    value = "${selectedThreads.coerceIn(1, availableCores)}T",
                    onClick = { showThreadsPicker = true }
                )
                SettingsDivider()
                var thinkingModeEnabled by remember {
                    mutableStateOf(inferencePrefs.getBoolean("inference_thinking_mode", false))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val next = !thinkingModeEnabled
                            thinkingModeEnabled = next
                            inferencePrefs.edit().putBoolean("inference_thinking_mode", next).apply()
                            (repository.aiEngine as? com.openfield.app.feature.ai.engine.LiteRtLmEngine)
                                ?.setThinkingEnabled(next)
                            Toast.makeText(
                                context,
                                if (next) "Thinking mode ON (Gemma & Qwen3)" else "Thinking mode OFF — fast direct answers",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Psychology,
                        contentDescription = null,
                        tint = OpenFieldPrimaryBlue,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Thinking Mode (Gemma & Qwen3)",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = OpenFieldNavyText
                            )
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Off = fast direct answers (/no_think); On = step-by-step reasoning (slower)",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = OpenFieldSecondaryText,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = thinkingModeEnabled,
                        onCheckedChange = { next ->
                            thinkingModeEnabled = next
                            inferencePrefs.edit().putBoolean("inference_thinking_mode", next).apply()
                            (repository.aiEngine as? com.openfield.app.feature.ai.engine.LiteRtLmEngine)
                                ?.setThinkingEnabled(next)
                            Toast.makeText(
                                context,
                                if (next) "Thinking mode ON (Gemma & Qwen3)" else "Thinking mode OFF — fast direct answers",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = OpenFieldPrimaryBlue
                        )
                    )
                }

                if (showBackendPicker) {
                    AlertDialog(
                        onDismissRequest = { showBackendPicker = false },
                        title = { Text("Inference Backend") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "CPU is device-verified and recommended. GPU is experimental and falls back to CPU on Java-side initialization errors. Applies on next model load.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OpenFieldSecondaryText
                                )
                                listOf("CPU" to "CPU (Recommended)", "GPU" to "GPU (Experimental)").forEach { (key, label) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedBackend = key
                                                inferencePrefs.edit().putString("inference_backend", key).apply()
                                                val backend = if (key == "GPU") {
                                                    com.openfield.app.feature.ai.engine.AiBackend.GPU
                                                } else {
                                                    com.openfield.app.feature.ai.engine.AiBackend.CPU
                                                }
                                                (repository.aiEngine as? com.openfield.app.feature.ai.engine.LiteRtLmEngine)
                                                    ?.setRuntimePreferences(backend, selectedThreads)
                                                showBackendPicker = false
                                                Toast.makeText(
                                                    context,
                                                    "Backend set to $label. Reload model to apply.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(selected = selectedBackend == key, onClick = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(label, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            if (isModelReady) {
                                TextButton(onClick = {
                                    showBackendPicker = false
                                    val file = repository.modelRepository.getActiveModelFile()
                                    if (file != null) {
                                        val backend = if (selectedBackend == "GPU") {
                                            com.openfield.app.feature.ai.engine.AiBackend.GPU
                                        } else {
                                            com.openfield.app.feature.ai.engine.AiBackend.CPU
                                        }
                                        scope.launch {
                                            Toast.makeText(context, "Reloading model…", Toast.LENGTH_SHORT).show()
                                            repository.aiEngine.unload()
                                            val res = repository.aiEngine.initialize(file, backend)
                                            val msg = if (res.isSuccess) "Model reloaded on ${if (selectedBackend == "GPU") "GPU" else "CPU"}" else "Reload failed: ${res.exceptionOrNull()?.message}"
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }) { Text("Reload Model", color = OpenFieldPrimaryBlue) }
                            } else {
                                TextButton(onClick = { showBackendPicker = false }) { Text("Close") }
                            }
                        },
                        dismissButton = {
                            if (isModelReady) {
                                TextButton(onClick = { showBackendPicker = false }) { Text("Close") }
                            }
                        }
                    )
                }

                if (showThreadsPicker) {
                    val threadOptions = (2..availableCores).toList().ifEmpty { listOf(2) }
                    AlertDialog(
                        onDismissRequest = { showThreadsPicker = false },
                        title = { Text("CPU Threads") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "2 threads is optimal for most ARM64 big.LITTLE phones. Higher values may improve speed on newer multi-core chips or increase thermal throttling. Applies on next model load.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OpenFieldSecondaryText
                                )
                                threadOptions.forEach { threads ->
                                    val label = if (threads == 2) "2 threads (Recommended)" else "$threads threads"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedThreads = threads
                                                inferencePrefs.edit().putInt("inference_cpu_threads", threads).apply()
                                                val backend = if (selectedBackend == "GPU") {
                                                    com.openfield.app.feature.ai.engine.AiBackend.GPU
                                                } else {
                                                    com.openfield.app.feature.ai.engine.AiBackend.CPU
                                                }
                                                (repository.aiEngine as? com.openfield.app.feature.ai.engine.LiteRtLmEngine)
                                                    ?.setRuntimePreferences(backend, threads)
                                                showThreadsPicker = false
                                                Toast.makeText(
                                                    context,
                                                    "CPU threads set to $threads. Reload model to apply.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(selected = selectedThreads == threads, onClick = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(label, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            if (isModelReady) {
                                TextButton(onClick = {
                                    showThreadsPicker = false
                                    val file = repository.modelRepository.getActiveModelFile()
                                    if (file != null) {
                                        val backend = if (selectedBackend == "GPU") {
                                            com.openfield.app.feature.ai.engine.AiBackend.GPU
                                        } else {
                                            com.openfield.app.feature.ai.engine.AiBackend.CPU
                                        }
                                        scope.launch {
                                            Toast.makeText(context, "Reloading model (${selectedThreads}T)…", Toast.LENGTH_SHORT).show()
                                            repository.aiEngine.unload()
                                            val res = repository.aiEngine.initialize(file, backend)
                                            val msg = if (res.isSuccess) "Model reloaded (${selectedThreads}T)" else "Reload failed: ${res.exceptionOrNull()?.message}"
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }) { Text("Reload Model", color = OpenFieldPrimaryBlue) }
                            } else {
                                TextButton(onClick = { showThreadsPicker = false }) { Text("Close") }
                            }
                        },
                        dismissButton = {
                            if (isModelReady) {
                                TextButton(onClick = { showThreadsPicker = false }) { Text("Close") }
                            }
                        }
                    )
                }
                if (isModelReady) {
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Default.Security,
                        title = if (isVerifyingModel) "Verifying Model Integrity…" else "Verify Model Integrity",
                        subtitle = "Check SHA-256 checksum without clearing your data",
                        onClick = {
                            if (!isVerifyingModel) {
                                isVerifyingModel = true
                                Toast.makeText(context, "Verifying model checksum…", Toast.LENGTH_SHORT).show()
                                repository.modelRepository.verifyInstalledModel { result ->
                                    scope.launch(Dispatchers.Main) {
                                        isVerifyingModel = false
                                        result.onSuccess { matches ->
                                            val msg = if (matches) {
                                                "Model integrity verified (SHA-256 matches)"
                                            } else {
                                                "Checksum mismatch! Consider re-downloading the model."
                                            }
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }.onFailure { err ->
                                            Toast.makeText(context, "Verification failed: ${err.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        }
                    )
                }
                SettingsDivider()
                val ocrDataManager = remember(context) {
                    com.openfield.app.feature.document.ocr.OcrDataManager(context)
                }
                val ocrDataState by ocrDataManager.state.collectAsState()
                var showOcrDialog by remember { mutableStateOf(false) }
                val ocrStatusLabel = when (val s = ocrDataState) {
                    is com.openfield.app.feature.document.ocr.OcrDataState.Installed -> "Installed"
                    is com.openfield.app.feature.document.ocr.OcrDataState.Downloading -> "${s.progressPercent}%"
                    is com.openfield.app.feature.document.ocr.OcrDataState.Error -> "Error"
                    com.openfield.app.feature.document.ocr.OcrDataState.NotInstalled -> "Not installed"
                }
                SettingsValueRow(
                    icon = Icons.Default.Description,
                    title = "Offline OCR Data (English)",
                    value = ocrStatusLabel,
                    onClick = { showOcrDialog = true }
                )

                if (showOcrDialog) {
                    AlertDialog(
                        onDismissRequest = { showOcrDialog = false },
                        title = { Text("Offline OCR Data (Tesseract)") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Enables offline OCR for scanned PDFs and image text extraction using Tesseract4Android and tesseract-ocr/tessdata_fast (eng.traineddata).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OpenFieldSecondaryText
                                )
                                Text(
                                    "License: ${com.openfield.app.feature.document.ocr.OcrDataManager.LICENSE_SPDX} · Size: ${com.openfield.app.feature.document.ocr.OcrDataManager.FORMATTED_SIZE} · Verified by SHA-256.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OpenFieldNavyText
                                )
                                Text(
                                    "No documents or images are ever sent over the network.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OpenFieldSecondaryText
                                )
                                when (val s = ocrDataState) {
                                    is com.openfield.app.feature.document.ocr.OcrDataState.Downloading -> {
                                        LinearProgressIndicator(
                                            progress = { s.progressPercent / 100f },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text("Downloading… ${s.progressPercent}%", style = MaterialTheme.typography.labelSmall)
                                    }
                                    is com.openfield.app.feature.document.ocr.OcrDataState.Error -> {
                                        Text(s.message, style = MaterialTheme.typography.bodySmall, color = OpenFieldError)
                                    }
                                    is com.openfield.app.feature.document.ocr.OcrDataState.Installed -> {
                                        Text("Ready for offline OCR on this device.", style = MaterialTheme.typography.bodySmall, color = OpenFieldSuccess)
                                    }
                                    com.openfield.app.feature.document.ocr.OcrDataState.NotInstalled -> Unit
                                }
                            }
                        },
                        confirmButton = {
                            when (ocrDataState) {
                                is com.openfield.app.feature.document.ocr.OcrDataState.Downloading -> {
                                    TextButton(onClick = { ocrDataManager.cancelDownload() }) { Text("Cancel") }
                                }
                                is com.openfield.app.feature.document.ocr.OcrDataState.Installed -> {
                                    TextButton(onClick = {
                                        ocrDataManager.deleteData()
                                        Toast.makeText(context, "Offline OCR data removed", Toast.LENGTH_SHORT).show()
                                    }) { Text("Remove", color = OpenFieldError) }
                                }
                                else -> {
                                    TextButton(onClick = {
                                        scope.launch {
                                            val result = ocrDataManager.downloadEnglishData()
                                            result.onSuccess {
                                                Toast.makeText(context, "Offline OCR data installed", Toast.LENGTH_SHORT).show()
                                            }.onFailure { err ->
                                                Toast.makeText(context, "OCR download failed: ${err.message}", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }) { Text("Download (${com.openfield.app.feature.document.ocr.OcrDataManager.FORMATTED_SIZE})") }
                                }
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showOcrDialog = false }) { Text("Close") }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── APPEARANCE ─────────────────────────────────────────────────
            SettingsSectionHeader("APPEARANCE")
            SettingsCard {
                SettingsValueRow(
                    icon = Icons.Default.Lightbulb,
                    title = "Theme",
                    value = currentThemeLabel,
                    onClick = { showThemePicker = true }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── AI BEHAVIOR ────────────────────────────────────────────────
            SettingsSectionHeader("AI BEHAVIOR")
            SettingsCard {
                SettingsValueRow(
                    icon = Icons.Default.School,
                    title = "Explanation Level",
                    value = currentLevel,
                    onClick = { showLevelPicker = true }
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                    title = "Response Length",
                    value = currentLength,
                    onClick = { showLengthPicker = true }
                )
                SettingsDivider()
                SettingsActionRow(
                    icon = Icons.Default.Psychology,
                    title = "On-Device Memory",
                    subtitle = if (settings.userCustomMemory.isBlank()) "Add personal context for the model" else "Custom context active",
                    onClick = { editedMemory = settings.userCustomMemory; showMemoryDialog = true }
                )
                SettingsDivider()
                val currentPersona by speechManager.selectedPersona.collectAsState()
                SettingsActionRow(
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    title = "Voice Companion Persona",
                    subtitle = "${currentPersona.displayName} (${currentPersona.gender.name.lowercase().replaceFirstChar { it.uppercase() }})",
                    onClick = { showVoiceSettingsSheet = true }
                )
            }

            // ── SMART MEMORY (conditional) ─────────────────────────────────
            if (structuredMemories.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = OpenFieldPrimaryBlue.copy(alpha = 0.05f),
                    border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.18f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Smart Memory · ${structuredMemories.size} item${if (structuredMemories.size != 1) "s" else ""}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = OpenFieldPrimaryBlue,
                                    fontSize = 11.sp
                                )
                            )
                            TextButton(
                                onClick = { repository.localMemoryManager.clearAll() },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text("Clear all", style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFFD32F2F), fontSize = 10.sp))
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        structuredMemories.forEach { mem ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = OpenFieldPrimaryBlue.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = mem.category.displayName,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = OpenFieldPrimaryBlue,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = mem.content,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = OpenFieldNavyText,
                                        fontSize = 12.sp
                                    ),
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                IconButton(
                                    onClick = { repository.localMemoryManager.deleteMemory(mem.id) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove", tint = OpenFieldSecondaryText.copy(alpha = 0.5f), modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(
                onClick = { newMemoryText = ""; selectedMemoryCategory = MemoryCategory.PREFERENCES; showAddMemoryDialog = true },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text("Add memory", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldPrimaryBlue, fontWeight = FontWeight.SemiBold, fontSize = 11.sp))
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── VOICE LANGUAGES ────────────────────────────────────────────
            SettingsSectionHeader("VOICE LANGUAGES")
            SettingsCard {
                // Explanatory note
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    SettingsIconBadge(icon = Icons.AutoMirrored.Filled.VolumeUp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Multi-Language Voice Recognition",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Select one or more languages below. Installed packs always run 100% offline; other languages are optional offline downloads (when supported by Google).",
                            style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 11.sp, lineHeight = 16.sp)
                        )
                    }
                }

                SettingsDivider()

                val voiceLanguageManager = repository.voiceLanguageManager
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner, voiceLanguageManager) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            voiceLanguageManager.refreshAllLanguageStatuses()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }
                val selectedVoiceLang by voiceLanguageManager.selectedLanguage.collectAsState()
                val selectedVoiceTags by voiceLanguageManager.selectedLanguageTags.collectAsState()
                val onlineSpeechOptIn by voiceLanguageManager.allowOnlineFallback.collectAsState()
                val allowOnlineFallback = onlineSpeechOptIn && !settings.offlineMode
                val langStatuses by voiceLanguageManager.languageStatuses.collectAsState()
                var showMoreVoiceLanguages by remember { mutableStateOf(false) }

                // Online fallback toggle for languages without a downloaded offline pack (e.g., Tamil or pending English)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !settings.offlineMode) { voiceLanguageManager.setAllowOnlineFallback(!onlineSpeechOptIn) }
                        .padding(vertical = 10.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Online Fallback When Pack Missing",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (settings.offlineMode) {
                                "Offline Mode is ON — turn it off above to allow online voice recognition for languages without offline packs (e.g., Tamil)."
                            } else {
                                "Allow Android's speech provider to process microphone audio online when an offline pack is unavailable."
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = if (settings.offlineMode) Color(0xFFB45309) else OpenFieldSecondaryText,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = allowOnlineFallback,
                        enabled = !settings.offlineMode,
                        onCheckedChange = { voiceLanguageManager.setAllowOnlineFallback(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = OpenFieldPrimaryBlue
                        )
                    )
                }

                SettingsDivider()

                val visibleLanguages = remember(showMoreVoiceLanguages) {
                    if (showMoreVoiceLanguages) VoiceLanguageManager.LANGUAGES
                    else VoiceLanguageManager.LANGUAGES.filter { it.isPrimary || selectedVoiceTags.contains(it.tag) }
                }
                val hiddenCount = VoiceLanguageManager.LANGUAGES.size - VoiceLanguageManager.LANGUAGES.count { it.isPrimary }

                visibleLanguages.forEachIndexed { index, lang ->
                    if (index > 0) SettingsDivider()
                    val isChecked = selectedVoiceTags.contains(lang.tag)
                    val isActive = selectedVoiceLang.tag == lang.tag
                    val status = langStatuses[lang.tag] ?: VoiceLanguageStatus.Unknown
                    val isUsable = (status is VoiceLanguageStatus.Installed) || allowOnlineFallback

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isChecked) {
                                    if (selectedVoiceTags.size > 1 && !isActive) {
                                        voiceLanguageManager.setActiveLanguage(lang.tag)
                                        Toast.makeText(context, "${lang.displayName} set as active voice language", Toast.LENGTH_SHORT).show()
                                    } else {
                                        if (!voiceLanguageManager.toggleLanguageSelection(lang.tag)) {
                                            Toast.makeText(context, "Keep at least one voice language selected", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } else {
                                    if (!voiceLanguageManager.toggleLanguageSelection(lang.tag)) {
                                        val msg = when {
                                            status is VoiceLanguageStatus.Unsupported && settings.offlineMode ->
                                                "No offline pack for ${lang.displayName}. Turn off Offline Mode & enable Online Fallback to use it."
                                            status is VoiceLanguageStatus.Unsupported ->
                                                "No offline pack for ${lang.displayName}. Enable Online Fallback above to use it."
                                            else -> "Download pack first or enable Online Fallback"
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                            .padding(vertical = 10.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = {
                                if (!voiceLanguageManager.toggleLanguageSelection(lang.tag)) {
                                    val msg = when {
                                        isChecked -> "Keep at least one voice language selected"
                                        status is VoiceLanguageStatus.Unsupported && settings.offlineMode ->
                                            "No offline pack for ${lang.displayName}. Turn off Offline Mode & enable Online Fallback to use it."
                                        status is VoiceLanguageStatus.Unsupported ->
                                            "No offline pack for ${lang.displayName}. Enable Online Fallback above to use it."
                                        else -> "Download pack first or enable Online Fallback"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                            enabled = isUsable || isChecked,
                            colors = CheckboxDefaults.colors(
                                checkedColor = OpenFieldPrimaryBlue,
                                uncheckedColor = OpenFieldSecondaryText.copy(alpha = 0.5f)
                            )
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = lang.displayName,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                                )
                                if (isActive && selectedVoiceTags.size > 1) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = Color(0xFF16A34A).copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            text = "Active",
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16A34A))
                                        )
                                    }
                                } else if (lang.isDefault) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = OpenFieldPrimaryBlue.copy(alpha = 0.1f)
                                    ) {
                                        Text(
                                            text = "Default",
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold, color = OpenFieldPrimaryBlue)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            when (status) {
                                is VoiceLanguageStatus.Installed -> {
                                    Text(
                                        text = "Installed · Ready for offline use",
                                        style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF16A34A), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                    )
                                }
                                is VoiceLanguageStatus.Downloading -> {
                                    val prog = status.progress
                                    val text = when {
                                        status.isWaitingForWifi && allowOnlineFallback -> "Online ready · Offline pack waiting for Wi-Fi"
                                        status.isWaitingForWifi -> "Waiting for Wi-Fi · Tap Download to retry"
                                        prog != null && prog > 0f -> "Downloading: ${(prog * 100).toInt()}%"
                                        else -> "Downloading offline pack…"
                                    }
                                    Text(
                                        text = text,
                                        style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldPrimaryBlue, fontSize = 11.sp)
                                    )
                                }
                                is VoiceLanguageStatus.NotInstalled -> {
                                    val msg = if (allowOnlineFallback) "Online ready · Optional offline pack (~15-40 MB)"
                                    else "Optional offline pack (~15-40 MB)"
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 11.sp)
                                    )
                                }
                                is VoiceLanguageStatus.Unsupported -> {
                                    val msg = when {
                                        allowOnlineFallback -> "Online ready · Google has no offline pack for this language"
                                        settings.offlineMode -> "No Google offline pack · Turn off Offline Mode & enable Online Fallback"
                                        else -> "No Google offline pack · Enable Online Fallback above to use"
                                    }
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 11.sp)
                                    )
                                }
                                is VoiceLanguageStatus.Unknown -> {
                                    Text(
                                        text = if (allowOnlineFallback) "Online ready" else "Checking offline support…",
                                        style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 11.sp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        when (status) {
                            is VoiceLanguageStatus.Installed -> {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Installed",
                                    tint = Color(0xFF16A34A),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            is VoiceLanguageStatus.Downloading -> {
                                if (status.isWaitingForWifi) {
                                    TextButton(
                                        onClick = {
                                            val net = voiceLanguageManager.getNetworkState()
                                            if (net == VoiceNetworkState.METERED) {
                                                meteredConfirmLang = lang.tag
                                            } else if (net == VoiceNetworkState.DISCONNECTED) {
                                                Toast.makeText(context, "Connect to Wi-Fi to download speech pack", Toast.LENGTH_SHORT).show()
                                            } else {
                                                voiceLanguageManager.startDownload(lang.tag, forceOnMetered = false)
                                            }
                                        },
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("Download", color = OpenFieldPrimaryBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                } else {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = OpenFieldPrimaryBlue
                                    )
                                }
                            }
                            is VoiceLanguageStatus.NotInstalled -> {
                                TextButton(
                                    onClick = {
                                        val net = voiceLanguageManager.getNetworkState()
                                        if (net == VoiceNetworkState.METERED) {
                                            meteredConfirmLang = lang.tag
                                        } else if (net == VoiceNetworkState.DISCONNECTED) {
                                            Toast.makeText(context, "Connect to Wi-Fi to download speech pack", Toast.LENGTH_SHORT).show()
                                        } else {
                                            voiceLanguageManager.startDownload(lang.tag, forceOnMetered = false)
                                        }
                                    },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("Download", color = OpenFieldPrimaryBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            is VoiceLanguageStatus.Unknown -> {
                                TextButton(
                                    onClick = { voiceLanguageManager.refreshAllLanguageStatuses() },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("Check", color = OpenFieldPrimaryBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            is VoiceLanguageStatus.Unsupported -> {
                                TextButton(
                                    onClick = {
                                        val opened = voiceLanguageManager.openSystemSpeechSettings()
                                        if (!opened) {
                                            Toast.makeText(context, "Open Android Settings > Languages > On-device speech recognition", Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("Google Settings", color = OpenFieldPrimaryBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                if (hiddenCount > 0) {
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showMoreVoiceLanguages = !showMoreVoiceLanguages }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showMoreVoiceLanguages) "Show fewer languages" else "More languages ($hiddenCount)",
                            style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldPrimaryBlue, fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = if (showMoreVoiceLanguages) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = OpenFieldPrimaryBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                SettingsDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            voiceLanguageManager.refreshAllLanguageStatuses()
                            Toast.makeText(context, "Checking speech pack statuses…", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Check again", color = OpenFieldPrimaryBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    TextButton(
                        onClick = {
                            val opened = voiceLanguageManager.openSystemSpeechSettings()
                            if (!opened) {
                                Toast.makeText(context, "Could not open speech settings", Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = OpenFieldSecondaryText, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Manage in Google settings", color = OpenFieldSecondaryText, fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── STORAGE ────────────────────────────────────────────────────
            SettingsSectionHeader("STORAGE")
            SettingsCard {
                // Local data info row (non-tappable)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    SettingsIconBadge(icon = Icons.Default.Storage)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Local Data", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText))
                        Text("$installedPacksCount packs · ${documents.size} docs", style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 11.sp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))) {
                            if (storageBreakdown.totalBytes > 0L) {
                                if (storageBreakdown.modelWeight > 0.001f) {
                                    Box(modifier = Modifier.weight(storageBreakdown.modelWeight).height(5.dp).background(OpenFieldPrimaryBlue))
                                }
                                if (storageBreakdown.packsDocsWeight > 0.001f) {
                                    Box(modifier = Modifier.weight(storageBreakdown.packsDocsWeight).height(5.dp).background(Color(0xFF0D9488)))
                                }
                                if (storageBreakdown.cacheWeight > 0.001f) {
                                    Box(modifier = Modifier.weight(storageBreakdown.cacheWeight).height(5.dp).background(Color(0xFF94A3B8)))
                                }
                            } else {
                                Box(modifier = Modifier.fillMaxWidth().height(5.dp).background(Color(0xFFE2E8F0)))
                            }
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val modelLabel = if (isModelReady) "Model ${storageBreakdown.formattedModelSize}" else "Model: Not installed"
                            val packsLabel = "Packs & Docs (${storageBreakdown.formattedPacksDocsSize})"
                            val cacheLabel = "Cache (${storageBreakdown.formattedCacheSize})"

                            listOf(
                                OpenFieldPrimaryBlue to modelLabel,
                                Color(0xFF0D9488) to packsLabel,
                                Color(0xFF94A3B8) to cacheLabel
                            ).forEach { (clr, lbl) ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(clr))
                                    Text(lbl, maxLines = 1, style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText, fontSize = 10.sp))
                                }
                            }
                        }
                    }
                }
                SettingsDivider()
                SettingsActionRow(icon = Icons.Default.CleaningServices, title = "Clear Cache", subtitle = "Free temporary files", onClick = { repository.clearAppCache(context); cacheRefreshKey++; Toast.makeText(context, "Cache cleared", Toast.LENGTH_SHORT).show() })
                SettingsDivider()
                SettingsActionRow(icon = Icons.Default.Download, title = "Export Backup", subtitle = "Save chats, drafts, saved answers, tasks, collections & settings (optional AES-256 encryption; excludes docs & packs)", onClick = { exportPassphrase = ""; exportPassphraseConfirm = ""; showExportBackupDialog = true })
                SettingsDivider()
                SettingsActionRow(icon = Icons.Default.Upload, title = "Restore Backup", subtitle = "Restore from an encrypted or plain JSON backup (v1/v2)", onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/*")) })
                SettingsDivider()
                SettingsActionRow(icon = Icons.Default.DeleteForever, title = "Clear All Data", subtitle = "Reset chats, docs, and local indexes", tint = Color(0xFFD32F2F), onClick = { showClearAllDataDialog = true })
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── INFO & PRIVACY ─────────────────────────────────────────────
            SettingsSectionHeader("INFO & PRIVACY")
            SettingsCard {
                SettingsActionRow(icon = Icons.Default.Info, title = "About CRUX", subtitle = "v${BuildConfig.VERSION_NAME} · Apache 2.0", onClick = onNavigateToAbout)
                SettingsDivider()
                val lockPrefs = remember { context.getSharedPreferences("openfield_prefs", Context.MODE_PRIVATE) }
                var biometricLockEnabled by remember {
                    mutableStateOf(lockPrefs.getBoolean("biometric_lock_enabled", false))
                }
                SettingsToggleRow(
                    icon = Icons.Default.Lock,
                    title = "Biometric App Lock",
                    subtitle = "Require fingerprint, face, or device PIN on launch",
                    checked = biometricLockEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                BiometricManager.Authenticators.DEVICE_CREDENTIAL
                            val canAuth = BiometricManager.from(context).canAuthenticate(authenticators)
                            if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
                                biometricLockEnabled = true
                                lockPrefs.edit().putBoolean("biometric_lock_enabled", true).apply()
                            } else {
                                Toast.makeText(
                                    context,
                                    "Set up a device screen lock or biometric first.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        } else {
                            biometricLockEnabled = false
                            lockPrefs.edit().putBoolean("biometric_lock_enabled", false).apply()
                        }
                    }
                )
                SettingsDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(icon = Icons.Default.Security)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("Zero Telemetry", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText))
                        Text("Prompts, images & docs stay on this device", style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 11.sp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── DIAGNOSTICS ────────────────────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth(), shape = CardShape, colors = CardDefaults.cardColors(containerColor = OpenFieldSecondaryBackground), border = BorderStroke(0.5.dp, OpenFieldCardBorder)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(imageVector = Icons.Default.Speed, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Inference Diagnostics", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.5.sp, color = OpenFieldNavyText))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(if (metrics.lastTokensPerSec > 0.0) OpenFieldSuccess else Color(0xFF94A3B8)))
                            Text(if (metrics.lastTokensPerSec > 0.0) metrics.activeBackend else "Idle", style = MaterialTheme.typography.labelSmall.copy(color = if (metrics.lastTokensPerSec > 0.0) OpenFieldSuccess else OpenFieldSecondaryText, fontWeight = FontWeight.Bold, fontSize = 9.5.sp))
                        }
                    }
                    Spacer(modifier = Modifier.height(7.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("TTFT", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText, fontSize = 9.5.sp))
                            Text(if (metrics.lastTimeToFirstTokenMs > 0) "${metrics.lastTimeToFirstTokenMs} ms" else "—", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, color = OpenFieldNavyText))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Speed", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText, fontSize = 9.5.sp))
                            Text(if (metrics.lastTokensPerSec > 0.0) "${metrics.lastTokensPerSec} tok/s" else "—", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, color = OpenFieldNavyText))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Load", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText, fontSize = 9.5.sp))
                            Text(if (metrics.coldInitTimeMs > 0) "${metrics.coldInitTimeMs} ms" else "—", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, color = OpenFieldNavyText))
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Heap", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText, fontSize = 9.5.sp))
                            Text("${metrics.currentMemoryUsedMb} MB", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, color = OpenFieldNavyText))
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    TextButton(
                        onClick = {
                            val summary = buildString {
                                appendLine("CRUX Diagnostics (no chats, docs, or personal data included)")
                                appendLine("App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                                appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                                appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
                                appendLine("Model State: ${modelState::class.simpleName}")
                                appendLine("Active Backend: ${metrics.activeBackend}")
                                appendLine("Cold Load: ${metrics.coldInitTimeMs} ms")
                                appendLine("Last TTFT: ${metrics.lastTimeToFirstTokenMs} ms")
                                appendLine("Last Speed: ${metrics.lastTokensPerSec} tok/s")
                                appendLine("Process RAM: ${metrics.currentMemoryUsedMb} MB")
                            }
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("CRUX Diagnostics", summary))
                            Toast.makeText(context, "Diagnostic summary copied (no personal data)", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Copy Diagnostic Summary", fontSize = 11.sp, color = OpenFieldPrimaryBlue)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        // =====================================================================
        // DIALOGS
        // =====================================================================
        val meteredTag = meteredConfirmLang
        if (meteredTag != null) {
            val lang = VoiceLanguageManager.findByTag(meteredTag)
            AlertDialog(
                onDismissRequest = { meteredConfirmLang = null },
                title = { Text("Download over mobile data?", fontWeight = FontWeight.Bold, color = OpenFieldNavyText) },
                text = {
                    Text(
                        "Mobile data is active. The offline speech pack for ${lang.displayName} is ~15-40 MB. Connect to Wi-Fi to save mobile data, or download now.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenFieldSecondaryText
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            meteredConfirmLang = null
                            repository.voiceLanguageManager.startDownload(meteredTag, forceOnMetered = true)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
                    ) {
                        Text("Download Now", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { meteredConfirmLang = null }) {
                        Text("Cancel", color = OpenFieldSecondaryText)
                    }
                }
            )
        }
        if (showExportBackupDialog) {
            val passphraseValid = exportPassphrase.length >= BackupManager.MIN_PASSPHRASE_LENGTH &&
                exportPassphrase == exportPassphraseConfirm
            AlertDialog(
                onDismissRequest = { showExportBackupDialog = false },
                containerColor = OpenFieldBackground,
                title = { Text("Export Backup", fontWeight = FontWeight.Bold, color = OpenFieldNavyText) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Protect your backup with a passphrase (AES-256-GCM), or export plain JSON. Keep your passphrase safe — it cannot be recovered.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OpenFieldSecondaryText
                        )
                        OutlinedTextField(
                            value = exportPassphrase,
                            onValueChange = { exportPassphrase = it },
                            label = { Text("Passphrase (min ${BackupManager.MIN_PASSPHRASE_LENGTH} chars)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = exportPassphraseConfirm,
                            onValueChange = { exportPassphraseConfirm = it },
                            label = { Text("Confirm passphrase") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (exportPassphrase.isNotEmpty() && exportPassphrase != exportPassphraseConfirm) {
                            Text("Passphrases do not match.", color = Color(0xFFD32F2F), fontSize = 11.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = passphraseValid,
                        onClick = {
                            showExportBackupDialog = false
                            pendingExportPassphrase = exportPassphrase
                            val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                            exportBackupLauncher.launch("crux_backup_enc_$ts.json")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
                    ) {
                        Text("Export Encrypted", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showExportBackupDialog = false
                            pendingExportPassphrase = null
                            val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                            exportBackupLauncher.launch("crux_backup_$ts.json")
                        }
                    ) {
                        Text("Plain JSON", color = OpenFieldSecondaryText)
                    }
                }
            )
        }
        val encryptedRaw = pendingEncryptedBackupJson
        if (encryptedRaw != null) {
            AlertDialog(
                onDismissRequest = { pendingEncryptedBackupJson = null; restorePassphrase = "" },
                containerColor = OpenFieldBackground,
                title = { Text("Encrypted Backup", fontWeight = FontWeight.Bold, color = OpenFieldNavyText) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Enter the passphrase used when exporting this backup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OpenFieldSecondaryText
                        )
                        OutlinedTextField(
                            value = restorePassphrase,
                            onValueChange = { restorePassphrase = it },
                            label = { Text("Passphrase") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = restorePassphrase.isNotEmpty(),
                        onClick = {
                            val pass = restorePassphrase
                            pendingEncryptedBackupJson = null
                            restorePassphrase = ""
                            scope.launch {
                                val result = repository.backupManager.importBackup(encryptedRaw, pass)
                                result.onSuccess { count ->
                                    Toast.makeText(context, "Restored $count records from encrypted backup", Toast.LENGTH_LONG).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, "Restore failed: ${err.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
                    ) {
                        Text("Decrypt & Restore", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingEncryptedBackupJson = null; restorePassphrase = "" }) {
                        Text("Cancel", color = OpenFieldSecondaryText)
                    }
                }
            )
        }
        if (showVoiceSettingsSheet) {
            VoicePersonaSelectorSheet(
                speechSynthesisManager = speechManager,
                onDismiss = { showVoiceSettingsSheet = false }
            )
        }

        if (showModelDialog) {
            ModelManagementDialog(
                modelRepository = repository.modelRepository,
                onDismissRequest = { showModelDialog = false }
            )
        }

        if (showMemoryDialog) {
            AlertDialog(
                onDismissRequest = { showMemoryDialog = false },
                title = {
                    Text(
                        text = "On-Device Memory & Preferences",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = OpenFieldNavyText
                        )
                    )
                },
                text = {
                    Column {
                        Text(
                            text = "CRUX operates offline with zero cloud telemetry. You can teach the model facts about your work or field context, or wipe remembered facts anytime.",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = OpenFieldSecondaryText,
                                fontSize = 12.sp
                            )
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = editedMemory,
                            onValueChange = { editedMemory = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            placeholder = {
                                Text(
                                    text = "e.g. 'I work in solar electrical systems', 'Always provide safety cautions first'...",
                                    fontSize = 12.sp
                                )
                            }
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        repository.updateUserCustomMemory(editedMemory)
                        showMemoryDialog = false
                        Toast.makeText(context, "Memory updated", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("Save", color = OpenFieldPrimaryBlue, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        repository.clearUserCustomMemory()
                        editedMemory = ""
                        showMemoryDialog = false
                        Toast.makeText(context, "Memory cleared", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("Clear All", color = Color(0xFFD32F2F))
                    }
                },
                shape = RoundedCornerShape(16.dp),
                containerColor = OpenFieldBackground
            )
        }

        if (showAddMemoryDialog) {
            AlertDialog(
                onDismissRequest = { showAddMemoryDialog = false },
                title = { Text("Add Memory", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = OpenFieldNavyText)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Choose a category:", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText, fontWeight = FontWeight.SemiBold))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MemoryCategory.entries.forEach { cat ->
                                val isSelected = selectedMemoryCategory == cat
                                Surface(
                                    onClick = { selectedMemoryCategory = cat },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSelected) OpenFieldPrimaryBlue else OpenFieldSecondaryBackground,
                                    border = BorderStroke(1.dp, if (isSelected) OpenFieldPrimaryBlue else OpenFieldCardBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = cat.displayName.substringBefore(" "),
                                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = if (isSelected) Color.White else OpenFieldNavyText,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 10.sp
                                        ),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = newMemoryText,
                            onValueChange = { newMemoryText = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(selectedMemoryCategory.description, fontSize = 11.sp) },
                            minLines = 2,
                            maxLines = 4
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (newMemoryText.isNotBlank()) {
                                repository.localMemoryManager.addMemory(selectedMemoryCategory, newMemoryText)
                                showAddMemoryDialog = false
                                Toast.makeText(context, "Memory saved", Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = newMemoryText.isNotBlank()
                    ) { Text("Save", color = OpenFieldPrimaryBlue, fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(onClick = { showAddMemoryDialog = false }) { Text("Cancel") }
                },
                shape = RoundedCornerShape(16.dp),
                containerColor = OpenFieldBackground
            )
        }

        if (showClearAllDataDialog) {
            AlertDialog(
                onDismissRequest = { showClearAllDataDialog = false },
                title = {
                    Text(
                        text = "Clear All CRUX Data?",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFD32F2F)
                    )
                },
                text = {
                    Text(
                        text = "This will permanently delete all local conversations, imported documents, extracted search indexes, saved answers, and custom memories.\n\nYour installed Gemma 4 AI model (~2.58 GB) will remain preserved in storage so you do not need to download it again.",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = OpenFieldNavyText
                        )
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            scope.launch {
                                try {
                                    repository.clearAllUserData()
                                    showClearAllDataDialog = false
                                    Toast.makeText(context, "CRUX user data has been reset", Toast.LENGTH_LONG).show()
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Reset could not be completed. Please try again.", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    ) {
                        Text("Reset Everything", color = Color(0xFFD32F2F), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearAllDataDialog = false }) {
                        Text("Cancel", color = OpenFieldSecondaryText)
                    }
                },
                shape = RoundedCornerShape(16.dp),
                containerColor = OpenFieldBackground
            )
        }

        // ── Option picker bottom sheets ───────────────────────────────────
        if (showThemePicker) {
            SettingsOptionSheet(
                title = "Choose Theme",
                options = themeOptions,
                currentValue = currentThemeValue,
                onDismiss = { showThemePicker = false },
                onSelect = { repository.updateThemeMode(it) }
            )
        }
        if (showLevelPicker) {
            SettingsOptionSheet(
                title = "Explanation Level",
                options = levelOptions,
                currentValue = currentLevel,
                onDismiss = { showLevelPicker = false },
                onSelect = { repository.updatePreferredExplanationLevel(it) }
            )
        }
        if (showLengthPicker) {
            SettingsOptionSheet(
                title = "Response Length",
                options = lengthOptions,
                currentValue = currentLength,
                onDismiss = { showLengthPicker = false },
                onSelect = { repository.updatePreferredResponseLength(it) }
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Hero Card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun ModelHeroCard(
    modelDisplayName: String,
    modelStatusLabel: String,
    isModelReady: Boolean,
    installedPacksCount: Int,
    documentCount: Int,
    storageBreakdown: StorageBreakdown,
    modelDownloadProgress: Int? = null
) {
    val isDark = com.openfield.app.core.theme.LocalCruxPalette.current.isDark
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) Color(0xFF1E293B) else OpenFieldPrimaryBlue,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Memory, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "CRUX AI Engine",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Text(
                        modelDisplayName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    )
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isModelReady) Color(0xFF22C55E).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.15f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .background(
                                    if (isModelReady) Color(0xFF22C55E) else Color(0xFFFBBF24),
                                    CircleShape
                                )
                        )
                        Text(
                            modelStatusLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (isModelReady) Color(0xFF22C55E) else Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (modelDownloadProgress != null && modelDownloadProgress in 0..99) {
                val fraction = (modelDownloadProgress / 100f).coerceIn(0.01f, 1f)
                Row(modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))) {
                    Box(modifier = Modifier.weight(fraction).height(5.dp).background(Color.White.copy(alpha = 0.90f)))
                    if (fraction < 1f) {
                        Box(modifier = Modifier.weight(1f - fraction).height(5.dp).background(Color.White.copy(alpha = 0.20f)))
                    }
                }
            } else if (storageBreakdown.totalBytes > 0L) {
                Row(modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))) {
                    if (storageBreakdown.modelWeight > 0.001f) {
                        Box(modifier = Modifier.weight(storageBreakdown.modelWeight).height(5.dp).background(Color.White.copy(alpha = 0.90f)))
                    }
                    if (storageBreakdown.packsDocsWeight > 0.001f) {
                        Box(modifier = Modifier.weight(storageBreakdown.packsDocsWeight).height(5.dp).background(Color.White.copy(alpha = 0.50f)))
                    }
                    if (storageBreakdown.cacheWeight > 0.001f) {
                        Box(modifier = Modifier.weight(storageBreakdown.cacheWeight).height(5.dp).background(Color.White.copy(alpha = 0.25f)))
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.15f))
                )
            }
            Spacer(modifier = Modifier.height(7.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (modelDownloadProgress != null && modelDownloadProgress in 0..99) "Downloading $modelDownloadProgress%"
                    else if (isModelReady) "Model ${storageBreakdown.formattedModelSize}"
                    else "Model: ${storageBreakdown.formattedModelSize}",
                    style = MaterialTheme.typography.labelSmall.copy(color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp)
                )
                Text(
                    if (installedPacksCount + documentCount > 0) "$installedPacksCount packs · $documentCount docs" else "No local data yet",
                    style = MaterialTheme.typography.labelSmall.copy(color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp)
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Row helpers
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            SettingsIconBadge(icon = icon)
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText))
                Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 11.sp))
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = OpenFieldPrimaryBlue)
        )
    }
}

@Composable
private fun SettingsValueRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            SettingsIconBadge(icon = icon)
            Spacer(modifier = Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = OpenFieldPrimaryBlueLight
            ) {
                Text(
                    value,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = OpenFieldPrimaryBlue,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    )
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.ArrowForwardIos,
                contentDescription = null,
                tint = OpenFieldSecondaryText.copy(alpha = 0.4f),
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Existing helpers (unchanged)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = OpenFieldBackground),
        border = BorderStroke(0.5.dp, OpenFieldCardBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp), content = content)
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(color = OpenFieldCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tint: Color? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            if (tint != null) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(tint.copy(alpha = 0.12f), RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                SettingsIconBadge(icon = icon)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = tint ?: OpenFieldNavyText,
                        fontSize = 13.sp
                    )
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = OpenFieldSecondaryText,
                        fontSize = 11.sp
                    )
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
            contentDescription = null,
            tint = (tint ?: OpenFieldSecondaryText).copy(alpha = 0.45f),
            modifier = Modifier.size(12.dp)
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.bodySmall.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 11.5.sp,
            color = OpenFieldSecondaryText
        ),
        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsIconBadge(icon: ImageVector) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = OpenFieldPrimaryBlueLight,
        modifier = Modifier.size(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = OpenFieldPrimaryBlue,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Option picker bottom sheet
// ─────────────────────────────────────────────────────────────────────────────

private data class SettingsOption(
    val icon: ImageVector,
    val label: String,
    val description: String,
    val value: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsOptionSheet(
    title: String,
    options: List<SettingsOption>,
    currentValue: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = OpenFieldBackground,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = OpenFieldNavyText,
                    fontSize = 17.sp
                ),
                modifier = Modifier.padding(bottom = 12.dp)
            )
            HorizontalDivider(
                color = OpenFieldCardBorder.copy(alpha = 0.5f),
                modifier = Modifier.padding(bottom = 8.dp)
            )
            options.forEach { option ->
                val isSelected = option.value.equals(currentValue, ignoreCase = true)
                Surface(
                    onClick = {
                        onSelect(option.value)
                        scope.launch {
                            sheetState.hide()
                            onDismiss()
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) OpenFieldPrimaryBlueLight else Color.Transparent,
                    border = if (isSelected)
                        BorderStroke(1.5.dp, OpenFieldPrimaryBlue.copy(alpha = 0.5f))
                    else
                        BorderStroke(0.5.dp, OpenFieldCardBorder.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(
                                    if (isSelected) OpenFieldPrimaryBlue.copy(alpha = 0.12f)
                                    else OpenFieldSecondaryBackground,
                                    RoundedCornerShape(10.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = option.icon,
                                contentDescription = null,
                                tint = if (isSelected) OpenFieldPrimaryBlue else OpenFieldSecondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) OpenFieldPrimaryBlue else OpenFieldNavyText
                                )
                            )
                            if (option.description.isNotBlank()) {
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = OpenFieldSecondaryText,
                                        fontSize = 11.5.sp
                                    )
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Selected",
                                tint = OpenFieldPrimaryBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Spacer(modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}
