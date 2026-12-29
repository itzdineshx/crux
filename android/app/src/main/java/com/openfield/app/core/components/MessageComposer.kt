package com.openfield.app.core.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.openfield.app.feature.ai.IntentDetector
import com.openfield.app.feature.ai.mode.ChatModeRouter
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import com.openfield.app.core.theme.LocalCruxPalette
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.core.theme.CardShape
import com.openfield.app.core.theme.ComposerShape
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldMutedText
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText

/**
 * Large Home Dashboard composer card matching the 5th screen in the reference.
 */
@Composable
fun HomePromptComposer(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: (String) -> Unit,
    onPickImage: () -> Unit,
    onPickDocument: () -> Unit,
    onCameraClick: () -> Unit,
    onVoiceClick: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Ask anything..."
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = OpenFieldBackground),
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth()
        ) {
            // Action shortcut buttons: Image, Camera, Mic, Document
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ComposerActionButton(
                    icon = Icons.Default.Image,
                    contentDescription = "Attach image",
                    onClick = onPickImage
                )
                ComposerActionButton(
                    icon = Icons.Default.CameraAlt,
                    contentDescription = "Take photo",
                    onClick = onCameraClick
                )
                ComposerActionButton(
                    icon = Icons.Default.Mic,
                    contentDescription = "Voice input",
                    onClick = onVoiceClick
                )
                ComposerActionButton(
                    icon = Icons.Default.Description,
                    contentDescription = "Attach document",
                    onClick = onPickDocument
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Input field and send button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(OpenFieldSecondaryBackground)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = OpenFieldNavyText,
                        fontSize = 15.sp
                    ),
                    cursorBrush = SolidColor(OpenFieldPrimaryBlue),
                    decorationBox = { innerTextField ->
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = OpenFieldMutedText,
                                    fontSize = 15.sp
                                )
                            )
                        }
                        innerTextField()
                    }
                )

                Spacer(modifier = Modifier.width(8.dp))

                IconButton(
                    onClick = {
                        if (value.isNotBlank()) {
                            onSend(value)
                        }
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (value.isNotBlank()) OpenFieldPrimaryBlue else OpenFieldPrimaryBlue.copy(alpha = 0.4f)),
                    enabled = value.isNotBlank()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send prompt",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CircleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    background: Color,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun ComposerActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = OpenFieldSecondaryBackground,
        modifier = Modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = OpenFieldSecondaryText,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Fixed bottom message composer used across Chat, Image Analysis, Document Q&A, Learn & Explain.
 */
@Composable
fun ChatBottomComposer(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
    onAttach: (() -> Unit)? = null,
    onVoiceClick: (() -> Unit)? = null,
    placeholder: String = "Ask a follow-up...",
    enabled: Boolean = true,
    isListening: Boolean = false,
    voiceRecordingHint: String = "Listening... (speak clearly)",
    onStopListening: () -> Unit = {},
    onCancelListening: () -> Unit = {},
    isGenerating: Boolean = false,
    onStopGenerating: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = OpenFieldBackground,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .fillMaxWidth()
                .clip(ComposerShape)
                .background(OpenFieldSecondaryBackground)
                .border(1.dp, OpenFieldCardBorder, ComposerShape)
                .padding(start = if (onAttach == null) 14.dp else 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isListening) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = null,
                        tint = Color(0xFFE53935),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (value.isNotBlank()) value else voiceRecordingHint,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = if (value.isNotBlank()) OpenFieldNavyText else OpenFieldSecondaryText,
                            fontSize = 13.sp
                        ),
                        modifier = Modifier.weight(1f),
                        maxLines = 2
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = onStopListening,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "Finish recording",
                            tint = OpenFieldPrimaryBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onCancelListening,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel voice input",
                            tint = OpenFieldSecondaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                if (onAttach != null) {
                    IconButton(
                        onClick = onAttach,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Attach",
                            tint = OpenFieldSecondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }

                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp),
                    maxLines = 5,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = OpenFieldNavyText,
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp
                    ),
                    cursorBrush = SolidColor(OpenFieldPrimaryBlue),
                    decorationBox = { innerTextField ->
                        Box {
                            if (value.isEmpty()) {
                                Text(
                                    text = placeholder,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = OpenFieldMutedText,
                                        fontSize = 14.5.sp
                                    )
                                )
                            }
                            innerTextField()
                        }
                    }
                )

                if (onVoiceClick != null && !isGenerating) {
                    IconButton(
                        onClick = onVoiceClick,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Voice input",
                            tint = OpenFieldSecondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))
                if (isGenerating && onStopGenerating != null) {
                    CircleAction(
                        icon = Icons.Default.Stop,
                        description = "Stop generating",
                        background = OpenFieldNavyText,
                        onClick = onStopGenerating
                    )
                } else {
                    val canSend = value.isNotBlank() && enabled && !isGenerating
                    CircleAction(
                        icon = Icons.AutoMirrored.Filled.Send,
                        description = "Send",
                        background = if (canSend) OpenFieldPrimaryBlue else OpenFieldPrimaryBlue.copy(alpha = 0.35f),
                        enabled = canSend,
                        onClick = { onSend(value) }
                    )
                }
            }
        }
    }
}

/**
 * Modern Centralized Omnibar with Integrated Capability Hub (+)
 * Consolidates Chat, Vision, Document/Pack Grounding, and AI Tools into one friction-free composer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedOmnibar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: (prompt: String, imageUri: String?, scopeId: String?, scopeTitle: String?, mode: String?) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Ask anything, summarize, translate, solve…",
    isGenerating: Boolean = false,
    onStopGenerating: (() -> Unit)? = null,
    onVoiceClick: (() -> Unit)? = null,
    isListening: Boolean = false,
    voiceRecordingHint: String = "Listening... (speak clearly)",
    onStopListening: () -> Unit = {},
    onCancelListening: () -> Unit = {},
    initialImageUri: String? = null,
    initialScopeId: String? = null,
    initialScopeTitle: String? = null,
    initialMode: String? = null,
    onNavigateToStudio: (() -> Unit)? = null
) {
    var attachedImageUri by remember(initialImageUri) { mutableStateOf(initialImageUri) }
    var activeScopeId by remember(initialScopeId) { mutableStateOf(initialScopeId) }
    var activeScopeTitle by remember(initialScopeTitle) { mutableStateOf(initialScopeTitle) }
    var activeMode by remember(initialMode) { mutableStateOf(initialMode) }
    var showCapabilitySheet by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    var cameraPhotoUri by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Uri?>(null) }
    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        if (success && cameraPhotoUri != null) {
            attachedImageUri = cameraPhotoUri.toString()
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            attachedImageUri = uri.toString()
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val displayName = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                    null, null, null
                )?.use { cursor ->
                    val col = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (col >= 0 && cursor.moveToFirst()) cursor.getString(col) else null
                }
            }.getOrNull()
            activeScopeId = uri.toString()
            activeScopeTitle = displayName?.takeIf { it.isNotBlank() } ?: "Attached Document"
        }
    }

    val effectivePlaceholder = when (activeMode?.uppercase()) {
        "IMAGE" -> "Ask about this photo or image…"
        "DOCUMENT" -> "Ask a question grounded in this document…"
        "SOLVE" -> "Describe what's broken or what to troubleshoot…"
        "EXPLAIN" -> "Enter a topic to learn (e.g. solar cells)…"
        "WRITE" -> "What would you like to draft, outline, or rewrite?…"
        "SUMMARIZE" -> "Enter text to summarize…"
        "TRANSLATE" -> "Enter text to translate…"
        else -> placeholder
    }

    if (showCapabilitySheet) {
        OmnibarCapabilitySheet(
            onDismiss = { showCapabilitySheet = false },
            onPickCamera = {
                showCapabilitySheet = false
                try {
                    val photoFile = java.io.File(context.cacheDir, "omnibar_cam_${System.currentTimeMillis()}.jpg")
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        photoFile
                    )
                    cameraPhotoUri = uri
                    takePhotoLauncher.launch(uri)
                } catch (e: Exception) {
                    android.widget.Toast.makeText(context, "Could not open camera: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            onPickGallery = {
                showCapabilitySheet = false
                imagePickerLauncher.launch("image/*")
            },
            onPickDocument = {
                showCapabilitySheet = false
                documentPickerLauncher.launch(arrayOf("application/pdf", "text/plain"))
            },
            onSelectScope = { scopeId, scopeTitle ->
                showCapabilitySheet = false
                activeScopeId = scopeId
                activeScopeTitle = scopeTitle
            },
            onSelectMode = { mode ->
                showCapabilitySheet = false
                activeMode = mode
            },
            onOpenStudio = {
                showCapabilitySheet = false
                onNavigateToStudio?.invoke()
            }
        )
    }

    val palette = LocalCruxPalette.current
    val auraTransition = rememberInfiniteTransition(label = "chat_box_blue_aura")
    val auraShift by auraTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aura_shift"
    )
    val auraPulse by auraTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aura_pulse"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(OpenFieldBackground)
            .drawBehind {
                val isDark = palette.isDark
                val intensity = when {
                    isListening -> 1.3f
                    isGenerating -> 1.2f
                    else -> 1.0f
                }
                val w = size.width
                val h = size.height
                val baseAlpha1 = ((if (isDark) 0.42f else 0.24f) * auraPulse * intensity).coerceAtMost(0.68f)
                val baseAlpha2 = ((if (isDark) 0.30f else 0.16f) * auraPulse * intensity).coerceAtMost(0.52f)
                val phase1 = auraShift * 6.28318f

                // Wave 1: Flowing primary blue sine wave under the chat box
                val wave1 = androidx.compose.ui.graphics.Path().apply {
                    val baseY = h * 0.72f
                    moveTo(0f, h)
                    lineTo(0f, baseY)
                    val steps = 36
                    for (i in 0..steps) {
                        val x = w * (i.toFloat() / steps)
                        val normX = i.toFloat() / steps
                        val y = baseY + kotlin.math.sin(normX * 4.2f + phase1) * (8.dp.toPx() * auraPulse)
                        lineTo(x, y)
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = wave1,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF1769E8).copy(alpha = baseAlpha1 * 0.45f),
                            Color(0xFF38BDF8).copy(alpha = baseAlpha1),
                            Color(0xFF6366F1).copy(alpha = baseAlpha1 * 0.85f),
                            Color(0xFF1769E8).copy(alpha = baseAlpha1 * 0.45f)
                        )
                    )
                )

                // Wave 2: Counter-phase cyan/blue highlight wave
                val wave2 = androidx.compose.ui.graphics.Path().apply {
                    val baseY = h * 0.80f
                    moveTo(0f, h)
                    lineTo(0f, baseY)
                    val steps = 36
                    for (i in 0..steps) {
                        val x = w * (i.toFloat() / steps)
                        val normX = i.toFloat() / steps
                        val y = baseY + kotlin.math.sin(normX * 5.5f - phase1 * 1.25f) * (6.dp.toPx() * auraPulse)
                        lineTo(x, y)
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = wave2,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF38BDF8).copy(alpha = baseAlpha2 * 0.35f),
                            Color(0xFF60A5FA).copy(alpha = baseAlpha2),
                            Color(0xFF38BDF8).copy(alpha = baseAlpha2 * 0.9f),
                            Color(0xFF1769E8).copy(alpha = baseAlpha2 * 0.35f)
                        )
                    )
                )
            }
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .fillMaxWidth()
        ) {
            // Intent suggestion chip — shown when typing and no mode is manually set
            val suggestedMode = if (activeMode == null && value.length >= 6) IntentDetector.detect(value) else null
            if (suggestedMode != null) {
                val (suggIcon, suggLabel) = when (suggestedMode.uppercase()) {
                    "EXPLAIN" -> Icons.Default.Lightbulb to "Learn mode suggested"
                    "SOLVE" -> Icons.Default.Build to "Troubleshoot mode"
                    "WRITE" -> Icons.Default.EditNote to "Write mode"
                    "SUMMARIZE" -> Icons.Default.Description to "Summarize mode"
                    "TRANSLATE" -> Icons.Default.Translate to "Translate mode"
                    else -> Icons.Default.AutoAwesome to "${suggestedMode} mode"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.Start
                ) {
                    Surface(
                        onClick = { activeMode = suggestedMode },
                        shape = RoundedCornerShape(16.dp),
                        color = OpenFieldPrimaryBlue.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(suggIcon, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(13.dp))
                            Text(
                                text = suggLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = OpenFieldPrimaryBlue,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                    fontSize = 11.5.sp
                                )
                            )
                            Text(
                                text = "· tap to apply",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = OpenFieldPrimaryBlue.copy(alpha = 0.6f),
                                    fontSize = 11.sp
                                )
                            )
                        }
                    }
                }
            }

            // Dynamic Scope & Attachment Tray
            val hasActivePills = attachedImageUri != null || activeScopeId != null || activeMode != null
            if (hasActivePills) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (attachedImageUri != null) {
                        OmnibarPill(
                            icon = Icons.Default.Image,
                            label = "Photo Attached",
                            onRemove = { attachedImageUri = null }
                        )
                    }
                    if (activeScopeId != null) {
                        OmnibarPill(
                            icon = Icons.AutoMirrored.Filled.MenuBook,
                            label = activeScopeTitle ?: "Knowledge Pack",
                            onRemove = {
                                activeScopeId = null
                                activeScopeTitle = null
                            }
                        )
                    }
                    if (activeMode != null) {
                        val (modeIcon, modeLabel) = when (activeMode?.uppercase()) {
                            "IMAGE" -> Icons.Default.CameraAlt to "Vision Mode"
                            "SOLVE" -> Icons.Default.Build to "Troubleshoot"
                            "EXPLAIN" -> Icons.Default.Lightbulb to "Tutor: Learn"
                            "WRITE" -> Icons.Default.EditNote to "Writing Studio"
                            "DOCUMENT" -> Icons.Default.Description to "Document Grounding"
                            "SUMMARIZE" -> Icons.Default.Description to "Summarize"
                            "TRANSLATE" -> Icons.Default.Translate to "Translate"
                            else -> Icons.Default.AutoAwesome to "$activeMode Mode"
                        }
                        OmnibarPill(
                            icon = modeIcon,
                            label = modeLabel,
                            onRemove = { activeMode = null }
                        )
                    }
                    if (activeMode?.equals("IMAGE", ignoreCase = true) == true && attachedImageUri == null) {
                        Surface(
                            onClick = { imagePickerLauncher.launch("image/*") },
                            shape = RoundedCornerShape(16.dp),
                            color = OpenFieldSecondaryBackground,
                            border = BorderStroke(1.dp, OpenFieldCardBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(13.dp))
                                Text("Attach Image", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldNavyText, fontSize = 11.5.sp))
                            }
                        }
                    }
                    if (activeMode?.equals("DOCUMENT", ignoreCase = true) == true && activeScopeId == null) {
                        Surface(
                            onClick = {
                                documentPickerLauncher.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "text/plain",
                                        "text/markdown",
                                        "text/csv",
                                        "text/tab-separated-values",
                                        "text/html",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                    )
                                )
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = OpenFieldSecondaryBackground,
                            border = BorderStroke(1.dp, OpenFieldCardBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Description, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(13.dp))
                                Text("Select PDF/Doc", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldNavyText, fontSize = 11.5.sp))
                            }
                        }
                    }
                }
            }

            // Main Omnibar Input Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ComposerShape)
                    .background(OpenFieldSecondaryBackground)
                    .border(1.dp, OpenFieldCardBorder, ComposerShape)
                    .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isListening) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = Color(0xFFE53935),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (value.isNotBlank()) value else voiceRecordingHint,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = if (value.isNotBlank()) OpenFieldNavyText else OpenFieldSecondaryText,
                                fontSize = 13.sp
                            ),
                            modifier = Modifier.weight(1f),
                            maxLines = 2
                        )
                        IconButton(onClick = onStopListening, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Stop, contentDescription = "Done", tint = OpenFieldPrimaryBlue, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onCancelListening, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel", tint = OpenFieldSecondaryText, modifier = Modifier.size(18.dp))
                        }
                    }
                } else {
                    // + Capability Hub Button
                    IconButton(
                        onClick = { showCapabilitySheet = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Attachments & Modes",
                            tint = OpenFieldPrimaryBlue,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                        maxLines = 5,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = OpenFieldNavyText,
                            fontSize = 14.5.sp,
                            lineHeight = 20.sp
                        ),
                        cursorBrush = SolidColor(OpenFieldPrimaryBlue),
                        decorationBox = { innerTextField ->
                            Box {
                                if (value.isEmpty()) {
                                    Text(
                                        text = effectivePlaceholder,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = OpenFieldMutedText,
                                            fontSize = 14.5.sp
                                        )
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )

                    if (onVoiceClick != null && !isGenerating) {
                        IconButton(
                            onClick = onVoiceClick,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Voice input",
                                tint = OpenFieldSecondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    if (isGenerating && onStopGenerating != null) {
                        CircleAction(
                            icon = Icons.Default.Stop,
                            description = "Stop generating",
                            background = OpenFieldNavyText,
                            onClick = onStopGenerating
                        )
                    } else {
                        val canSend = (value.isNotBlank() || attachedImageUri != null) && !isGenerating
                        CircleAction(
                            icon = Icons.AutoMirrored.Filled.Send,
                            description = "Send",
                            background = if (canSend) OpenFieldPrimaryBlue else OpenFieldPrimaryBlue.copy(alpha = 0.35f),
                            enabled = canSend,
                            onClick = {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                onSend(value, attachedImageUri, activeScopeId, activeScopeTitle, activeMode)
                                attachedImageUri = null
                                if (!ChatModeRouter.isStickyMode(activeMode)) {
                                    activeMode = null
                                    activeScopeId = null
                                    activeScopeTitle = null
                                } else if (!activeMode.equals("DOCUMENT", ignoreCase = true)) {
                                    activeScopeId = null
                                    activeScopeTitle = null
                                }
                                onValueChange("")
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OmnibarPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OpenFieldPrimaryBlueLight,
        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = OpenFieldNavyText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            )
            Spacer(modifier = Modifier.width(5.dp))
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Remove",
                tint = OpenFieldSecondaryText,
                modifier = Modifier
                    .size(14.dp)
                    .clickable(onClick = onRemove)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OmnibarCapabilitySheet(
    onDismiss: () -> Unit,
    onPickCamera: () -> Unit,
    onPickGallery: () -> Unit,
    onPickDocument: () -> Unit,
    onSelectScope: (scopeId: String, scopeTitle: String) -> Unit,
    onSelectMode: (mode: String?) -> Unit,
    onOpenStudio: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = OpenFieldBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Modes & Capabilities",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = OpenFieldNavyText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                    )
                    Text(
                        text = "Switch AI mode or ground in knowledge",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = OpenFieldSecondaryText,
                            fontSize = 12.sp
                        )
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = OpenFieldSecondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Section 1: 6 Core AI Experiences
            Text(
                text = "AI EXPERIENCES (SWITCH MODE)",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = OpenFieldSecondaryText,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OmnibarGridAction(
                    icon = Icons.Default.AutoAwesome,
                    title = "Ask AI",
                    subtitle = "General chat",
                    accentColor = Color(0xFF3B82F6),
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectMode(null) }
                )
                OmnibarGridAction(
                    icon = Icons.Default.CameraAlt,
                    title = "Vision",
                    subtitle = "Analyze image",
                    accentColor = Color(0xFF06B6D4),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onSelectMode("IMAGE")
                        onPickGallery()
                    }
                )
                OmnibarGridAction(
                    icon = Icons.Default.Description,
                    title = "Document",
                    subtitle = "Ground in PDF",
                    accentColor = Color(0xFFF59E0B),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onSelectMode("DOCUMENT")
                        onPickDocument()
                    }
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OmnibarGridAction(
                    icon = Icons.Default.Build,
                    title = "Troubleshoot",
                    subtitle = "Solve a problem",
                    accentColor = Color(0xFFF97316),
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectMode("SOLVE") }
                )
                OmnibarGridAction(
                    icon = Icons.Default.Lightbulb,
                    title = "Learn",
                    subtitle = "Tutor & quiz",
                    accentColor = Color(0xFF10B981),
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectMode("EXPLAIN") }
                )
                OmnibarGridAction(
                    icon = Icons.Default.EditNote,
                    title = "Write",
                    subtitle = "Studio draft",
                    accentColor = Color(0xFF8B5CF6),
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectMode("WRITE") }
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Section 2: Quick Knowledge Scopes
            Text(
                text = "GROUND IN KNOWLEDGE PACKS",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = OpenFieldSecondaryText,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OmnibarScopeChip("🩺 First Aid", "pack_first_aid", "First Aid Pack", onSelectScope)
                OmnibarScopeChip("⚡ Electronics", "pack_electronics", "Field Electronics", onSelectScope)
                OmnibarScopeChip("🌲 Survival", "pack_survival", "Wilderness Survival", onSelectScope)
                OmnibarScopeChip("💻 Code Cheats", "pack_developer", "Developer Cheats", onSelectScope)
                OmnibarScopeChip("🌐 All Sources", "all", "All Knowledge Sources", onSelectScope)
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Section 3: Fast Text Tools & Camera
            Text(
                text = "FAST TOOLS & CAPTURE",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = OpenFieldSecondaryText,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OmnibarGridAction(
                    icon = Icons.Default.CameraAlt,
                    title = "Snap Photo",
                    subtitle = "Open camera",
                    accentColor = Color(0xFF3B82F6),
                    modifier = Modifier.weight(1f),
                    onClick = onPickCamera
                )
                OmnibarGridAction(
                    icon = Icons.Default.Description,
                    title = "Summarize",
                    subtitle = "Key takeaways",
                    accentColor = Color(0xFF14B8A6),
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectMode("SUMMARIZE") }
                )
                OmnibarGridAction(
                    icon = Icons.Default.Translate,
                    title = "Translate",
                    subtitle = "Multi-lingual",
                    accentColor = Color(0xFFEC4899),
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectMode("TRANSLATE") }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Studio Handoff Button
            Surface(
                onClick = onOpenStudio,
                shape = RoundedCornerShape(12.dp),
                color = OpenFieldSecondaryBackground,
                border = BorderStroke(1.dp, OpenFieldCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Open Create & Write Studio",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = OpenFieldNavyText,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Text(
                            text = "Long-form drafting, notes and exports",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = OpenFieldSecondaryText,
                                fontSize = 12.sp
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun OmnibarScopeChip(
    label: String,
    scopeId: String,
    scopeTitle: String,
    onSelectScope: (scopeId: String, scopeTitle: String) -> Unit
) {
    Surface(
        onClick = { onSelectScope(scopeId, scopeTitle) },
        shape = RoundedCornerShape(10.dp),
        color = OpenFieldSecondaryBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall.copy(
                color = OpenFieldNavyText,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp
            )
        )
    }
}

@Composable
private fun OmnibarGridAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    accentColor: Color = OpenFieldPrimaryBlue,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = OpenFieldSecondaryBackground,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.18f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = OpenFieldNavyText,
                    fontWeight = FontWeight.SemiBold,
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
}

