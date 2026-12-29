package com.openfield.app.feature.plugins

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.openfield.app.core.theme.CardShape
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldSuccess
import com.openfield.app.core.theme.OpenFieldSuccessBg
import com.openfield.app.data.repository.OpenFieldRepository
import com.openfield.app.feature.ai.model.ModelCatalog
import com.openfield.app.feature.ai.model.ModelInstallationState
import kotlinx.coroutines.launch

@Composable
fun PluginsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    repository: OpenFieldRepository = OpenFieldRepository.getInstance()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pluginManager = repository.appPluginManager
    val plugins by pluginManager.plugins.collectAsState()
    val pendingAction by pluginManager.pendingAction.collectAsState()
    val modelState by repository.modelRepository.installationState.collectAsState()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                pluginManager.refreshPlugins()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val fgModel = ModelCatalog.FUNCTION_GEMMA_270M
    val isFgInstalled = repository.modelRepository.isModelInstalled(fgModel)
    val activeModel = (modelState as? ModelInstallationState.Installed)?.activeModel
    val isFgActive = activeModel?.id == fgModel.id
    val downloadingModel = (modelState as? ModelInstallationState.Downloading)?.model

    Scaffold(
        containerColor = OpenFieldBackground,
        topBar = {
            Surface(color = OpenFieldBackground, shadowElevation = 1.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = OpenFieldNavyText
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App Plugins & Automation",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = OpenFieldNavyText
                            )
                        )
                        Text(
                            text = "Connect local Android apps for Chat & Tasks",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = OpenFieldSecondaryText,
                                fontSize = 11.5.sp
                            )
                        )
                    }
                }
            }
        },
        modifier = modifier.fillMaxSize().navigationBarsPadding()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                // FunctionGemma 270M Tool-Calling Engine Card
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = OpenFieldPrimaryBlueLight),
                    border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Memory,
                                contentDescription = null,
                                tint = OpenFieldPrimaryBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Tool-Calling Engine: ${activeModel?.shortName ?: "None"}",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = OpenFieldNavyText
                                )
                            )
                        }
                        Text(
                            text = when {
                                isFgActive -> "FunctionGemma 270M is active with native LiteRT-LM tool calling. Ask in Chat or run from Tasks."
                                isFgInstalled -> "FunctionGemma 270M is installed. Activate it for dedicated on-device tool calling, or use your current model with CRUX's intent bridge."
                                else -> "Download FunctionGemma 270M (276 MB) for dedicated on-device tool calling, or use plugins right away with CRUX's intent bridge."
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = OpenFieldSecondaryText,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        )
                        if (!isFgActive) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isFgInstalled) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                repository.aiEngine.unload()
                                                repository.modelRepository.selectModel(fgModel)
                                                repository.modelRepository.getActiveModelFile()?.let { file ->
                                                    repository.aiEngine.initialize(file)
                                                }
                                                Toast.makeText(context, "Switched to FunctionGemma 270M", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text("Activate FunctionGemma", fontSize = 12.sp)
                                    }
                                } else {
                                    val isDownloadingFg = downloadingModel?.id == fgModel.id
                                    Button(
                                        onClick = {
                                            if (!isDownloadingFg) {
                                                repository.modelRepository.startDownload(fgModel)
                                                Toast.makeText(context, "Downloading FunctionGemma 270M (276 MB)…", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        enabled = !isDownloadingFg,
                                        colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            if (isDownloadingFg) "Downloading…" else "Download FunctionGemma (276 MB)",
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (pendingAction != null) {
                item {
                    PendingPluginActionCard(
                        action = pendingAction!!,
                        onConfirm = {
                            val res = pluginManager.executePendingAction { title, notes ->
                                scope.launch {
                                    repository.createTask(title = title, description = notes)
                                }
                            }
                            res.onSuccess { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "Action failed", Toast.LENGTH_LONG).show()
                            }
                        },
                        onDismiss = { pluginManager.dismissPendingAction() }
                    )
                }
            }

            items(plugins, key = { it.id }) { plugin ->
                val icon = pluginIcon(plugin.id)
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = OpenFieldCardBackground),
                    border = BorderStroke(1.dp, OpenFieldCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val appIconBitmap = androidx.compose.runtime.remember<ImageBitmap?>(plugin.packageNames) {
                                plugin.packageNames.firstNotNullOfOrNull { pkg ->
                                    runCatching {
                                        val drawable = context.packageManager.getApplicationIcon(pkg)
                                        val bmp = android.graphics.Bitmap.createBitmap(
                                            drawable.intrinsicWidth.coerceAtLeast(48),
                                            drawable.intrinsicHeight.coerceAtLeast(48),
                                            android.graphics.Bitmap.Config.ARGB_8888
                                        )
                                        val canvas = android.graphics.Canvas(bmp)
                                        drawable.setBounds(0, 0, canvas.width, canvas.height)
                                        drawable.draw(canvas)
                                        bmp.asImageBitmap()
                                    }.getOrNull()
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = OpenFieldPrimaryBlueLight,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (appIconBitmap != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = appIconBitmap,
                                            contentDescription = plugin.name,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = OpenFieldPrimaryBlue,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = plugin.name,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = OpenFieldNavyText
                                        )
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = if (plugin.isInstalledOnDevice) OpenFieldSuccessBg else OpenFieldSecondaryBackground
                                    ) {
                                        Text(
                                            text = if (plugin.isInstalledOnDevice) "Ready" else "Not installed",
                                            color = if (plugin.isInstalledOnDevice) OpenFieldSuccess else OpenFieldSecondaryText,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = plugin.description,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = OpenFieldSecondaryText,
                                        fontSize = 11.5.sp
                                    )
                                )
                            }
                            Switch(
                                checked = plugin.isEnabled,
                                onCheckedChange = { enabled ->
                                    pluginManager.setPluginEnabled(plugin.id, enabled)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = OpenFieldPrimaryBlue
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Try: \"${plugin.examplePrompt}\"",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = OpenFieldSecondaryText,
                                    fontSize = 10.5.sp
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                enabled = plugin.isEnabled,
                                onClick = {
                                    when (plugin.id) {
                                        AppPluginManager.PLUGIN_WHATSAPP -> pluginManager.stageWhatsappMessage("", "Hello from CRUX!")
                                        AppPluginManager.PLUGIN_EMAIL -> pluginManager.stageEmail("", "Hello from CRUX", "Sent via CRUX offline assistant.")
                                        AppPluginManager.PLUGIN_SMS -> pluginManager.stageSmsMessage("", "Hello from CRUX!")
                                        AppPluginManager.PLUGIN_CALENDAR -> pluginManager.stageCalendarEvent("CRUX Reminder", "Created from CRUX Plugins")
                                        AppPluginManager.PLUGIN_CLOCK -> pluginManager.stageAlarm(7, 30, "CRUX Alarm")
                                        AppPluginManager.PLUGIN_BROWSER -> pluginManager.stageBrowserAction("https://github.com/itzdineshx/crux")
                                        AppPluginManager.PLUGIN_CRUX_TASKS -> pluginManager.stageLocalTask("Review CRUX Plugins", "Added from Plugins test")
                                        AppPluginManager.PLUGIN_PHONE -> pluginManager.stagePhoneCall("+919876543210")
                                        AppPluginManager.PLUGIN_MAPS -> pluginManager.stageMapsSearch("Chennai Central")
                                        AppPluginManager.PLUGIN_YOUTUBE -> pluginManager.stageYoutubeSearch("Android LiteRT-LM")
                                        AppPluginManager.PLUGIN_TELEGRAM -> pluginManager.stageTelegramMessage("Hello from CRUX!")
                                        AppPluginManager.PLUGIN_SETTINGS -> pluginManager.stageDeviceSettings("wifi")
                                    }
                                }
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Test", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PendingPluginActionCard(
    action: PendingPluginAction,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = OpenFieldPrimaryBlueLight),
        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Extension,
                        contentDescription = null,
                        tint = OpenFieldPrimaryBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${action.pluginName} · ${action.title}",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = OpenFieldNavyText
                        )
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = OpenFieldSecondaryText, modifier = Modifier.size(16.dp))
                }
            }

            Text(
                text = action.summary,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = OpenFieldNavyText,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onConfirm,
                    colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Confirm & Open", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Cancel", fontSize = 12.sp, color = OpenFieldSecondaryText)
                }
            }
        }
    }
}

private fun pluginIcon(pluginId: String): ImageVector = when (pluginId) {
    AppPluginManager.PLUGIN_WHATSAPP, AppPluginManager.PLUGIN_SMS -> Icons.Default.Sms
    AppPluginManager.PLUGIN_EMAIL -> Icons.Default.Email
    AppPluginManager.PLUGIN_CALENDAR -> Icons.Default.CalendarMonth
    AppPluginManager.PLUGIN_CLOCK -> Icons.Default.Alarm
    AppPluginManager.PLUGIN_BROWSER -> Icons.Default.Language
    AppPluginManager.PLUGIN_CRUX_TASKS -> Icons.Default.TaskAlt
    else -> Icons.Default.AutoAwesome
}
