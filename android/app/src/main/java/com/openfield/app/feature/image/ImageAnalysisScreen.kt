package com.openfield.app.feature.image

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.openfield.app.core.components.ChatMessageBubble
import com.openfield.app.core.components.HistoryActionButton
import com.openfield.app.core.components.HistoryBottomSheet
import com.openfield.app.core.components.HistorySheetItem
import com.openfield.app.core.components.InlineErrorCard
import com.openfield.app.core.components.formatRelativeTime
import com.openfield.app.core.components.MarkdownContent
import com.openfield.app.core.components.OpenFieldLogo
import com.openfield.app.core.components.PrimaryButton
import com.openfield.app.core.components.ScreenTopBar
import com.openfield.app.core.components.SectionTitle
import com.openfield.app.core.components.SuggestionChips
import com.openfield.app.core.components.TypingIndicator
import com.openfield.app.core.text.Markdown
import com.openfield.app.core.theme.CardShape
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldSuccess
import com.openfield.app.core.theme.OpenFieldWarningBg
import com.openfield.app.core.theme.OpenFieldWarningBorder
import com.openfield.app.core.theme.OpenFieldWarningIcon
import com.openfield.app.core.theme.OpenFieldWarningText
import com.openfield.app.data.repository.OpenFieldRepository
import com.openfield.app.feature.ai.mode.ImageAnalysisSections
import com.openfield.app.feature.ai.mode.VisionAnalysisMode
import com.openfield.app.feature.voice.SpeechSynthesisManager
import com.openfield.app.feature.voice.rememberVoiceInput
import kotlinx.coroutines.launch

private val imageQuickQuestions = listOf(
    "What is this?",
    "Read the text in this image",
    "Explain this diagram",
    "Is anything damaged or wrong?"
)

@Composable
fun ImageAnalysisScreen(
    onNavigateBack: () -> Unit,
    onNavigateToProblemSolver: () -> Unit = {},
    onNavigateToWriter: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    repository: OpenFieldRepository = OpenFieldRepository.getInstance()
) {
    val context = LocalContext.current
    val controller = repository.imageAnalysisController
    val scope = rememberCoroutineScope()

    val selectedUri by controller.selectedImageUri.collectAsState()
    val isAnalyzing by controller.isAnalyzing.collectAsState()
    val isAnswering by controller.isAnswering.collectAsState()
    val sections by controller.analysisSections.collectAsState()
    val rawText by controller.rawAnalysisText.collectAsState()
    val errorMsg by controller.errorMessage.collectAsState()
    val followUps by controller.followUpMessages.collectAsState()
    val currentVisionMode by controller.visionMode.collectAsState()
    val historyEntries by controller.historyEntries.collectAsState()
    val modelState by repository.modelRepository.installationState.collectAsState()
    val activeModelSupportsVision = (modelState as? com.openfield.app.feature.ai.model.ModelInstallationState.Installed)
        ?.activeModel?.supportsVision ?: true

    var question by remember { mutableStateOf("") }
    var followUpInput by remember { mutableStateOf("") }
    var isSaved by remember(sections) { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    val modeQuestions = when (currentVisionMode) {
        VisionAnalysisMode.GENERAL -> listOf(
            "What is this?",
            "Describe this scene",
            "Identify species or object",
            "How does this work?"
        )
        VisionAnalysisMode.TEXT_OCR -> listOf(
            "Read all visible text",
            "Transcribe serial and model numbers",
            "Read error message / dialog",
            "Extract specifications / ingredients"
        )
        VisionAnalysisMode.DIAGRAM -> listOf(
            "Explain this flowchart",
            "What are the chart trends?",
            "Trace the process steps",
            "What does this schematic represent?"
        )
        VisionAnalysisMode.DIAGNOSTICS -> listOf(
            "Is anything damaged or broken?",
            "What is causing this failure?",
            "Identify burnt or loose parts",
            "Safe troubleshooting steps"
        )
    }

    val voice = rememberVoiceInput { recognized ->
        followUpInput = if (followUpInput.isBlank()) recognized else "$followUpInput $recognized"
    }

    val speechManager = remember { SpeechSynthesisManager(context) }
    val isSpeaking by speechManager.isSpeaking.collectAsState()
    DisposableEffect(Unit) {
        onDispose { speechManager.release() }
    }

    var cameraPhotoUri by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Uri?>(null) }
    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val photoUri = cameraPhotoUri
        if (success && photoUri != null) {
            question = ""
            controller.setImage(context, photoUri)
        }
    }
    val takePhoto = {
        try {
            val photoFile = java.io.File(context.cacheDir, "camera_photo_${System.currentTimeMillis()}.jpg")
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            cameraPhotoUri = uri
            takePhotoLauncher.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(context, "Could not open camera: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            question = ""
            controller.setImage(context, uri)
        }
    }
    val pickImage = { imagePickerLauncher.launch("image/*") }

    LaunchedEffect(followUps.size) {
        if (followUps.isNotEmpty()) scrollState.animateScrollTo(scrollState.maxValue)
    }
    LaunchedEffect(followUps.lastOrNull()?.text?.length) {
        if (followUps.isNotEmpty() && scrollState.maxValue - scrollState.value < 600) scrollState.scrollTo(scrollState.maxValue)
    }

    val hasResult = sections != null && !isAnalyzing

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = "Analyze Image",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                actions = {
                    HistoryActionButton(
                        count = historyEntries.size,
                        onClick = { showHistorySheet = true },
                        contentDescription = "Analysis history"
                    )
                }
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
                .verticalScroll(scrollState)
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ImagePreview(
                uri = selectedUri,
                isBusy = isAnalyzing,
                onPick = pickImage,
                onTakePhoto = takePhoto,
                onRotate = { controller.rotateImage90(context) },
                onCrop = { left, top, right, bottom ->
                    controller.cropImage(context, left, top, right, bottom)
                },
                onRemove = {
                    controller.reset()
                    question = ""
                }
            )

            errorMsg?.let {
                InlineErrorCard(
                    title = "Image analysis problem",
                    message = it,
                    retryLabel = if (selectedUri != null) "Try again" else "Choose a photo",
                    onRetry = {
                        if (selectedUri != null) controller.analyzeImage(question) else pickImage()
                    }
                )
            }

            if (!activeModelSupportsVision) {
                InlineErrorCard(
                    title = "Active model is text-only",
                    message = "Your current model (${(modelState as? com.openfield.app.feature.ai.model.ModelInstallationState.Installed)?.activeModel?.displayName ?: "Lite"}) does not support image analysis. Switch to **Gemma 4 E2B IT** or **Gemma 4 E4B IT** from the Home model switcher to analyze photos.",
                    onRetry = null
                )
            }

            when {
                selectedUri != null && !isAnalyzing && sections == null -> {
                    SectionTitle("Analysis Focus")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VisionAnalysisMode.entries.forEach { mode ->
                            val isSelected = currentVisionMode == mode
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) OpenFieldNavyText else OpenFieldSecondaryBackground,
                                border = BorderStroke(1.dp, if (isSelected) OpenFieldNavyText else OpenFieldCardBorder),
                                modifier = Modifier.clickable { controller.setVisionMode(mode) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(mode.icon, fontSize = 13.sp)
                                    Text(
                                        text = mode.displayName,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) Color.White else OpenFieldSecondaryText,
                                            fontSize = 12.sp
                                        )
                                    )
                                }
                            }
                        }
                    }

                    SectionTitle("What do you want to know?")
                    SuggestionChips(suggestions = modeQuestions, onClick = { question = it })
                    OutlinedTextField(
                        value = question,
                        onValueChange = { question = it },
                        placeholder = { Text("Optional — e.g. \"Is this plant safe for pets?\"", color = OpenFieldSecondaryText.copy(alpha = 0.7f)) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        maxLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = OpenFieldPrimaryBlue,
                            unfocusedBorderColor = OpenFieldCardBorder,
                            focusedContainerColor = OpenFieldBackground,
                            unfocusedContainerColor = OpenFieldBackground
                        )
                    )
                    PrimaryButton(
                        text = "Analyze image",
                        onClick = { controller.analyzeImage(question) },
                        leadingIcon = Icons.Default.Search
                    )
                }

                isAnalyzing -> StreamingCard(rawText = rawText, onStop = { controller.stopAnalysis() })

                sections != null -> {
                    AnalysisResult(
                        s = sections!!,
                        isSpeaking = isSpeaking,
                        onSpeakToggle = {
                            if (isSpeaking) {
                                speechManager.stop()
                            } else {
                                val textToRead = buildString {
                                    append(sections!!.subject)
                                    sections!!.possibleIdentification?.let { append(". $it") }
                                    if (sections!!.whatISee.isNotBlank()) append(". ${sections!!.whatISee}")
                                    if (sections!!.explanation.isNotBlank()) append(". ${sections!!.explanation}")
                                }
                                speechManager.speak(textToRead)
                            }
                        }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        ResultAction(
                            label = "Share",
                            icon = Icons.Default.Share,
                            onClick = { controller.shareAnalysis(context) },
                            modifier = Modifier.weight(1f)
                        )
                        ResultAction(
                            label = if (isSaved) "Saved" else "Save",
                            icon = if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            highlighted = isSaved,
                            onClick = {
                                if (!isSaved) {
                                    repository.saveCurrentAnalysis()
                                    isSaved = true
                                    Toast.makeText(context, "Analysis saved", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        ResultAction(
                            label = "Troubleshoot",
                            icon = Icons.Default.Build,
                            onClick = {
                                val summary = sections?.subject ?: "Inspecting image issue"
                                repository.sharedContextManager.handoffToTroubleshooter(
                                    problemSummary = summary,
                                    imagePath = selectedUri?.toString()
                                )
                                onNavigateToProblemSolver()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        ResultAction(
                            label = "Export to Studio",
                            icon = Icons.Default.EditNote,
                            onClick = {
                                val subject = sections?.subject ?: "Visual Analysis"
                                val notes = buildString {
                                    append("# Visual Analysis: $subject\n\n")
                                    sections?.let { s ->
                                        if (s.whatISee.isNotBlank()) append("## Observations\n${s.whatISee}\n\n")
                                        if (s.importantDetails.isNotEmpty()) append("## Details\n" + s.importantDetails.joinToString("\n") { "- $it" } + "\n\n")
                                        if (s.explanation.isNotBlank()) append("## Technical Explanation\n${s.explanation}\n\n")
                                        s.possibleIdentification?.let { append("## Classification\n$it\n\n") }
                                        if (s.suggestedNextSteps.isNotEmpty()) append("## Recommendations\n" + s.suggestedNextSteps.joinToString("\n") { "- $it" } + "\n\n")
                                        s.uncertaintyAndLimitations?.let { append("## Limitations & Caution\n$it\n\n") }
                                    }
                                }
                                repository.sharedContextManager.handoffToWriter(
                                    title = "Visual Report: $subject",
                                    initialDraft = notes
                                )
                                onNavigateToWriter?.invoke()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        ResultAction(
                            label = "Add Tasks",
                            icon = Icons.AutoMirrored.Filled.PlaylistAddCheck,
                            onClick = {
                                val steps = sections?.suggestedNextSteps ?: emptyList()
                                val title = sections?.subject ?: "Visual Action Plan"
                                scope.launch {
                                    repository.createTask(
                                        title = "Check/Fix: $title",
                                        description = "Action items from visual inspection ($currentVisionMode).",
                                        priority = "MEDIUM",
                                        subtaskTitles = if (steps.isNotEmpty()) steps else listOf("Verify physical state", "Follow up recommendations")
                                    )
                                    Toast.makeText(context, "Added to Tasks", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    SectionTitle("Quick Visual Inquiries")
                    SuggestionChips(
                        suggestions = listOf(
                            "Extract text / OCR",
                            "Check for damage",
                            "Explain diagram",
                            "Maintenance tips"
                        ),
                        onClick = { chip ->
                            when (chip) {
                                "Extract text / OCR" -> controller.extractTextPreset()
                                "Check for damage" -> controller.checkForDamagePreset()
                                "Explain diagram" -> controller.explainDiagramPreset()
                                "Maintenance tips" -> controller.maintenanceTipsPreset()
                                else -> controller.askFollowUp(chip)
                            }
                        }
                    )
                }
            }

            if (hasResult) {
                if (followUps.isNotEmpty()) {
                    SectionTitle("Conversation")
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        followUps.forEach { msg ->
                            ChatMessageBubble(
                                isUser = msg.isUser,
                                message = msg.text,
                                isComplete = msg.isComplete
                            )
                        }
                        if (isAnswering) {
                            TypingIndicator(label = "Thinking about your question…")
                        }
                    }
                }
                FollowUpRow(
                    value = followUpInput,
                    onValueChange = { followUpInput = it },
                    onSend = {
                        controller.askFollowUp(followUpInput)
                        followUpInput = ""
                    },
                    onVoice = voice.toggle,
                    isListening = voice.isListening,
                    isGenerating = isAnswering,
                    onStop = { controller.stopAnalysis() }
                )
            }

            if (selectedUri == null && !isAnalyzing && historyEntries.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionTitle("Recent Analyses")
                    Text(
                        text = "View all (${historyEntries.size})",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = OpenFieldPrimaryBlue,
                            fontWeight = FontWeight.SemiBold
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showHistorySheet = true }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    historyEntries.take(4).forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = OpenFieldSecondaryBackground,
                            border = BorderStroke(1.dp, OpenFieldCardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    question = entry.question
                                    controller.restoreFromHistory(entry)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val thumb = entry.savedImagePath?.let { java.io.File(it) }?.takeIf { it.exists() }
                                if (thumb != null) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(thumb).crossfade(true).build(),
                                        contentDescription = entry.subject,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = entry.subject,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            color = OpenFieldNavyText
                                        ),
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = entry.question.ifBlank { entry.sections.whatISee },
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = OpenFieldSecondaryText,
                                            fontSize = 11.5.sp
                                        ),
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${entry.visionMode.displayName} · ${formatRelativeTime(entry.updatedAt)}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = OpenFieldSecondaryText.copy(alpha = 0.7f),
                                            fontSize = 10.5.sp
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showHistorySheet) {
        HistoryBottomSheet(
            title = "Image History",
            items = historyEntries.map { entry ->
                HistorySheetItem(
                    id = entry.id,
                    title = entry.subject,
                    subtitle = entry.question.ifBlank { entry.sections.whatISee },
                    badge = entry.visionMode.displayName,
                    timestampLabel = formatRelativeTime(entry.updatedAt),
                    thumbnailPath = entry.savedImagePath
                )
            },
            emptyMessage = "No image analyses saved yet.",
            onSelect = { item ->
                historyEntries.find { it.id == item.id }?.let { entry ->
                    question = entry.question
                    controller.restoreFromHistory(entry)
                }
            },
            onDelete = { item ->
                controller.deleteHistoryEntry(item.id)
            },
            onClearAll = {
                scope.launch { controller.clearHistory() }
            },
            onDismiss = { showHistorySheet = false }
        )
    }
}

@Composable
private fun ImagePreview(
    uri: Uri?,
    isBusy: Boolean,
    onPick: () -> Unit,
    onTakePhoto: () -> Unit,
    onRotate: () -> Unit,
    onCrop: (Float, Float, Float, Float) -> Unit,
    onRemove: () -> Unit
) {
    var showCropDialog by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (uri == null) 210.dp else 230.dp)
            .clip(CardShape)
            .background(if (uri == null) OpenFieldPrimaryBlueLight.copy(alpha = 0.5f) else OpenFieldSecondaryBackground),
        contentAlignment = Alignment.Center
    ) {
        if (uri == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "Select or Capture an Image",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Identify plants, diagnose machines, read diagrams",
                    style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 12.sp)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = OpenFieldBackground,
                        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isBusy, onClick = onTakePhoto)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(19.dp))
                            Text("Camera", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = OpenFieldNavyText)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = OpenFieldBackground,
                        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isBusy, onClick = onPick)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(19.dp))
                            Text("Gallery", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = OpenFieldNavyText)
                        }
                    }
                }
            }
        } else {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(uri).crossfade(true).build(),
                contentDescription = "Selected image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // On-device Gemma vision pill
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(OpenFieldSuccess)
                )
                Text(
                    text = "Vision Analysis • Ready",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    )
                )
            }
            if (!isBusy) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OverlayButton(Icons.Default.Crop, "Crop image", { showCropDialog = true })
                    OverlayButton(Icons.AutoMirrored.Filled.RotateRight, "Rotate 90 degrees", onRotate)
                    OverlayButton(Icons.Default.PhotoCamera, "Take photo", onTakePhoto)
                    OverlayButton(Icons.Default.SwapHoriz, "Choose photo", onPick)
                    OverlayButton(Icons.Default.Close, "Remove photo", onRemove)
                }
            }
        }
    }
    if (showCropDialog) {
        var leftFrac by remember { mutableStateOf(0.05f) }
        var topFrac by remember { mutableStateOf(0.05f) }
        var rightFrac by remember { mutableStateOf(0.95f) }
        var bottomFrac by remember { mutableStateOf(0.95f) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showCropDialog = false },
            title = { Text("Crop Image") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { leftFrac = 0.125f; topFrac = 0.125f; rightFrac = 0.875f; bottomFrac = 0.875f }) {
                            Text("Center 75%", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = { leftFrac = 0.2f; topFrac = 0.2f; rightFrac = 0.8f; bottomFrac = 0.8f }) {
                            Text("Center 60%", fontSize = 11.sp)
                        }
                    }
                    Text("Left: ${(leftFrac * 100).toInt()}% · Right: ${(rightFrac * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    androidx.compose.material3.Slider(value = leftFrac, onValueChange = { leftFrac = it.coerceAtMost(rightFrac - 0.15f) }, valueRange = 0f..0.8f)
                    androidx.compose.material3.Slider(value = rightFrac, onValueChange = { rightFrac = it.coerceAtLeast(leftFrac + 0.15f) }, valueRange = 0.2f..1f)
                    Text("Top: ${(topFrac * 100).toInt()}% · Bottom: ${(bottomFrac * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    androidx.compose.material3.Slider(value = topFrac, onValueChange = { topFrac = it.coerceAtMost(bottomFrac - 0.15f) }, valueRange = 0f..0.8f)
                    androidx.compose.material3.Slider(value = bottomFrac, onValueChange = { bottomFrac = it.coerceAtLeast(topFrac + 0.15f) }, valueRange = 0.2f..1f)
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showCropDialog = false
                    onCrop(leftFrac, topFrac, rightFrac, bottomFrac)
                }) { Text("Apply Crop") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showCropDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun OverlayButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.55f),
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun StreamingCard(rawText: String, onStop: () -> Unit) {
    Surface(
        shape = CardShape,
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = OpenFieldPrimaryBlue, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    "Looking at your image…",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                )
                Text(
                    "Stop",
                    style = MaterialTheme.typography.bodyMedium.copy(color = OpenFieldPrimaryBlue, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onStop)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            if (rawText.isBlank()) {
                TypingIndicator(label = "Reading the picture — the first words can take a few seconds.")
            } else {
                MarkdownContent(text = rawText)
            }
        }
    }
}

@Composable
private fun AnalysisResult(
    s: ImageAnalysisSections,
    isSpeaking: Boolean = false,
    onSpeakToggle: () -> Unit = {}
) {
    Surface(
        shape = CardShape,
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OpenFieldLogo(size = 32.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "IDENTIFIED SUBJECT",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = OpenFieldPrimaryBlue,
                                fontSize = 10.5.sp,
                                letterSpacing = 0.5.sp
                            )
                        )
                        Text(
                            text = Markdown.stripInline(s.subject),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = OpenFieldNavyText,
                                fontSize = 17.sp
                            )
                        )
                    }
                }

                IconButton(onClick = onSpeakToggle) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (isSpeaking) "Stop voice" else "Read analysis aloud",
                        tint = if (isSpeaking) OpenFieldPrimaryBlue else OpenFieldSecondaryText
                    )
                }
            }

            if (!s.possibleIdentification.isNullOrBlank()) {
                ResultSection("Identification", s.possibleIdentification)
            }
            if (s.whatISee.isNotBlank()) {
                ResultSection("Visual Observations", s.whatISee)
            }
            if (s.importantDetails.isNotEmpty()) {
                ResultSection("Key Details", s.importantDetails.joinToString("\n") { "• $it" })
            }
            if (s.explanation.isNotBlank()) {
                ResultSection("Explanation & Context", s.explanation)
            }
            if (s.suggestedNextSteps.isNotEmpty()) {
                ResultSection("Recommended Next Steps", s.suggestedNextSteps.mapIndexed { i, step -> "${i + 1}. $step" }.joinToString("\n"))
            }
        }
    }

    val advisory = s.uncertaintyAndLimitations
        ?: "Note: Some similar plants, objects or components can be hazardous or misleading. Use this for general identification only."
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = OpenFieldWarningBg,
        border = BorderStroke(1.dp, OpenFieldWarningBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = OpenFieldWarningIcon,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = Markdown.toPlainText(advisory).replace("\n", " "),
                style = MaterialTheme.typography.bodySmall.copy(
                    color = OpenFieldWarningText,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            )
        }
    }
}

@Composable
private fun ResultSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldSecondaryText, fontSize = 13.sp)
        )
        MarkdownContent(text = body)
    }
}

@Composable
private fun FollowUpRow(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onVoice: () -> Unit,
    isListening: Boolean,
    isGenerating: Boolean,
    onStop: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OpenFieldSecondaryBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = {
                    Text(
                        "Ask a follow-up question…",
                        color = OpenFieldSecondaryText.copy(alpha = 0.6f),
                        fontSize = 13.sp
                    )
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = OpenFieldPrimaryBlue,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = OpenFieldBackground,
                    unfocusedContainerColor = OpenFieldBackground
                )
            )
            IconButton(onClick = onVoice) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = if (isListening) "Stop listening" else "Voice input",
                    tint = if (isListening) OpenFieldPrimaryBlue else OpenFieldSecondaryText,
                    modifier = Modifier.size(22.dp)
                )
            }
            Box(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isGenerating || value.isNotBlank()) OpenFieldPrimaryBlue
                        else OpenFieldCardBorder
                    )
                    .clickable(enabled = isGenerating || value.isNotBlank()) {
                        if (isGenerating) onStop() else onSend()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isGenerating) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                    contentDescription = if (isGenerating) "Stop" else "Send",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ResultAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.height(48.dp),
        border = BorderStroke(1.dp, if (highlighted) OpenFieldPrimaryBlue else OpenFieldCardBorder)
    ) {
        Icon(icon, contentDescription = null, tint = if (highlighted) OpenFieldPrimaryBlue else OpenFieldNavyText, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(label, color = if (highlighted) OpenFieldPrimaryBlue else OpenFieldNavyText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}
