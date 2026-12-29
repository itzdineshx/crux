package com.openfield.app.feature.ai.model

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldError
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldSuccess
import com.openfield.app.data.repository.OpenFieldRepository
import kotlinx.coroutines.launch

/**
 * ChatGPT-style in-chat model switcher bottom sheet.
 * Lets users switch between installed on-device .litertlm models, download additional
 * tiers (Lite / Recommended / Flagship), or open full Model Management.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSwitcherSheet(
    modelRepository: ModelRepository,
    onDismiss: () -> Unit,
    onOpenFullManagement: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { OpenFieldRepository.getInstance() }
    val installState by modelRepository.installationState.collectAsState()
    val engineState by repository.aiEngine.engineState.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var switchingModelId by remember { mutableStateOf<String?>(null) }
    val activeModelId = (installState as? ModelInstallationState.Installed)?.activeModel?.id
    val downloadingState = installState as? ModelInstallationState.Downloading

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = OpenFieldBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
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
                        text = "Choose Local Model",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = OpenFieldNavyText
                        )
                    )
                }
                if (onOpenFullManagement != null) {
                    TextButton(onClick = {
                        onDismiss()
                        onOpenFullManagement()
                    }) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Manage", color = OpenFieldPrimaryBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Text(
                text = "All models run 100% offline on your device. Only one model is loaded in RAM at a time.",
                style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 12.sp)
            )

            ModelCatalog.ALL_MODELS.forEach { model ->
                val isInstalled = modelRepository.isModelInstalled(model)
                val isActive = isInstalled && model.id == activeModelId
                val isDownloadingThis = downloadingState?.model?.id == model.id
                val isSwitchingThis = switchingModelId == model.id

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isActive) OpenFieldPrimaryBlueLight else OpenFieldCardBackground,
                    border = BorderStroke(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) OpenFieldPrimaryBlue else OpenFieldCardBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = isInstalled && !isActive && switchingModelId == null && downloadingState == null) {
                            switchingModelId = model.id
                            val previousModel = modelRepository.getActiveModel()
                            scope.launch {
                                repository.aiEngine.unload()
                                modelRepository.selectModel(model)
                                val file = modelRepository.getActiveModelFile()
                                if (file != null) {
                                    val result = repository.aiEngine.initialize(file)
                                    result.onFailure { err ->
                                        if (previousModel != null && previousModel.id != model.id) {
                                            modelRepository.selectModel(previousModel)
                                            modelRepository.getActiveModelFile()?.let { prevFile ->
                                                repository.aiEngine.initialize(prevFile)
                                            }
                                        }
                                        Toast.makeText(context, "Failed to load ${model.shortName}: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                                switchingModelId = null
                                onDismiss()
                            }
                        }
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = model.displayName,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = OpenFieldNavyText
                                        )
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (model.isRecommended) OpenFieldPrimaryBlue else OpenFieldSecondaryBackground
                                    ) {
                                        Text(
                                            text = model.tierLabel,
                                            color = if (model.isRecommended) Color.White else OpenFieldSecondaryText,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = model.description,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = OpenFieldSecondaryText,
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.sp
                                    )
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${model.formattedSize} · ${model.recommendedRamGb} GB+ RAM",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = OpenFieldSecondaryText.copy(alpha = 0.85f),
                                            fontSize = 10.5.sp
                                        )
                                    )
                                    if (model.supportsVision) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Icon(Icons.Default.Visibility, contentDescription = null, tint = OpenFieldSuccess, modifier = Modifier.size(12.dp))
                                            Text("Vision", color = OpenFieldSuccess, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    } else {
                                        Text("Text only", color = OpenFieldSecondaryText, fontSize = 10.5.sp)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            when {
                                isSwitchingThis -> {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = OpenFieldPrimaryBlue)
                                }
                                isActive -> {
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Active", tint = OpenFieldPrimaryBlue, modifier = Modifier.size(22.dp))
                                }
                                isInstalled -> {
                                    IconButton(
                                        onClick = {
                                            modelRepository.deleteModel(model)
                                            Toast.makeText(context, "Removed ${model.shortName}", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remove model", tint = OpenFieldError, modifier = Modifier.size(18.dp))
                                    }
                                }
                                isDownloadingThis -> {
                                    Text(
                                        text = "${downloadingState.progressPercent}%",
                                        color = OpenFieldPrimaryBlue,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                                else -> {
                                    OutlinedButton(
                                        onClick = {
                                            modelRepository.startDownload(model)
                                        },
                                        enabled = downloadingState == null,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Get", fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        if (isDownloadingThis) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LinearProgressIndicator(
                                    progress = { downloadingState.progressPercent / 100f },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = OpenFieldPrimaryBlue,
                                    trackColor = OpenFieldPrimaryBlueLight
                                )
                                TextButton(onClick = { modelRepository.cancelDownload() }) {
                                    Text("Cancel", color = OpenFieldError, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
