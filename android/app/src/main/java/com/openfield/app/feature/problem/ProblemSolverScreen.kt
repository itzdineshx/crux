package com.openfield.app.feature.problem

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.openfield.app.core.components.ActiveContextBanner
import com.openfield.app.core.components.AnswerOptionRow
import com.openfield.app.core.components.GeneratingCard
import com.openfield.app.core.components.HistoryActionButton
import com.openfield.app.core.components.HistoryBottomSheet
import com.openfield.app.core.components.HistorySheetItem
import com.openfield.app.core.components.formatRelativeTime
import com.openfield.app.core.components.InlineErrorCard
import com.openfield.app.core.components.InlineMarkdown
import com.openfield.app.core.components.MarkdownContent
import com.openfield.app.core.components.OptionState
import com.openfield.app.core.components.PrimaryButton
import com.openfield.app.core.components.ScreenTopBar
import com.openfield.app.core.components.SectionTitle
import com.openfield.app.core.components.SuggestionChips
import com.openfield.app.core.text.Markdown
import com.openfield.app.core.theme.CardShape
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldError
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldSuccess
import com.openfield.app.core.theme.OpenFieldSuccessBg
import com.openfield.app.core.theme.OpenFieldWarning
import com.openfield.app.core.theme.OpenFieldWarningBg
import com.openfield.app.data.local.entity.TroubleshootSessionEntity
import com.openfield.app.data.repository.OpenFieldRepository
import com.openfield.app.feature.ai.context.SharedContextHandoff
import com.openfield.app.feature.ai.controller.TroubleshootingUiState
import com.openfield.app.feature.ai.mode.DiagnosticAssessment
import com.openfield.app.feature.ai.mode.DiagnosticStepHistory
import com.openfield.app.feature.ai.mode.StepImageInspection
import com.openfield.app.feature.voice.SpeechSynthesisManager

private val exampleProblems = listOf(
    "Phone won't charge",
    "Wi-Fi keeps disconnecting",
    "Laptop is overheating",
    "Car engine clicks but won't start"
)

@Composable
fun ProblemSolverScreen(
    onNavigateBack: () -> Unit,
    onNavigateToWriter: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    repository: OpenFieldRepository = OpenFieldRepository.getInstance()
) {
    val context = LocalContext.current
    val speechManager = remember { SpeechSynthesisManager(context) }
    val isSpeaking by speechManager.isSpeaking.collectAsState()
    DisposableEffect(Unit) {
        onDispose { speechManager.release() }
    }

    val controller = repository.troubleshootingController
    val uiState by controller.uiState.collectAsState()
    val history by controller.history.collectAsState()
    val selectedImageUri by controller.selectedImageUri.collectAsState()
    val savedSessions by controller.savedSessions.collectAsState()
    val problem by controller.problemDescription.collectAsState()

    var problemInput by remember { mutableStateOf("") }
    var activeHandoff by remember { mutableStateOf<SharedContextHandoff?>(null) }
    val scrollState = rememberScrollState()

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) controller.setImage(context, uri)
    }

    var stepCameraPhotoUri by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Uri?>(null) }
    var showHistorySheet by remember { mutableStateOf(false) }
    val stepTakePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val photoUri = stepCameraPhotoUri
        if (success && photoUri != null) {
            controller.attachStepImage(context, photoUri)
        }
    }
    val stepPickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            controller.attachStepImage(context, uri)
        }
    }
    val onTakeStepPhoto = {
        try {
            val photoFile = java.io.File(context.cacheDir, "step_cam_${System.currentTimeMillis()}.jpg")
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            stepCameraPhotoUri = uri
            stepTakePhotoLauncher.launch(uri)
        } catch (e: Exception) {
            android.widget.Toast.makeText(context, "Could not open camera: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val onPickStepPhoto = {
        stepPickImageLauncher.launch("image/*")
    }

    LaunchedEffect(Unit) {
        val handoff = repository.sharedContextManager.consumePendingHandoff()
            ?: repository.sharedContextManager.restoreLatestActiveHandoff()
        if (handoff != null && handoff.targetWorkspace == "PROBLEM_SOLVER") {
            activeHandoff = handoff
            if (!handoff.textSnippet.isNullOrBlank()) {
                problemInput = handoff.textSnippet
            }
            if (handoff.imagePath != null) {
                try {
                    controller.setImage(context, Uri.parse(handoff.imagePath))
                } catch (e: Exception) {
                    // Ignore parse error
                }
            }
        }
    }

    LaunchedEffect(uiState::class) { scrollState.animateScrollTo(0) }

    val activeAssessment = when (val s = uiState) {
        is TroubleshootingUiState.DiagnosticStep -> s.assessment
        is TroubleshootingUiState.Resolution -> s.assessment
        else -> null
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = "Solve a Problem",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                actions = {
                    if (activeAssessment != null) {
                        IconButton(onClick = {
                            if (isSpeaking) {
                                speechManager.stop()
                            } else {
                                val stepText = buildString {
                                    append("Step ${activeAssessment.currentStepNumber}. ")
                                    append(activeAssessment.question)
                                    activeAssessment.explanation?.let { append(". $it") }
                                    activeAssessment.recommendedSolution?.let { append(". Recommended solution: $it") }
                                }
                                speechManager.speak(stepText)
                            }
                        }) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = if (isSpeaking) "Stop voice" else "Read step aloud",
                                tint = if (isSpeaking) OpenFieldPrimaryBlue else OpenFieldNavyText
                            )
                        }
                    }
                    if (activeAssessment != null) {
                        IconButton(onClick = {
                            val md = buildString {
                                appendLine("# Troubleshooting: ${problem.ifBlank { activeAssessment.category }}")
                                appendLine()
                                if (history.isNotEmpty()) {
                                    appendLine("## Steps Taken")
                                    history.forEachIndexed { idx, h ->
                                        appendLine("${idx + 1}. **${h.question}** → ${h.selectedOptionText}")
                                    }
                                    appendLine()
                                }
                                appendLine("## Current Finding (Step ${activeAssessment.currentStepNumber})")
                                appendLine(activeAssessment.question)
                                activeAssessment.likelyCause?.let {
                                    appendLine()
                                    appendLine("**Likely cause:** $it")
                                }
                                activeAssessment.recommendedSolution?.let {
                                    appendLine()
                                    appendLine("**Recommended action:** $it")
                                }
                                appendLine()
                                appendLine("---")
                                appendLine("_Exported offline from CRUX_")
                            }
                            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, md)
                            }
                            context.startActivity(android.content.Intent.createChooser(shareIntent, "Share Report"))
                        }) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share diagnostic report",
                                tint = OpenFieldNavyText
                            )
                        }
                    }
                    HistoryActionButton(
                        count = savedSessions.size,
                        onClick = { showHistorySheet = true },
                        contentDescription = "Troubleshooting history"
                    )
                    if (uiState !is TroubleshootingUiState.Idle) {
                        IconButton(onClick = {
                            speechManager.stop()
                            controller.reset()
                            problemInput = ""
                        }) {
                            Icon(imageVector = Icons.Default.Refresh, contentDescription = "Start over")
                        }
                    }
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
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            activeHandoff?.let { handoff ->
                ActiveContextBanner(
                    handoff = handoff,
                    onDismiss = {
                        repository.sharedContextManager.clearPendingHandoff()
                        activeHandoff = null
                    }
                )
            }

            if (uiState !is TroubleshootingUiState.Idle && problem.isNotBlank()) {
                ProblemSummary(problem)
            }

            when (val state = uiState) {
                is TroubleshootingUiState.Idle -> IdleContent(
                    problemInput = problemInput,
                    onProblemChange = { problemInput = it },
                    hasPhoto = selectedImageUri != null,
                    onAttachPhoto = { imagePickerLauncher.launch("image/*") },
                    onRemovePhoto = { controller.removeImage() },
                    onStart = { controller.startTroubleshooting(problemInput) },
                    savedSessions = savedSessions,
                    onResume = { controller.resumeSession(it) },
                    onDelete = { controller.deleteSession(it) }
                )

                is TroubleshootingUiState.Generating -> GeneratingCard(
                    message = state.stepMessage,
                    detail = "Working out the most useful next check — this can take up to a minute on device.",
                    onStop = { controller.cancelGeneration() }
                )

                is TroubleshootingUiState.DiagnosticStep -> StepContent(
                    assessment = state.assessment,
                    selectedOptionId = state.selectedOptionId,
                    history = history,
                    stepImageUri = state.stepImageUri,
                    isInspectingImage = state.isInspectingImage,
                    imageInspectionResult = state.imageInspectionResult,
                    onAttachPhoto = onPickStepPhoto,
                    onTakePhoto = onTakeStepPhoto,
                    onRemovePhoto = { controller.removeStepImage() },
                    onSelect = { controller.selectOption(it) },
                    onNext = { controller.submitAnswerAndProceed() },
                    onCustomAnswer = { controller.submitCustomAnswer(it) }
                )

                is TroubleshootingUiState.Resolution -> ResolutionContent(
                    assessment = state.assessment,
                    didFixWork = state.didFixWork,
                    onVerify = { controller.verifySolution(it) },
                    onExploreAlternatives = { controller.exploreAlternativeCauses() },
                    onNewProblem = {
                        controller.reset()
                        problemInput = ""
                    },
                    onNavigateToWriter = onNavigateToWriter,
                    problemTitle = problem,
                    history = history
                )

                is TroubleshootingUiState.Error -> InlineErrorCard(
                    title = "This step didn't work",
                    message = state.message,
                    retryLabel = "Retry step",
                    onRetry = if (state.canRetry) ({ controller.retryLastStep() }) else null
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showHistorySheet) {
        HistoryBottomSheet(
            title = "Troubleshooting History",
            items = savedSessions.map { session ->
                val statusBadge = if (session.isResolved) "Resolved" else "Step ${session.currentStepNumber}"
                HistorySheetItem(
                    id = session.id,
                    title = session.problem,
                    subtitle = session.category,
                    badge = statusBadge,
                    timestampLabel = formatRelativeTime(session.updatedAt)
                )
            },
            emptyMessage = "No troubleshooting sessions yet.",
            onSelect = { item ->
                savedSessions.find { it.id == item.id }?.let { session ->
                    speechManager.stop()
                    controller.resumeSession(session)
                }
            },
            onDelete = { item ->
                controller.deleteSession(item.id)
            },
            onDismiss = { showHistorySheet = false }
        )
    }
}

@Composable
private fun ProblemSummary(problem: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = OpenFieldPrimaryBlueLight,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = "Your problem",
                style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldPrimaryBlue, fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = problem,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.copy(color = OpenFieldNavyText, fontSize = 14.sp)
            )
        }
    }
}

@Composable
private fun IdleContent(
    problemInput: String,
    onProblemChange: (String) -> Unit,
    hasPhoto: Boolean,
    onAttachPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onStart: () -> Unit,
    savedSessions: List<TroubleshootSessionEntity>,
    onResume: (TroubleshootSessionEntity) -> Unit,
    onDelete: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("What is the problem you're facing?")
        OutlinedTextField(
            value = problemInput,
            onValueChange = onProblemChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 110.dp),
            shape = RoundedCornerShape(14.dp),
            placeholder = {
                Text(
                    text = "Describe what's happening, e.g. \"My laptop shows a blue screen after an update\"",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, color = OpenFieldSecondaryText.copy(alpha = 0.7f))
                )
            },
            colors = fieldColors()
        )
        SuggestionChips(suggestions = exampleProblems, onClick = onProblemChange)

        if (hasPhoto) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = OpenFieldPrimaryBlueLight,
                border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Photo attached", color = OpenFieldPrimaryBlue, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Remove photo",
                        tint = OpenFieldError,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable(onClick = onRemovePhoto)
                    )
                }
            }
        } else {
            OutlinedButton(
                onClick = onAttachPhoto,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, OpenFieldCardBorder)
            ) {
                Icon(Icons.Default.AddAPhoto, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add a photo (optional)", color = OpenFieldNavyText, fontSize = 13.sp)
            }
        }

        PrimaryButton(
            text = "Start troubleshooting",
            onClick = onStart,
            leadingIcon = Icons.Default.PlayArrow,
            enabled = problemInput.isNotBlank()
        )

        if (savedSessions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            SectionTitle("Recent sessions")
            savedSessions.take(5).forEach { session ->
                Surface(
                    shape = CardShape,
                    color = OpenFieldBackground,
                    border = BorderStroke(1.dp, OpenFieldCardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CardShape)
                        .clickable { onResume(session) }
                ) {
                    Row(modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (session.isResolved) Icons.Default.CheckCircle else Icons.Default.Build,
                            contentDescription = null,
                            tint = if (session.isResolved) OpenFieldSuccess else OpenFieldPrimaryBlue,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.problem,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                            )
                            Text(
                                text = "${session.category} • ${if (session.isResolved) "Resolved" else "Step ${session.currentStepNumber} — tap to continue"}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, color = OpenFieldSecondaryText)
                            )
                        }
                        IconButton(onClick = { onDelete(session.id) }) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = "Delete session",
                                tint = OpenFieldSecondaryText.copy(alpha = 0.6f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepContent(
    assessment: DiagnosticAssessment,
    selectedOptionId: String?,
    history: List<DiagnosticStepHistory>,
    stepImageUri: Uri? = null,
    isInspectingImage: Boolean = false,
    imageInspectionResult: StepImageInspection? = null,
    onAttachPhoto: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onRemovePhoto: () -> Unit = {},
    onSelect: (String) -> Unit,
    onNext: () -> Unit,
    onCustomAnswer: (String) -> Unit
) {
    var otherSelected by remember(assessment) { mutableStateOf(false) }
    var otherText by remember(assessment) { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StepProgress(assessment.currentStepNumber, assessment.totalEstimatedSteps, assessment.category)

        if (assessment.isEscalationNeeded) {
            Notice(
                title = "Get professional help",
                text = assessment.escalationReason
                    ?: "This involves high-risk components. Switch off power or stop using the device and contact a qualified technician."
            )
        } else if (!assessment.safetyNotice.isNullOrBlank()) {
            Notice(title = "Safety first", text = assessment.safetyNotice)
        }

        InlineMarkdown(
            text = assessment.question,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                lineHeight = 24.sp,
                color = OpenFieldNavyText
            )
        )
        if (!assessment.explanation.isNullOrBlank()) {
            MarkdownContent(
                text = assessment.explanation,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 20.sp, color = OpenFieldSecondaryText)
            )
        }

        // In-Step Diagnostic Photo Inspection
        StepPhotoInspectionSection(
            stepImageUri = stepImageUri,
            isInspecting = isInspectingImage,
            inspection = imageInspectionResult,
            onAttachPhoto = onAttachPhoto,
            onTakePhoto = onTakePhoto,
            onRemovePhoto = onRemovePhoto
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            assessment.options.forEach { option ->
                val isRecommended = imageInspectionResult?.recommendedOptionId == option.id
                AnswerOptionRow(
                    text = option.text,
                    state = if (!otherSelected && selectedOptionId == option.id) OptionState.SELECTED else OptionState.DEFAULT,
                    badge = if (isRecommended) "★ Suggested from photo" else null,
                    onClick = {
                        otherSelected = false
                        onSelect(option.id)
                    }
                )
            }
            AnswerOptionRow(
                text = "Something else",
                state = if (otherSelected) OptionState.SELECTED else OptionState.DEFAULT,
                onClick = { otherSelected = true }
            )
            if (otherSelected) {
                OutlinedTextField(
                    value = otherText,
                    onValueChange = { otherText = it },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    placeholder = { Text("Describe what you see or hear…", color = OpenFieldSecondaryText.copy(alpha = 0.7f)) },
                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = OpenFieldSecondaryText) },
                    colors = fieldColors()
                )
            }
        }

        PrimaryButton(
            text = "Next",
            onClick = { if (otherSelected) onCustomAnswer(otherText) else onNext() },
            trailingIcon = Icons.AutoMirrored.Filled.ArrowForward,
            enabled = if (otherSelected) otherText.isNotBlank() else selectedOptionId != null
        )

        if (history.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            HistoryList(history)
        }
    }
}

@Composable
private fun StepPhotoInspectionSection(
    stepImageUri: Uri?,
    isInspecting: Boolean,
    inspection: StepImageInspection?,
    onAttachPhoto: () -> Unit,
    onTakePhoto: () -> Unit,
    onRemovePhoto: () -> Unit
) {
    if (stepImageUri == null) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = OpenFieldPrimaryBlueLight.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = null,
                        tint = OpenFieldPrimaryBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Inspect component with photo",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                        )
                        Text(
                            text = "Gemma will inspect the photo and suggest an option",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, color = OpenFieldSecondaryText)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = OpenFieldBackground,
                        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onTakePhoto)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = "Camera", tint = OpenFieldPrimaryBlue, modifier = Modifier.size(13.dp))
                            Text("Camera", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = OpenFieldBackground,
                        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onAttachPhoto)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = "Gallery", tint = OpenFieldPrimaryBlue, modifier = Modifier.size(13.dp))
                            Text("Gallery", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                        }
                    }
                }
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = OpenFieldBackground,
            border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current).data(stepImageUri).crossfade(true).build(),
                                contentDescription = "Step photo inspection",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isInspecting) OpenFieldPrimaryBlue else OpenFieldSuccess)
                                )
                                Text(
                                    text = if (isInspecting) "Inspecting Component…" else "Visual Inspection Complete",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = if (isInspecting) OpenFieldPrimaryBlue else OpenFieldSuccess,
                                        fontSize = 11.5.sp
                                    )
                                )
                            }
                            Text(
                                text = if (isInspecting) "Analyzing physical condition with on-device vision" else "Inspection grounded on this photo",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, color = OpenFieldSecondaryText)
                            )
                        }
                    }

                    IconButton(onClick = onRemovePhoto, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Remove photo", tint = OpenFieldError, modifier = Modifier.size(18.dp))
                    }
                }

                if (isInspecting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        CircularProgressIndicator(
                            color = OpenFieldPrimaryBlue,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Gemma is visually evaluating this check...",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                color = OpenFieldPrimaryBlue,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                } else if (inspection != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = OpenFieldPrimaryBlueLight,
                        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "GEMMA OBSERVATION",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = OpenFieldPrimaryBlue,
                                        fontSize = 10.5.sp,
                                        letterSpacing = 0.5.sp
                                    )
                                )
                                if (inspection.recommendedOptionId != null) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = OpenFieldPrimaryBlue,
                                        modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                    ) {
                                        Text(
                                            text = "Suggested: Option ${inspection.recommendedOptionId}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.5.sp
                                            ),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = inspection.observation,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = OpenFieldNavyText
                                )
                            )
                            if (inspection.caution != null) {
                                Text(
                                    text = "Caution: ${inspection.caution}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.5.sp,
                                        color = OpenFieldError,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepProgress(step: Int, total: Int, category: String) {
    val maxSteps = total.coerceIn(1, 6)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = OpenFieldPrimaryBlue.copy(alpha = 0.12f)
            ) {
                Text(
                    text = "STEP $step OF $total",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = OpenFieldPrimaryBlue,
                        letterSpacing = 0.5.sp
                    ),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Text(
                text = category,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = OpenFieldSecondaryText,
                    fontWeight = FontWeight.Medium
                )
            )
        }

        // Stepper dots & connecting segments
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in 1..maxSteps) {
                val isCompleted = i < step
                val isCurrent = i == step
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isCompleted -> OpenFieldSuccess
                                isCurrent -> OpenFieldPrimaryBlue
                                else -> OpenFieldSecondaryBackground
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                isCompleted -> OpenFieldSuccess
                                isCurrent -> OpenFieldPrimaryBlue
                                else -> OpenFieldCardBorder
                            },
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCompleted) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                    } else {
                        Text(
                            text = "$i",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (isCurrent) Color.White else OpenFieldSecondaryText,
                                fontSize = 10.sp
                            )
                        )
                    }
                }

                if (i < maxSteps) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.5.dp)
                            .background(
                                if (i < step) OpenFieldSuccess else OpenFieldCardBorder
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun Notice(title: String, text: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = OpenFieldWarningBg,
        border = BorderStroke(1.dp, OpenFieldWarning.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = OpenFieldWarning, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldWarning))
                InlineMarkdown(
                    text = text,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp, color = OpenFieldNavyText)
                )
            }
        }
    }
}

@Composable
private fun HistoryList(history: List<DiagnosticStepHistory>) {
    var isExpanded by remember { mutableStateOf(false) }
    Surface(
        shape = CardShape,
        color = OpenFieldSecondaryBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = OpenFieldSuccess,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Your answers so far (${history.size})",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = OpenFieldNavyText
                        )
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = OpenFieldSecondaryText,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    history.forEachIndexed { idx, item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Surface(
                                shape = CircleShape,
                                color = OpenFieldPrimaryBlueLight,
                                modifier = Modifier.size(18.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OpenFieldPrimaryBlue
                                        )
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                if (item.question.isNotBlank()) {
                                    Text(
                                        text = Markdown.stripInline(item.question),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 12.sp)
                                    )
                                }
                                Text(
                                    text = Markdown.stripInline(item.selectedOptionText),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = OpenFieldNavyText,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResolutionContent(
    assessment: DiagnosticAssessment,
    didFixWork: Boolean?,
    onVerify: (Boolean) -> Unit,
    onExploreAlternatives: () -> Unit,
    onNewProblem: () -> Unit,
    onNavigateToWriter: (() -> Unit)? = null,
    problemTitle: String = "",
    history: List<DiagnosticStepHistory> = emptyList()
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = CardShape,
            color = OpenFieldSuccessBg,
            border = BorderStroke(1.dp, OpenFieldSuccess.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = OpenFieldSuccess, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        "Here's what's likely going on",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = OpenFieldSuccess)
                    )
                    Text(
                        assessment.category,
                        style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText)
                    )
                }
            }
        }

        if (!assessment.safetyNotice.isNullOrBlank()) {
            Notice(title = "Safety first", text = assessment.safetyNotice)
        }

        if (!assessment.likelyCause.isNullOrBlank()) {
            SectionTitle("Likely cause")
            MarkdownContent(text = assessment.likelyCause)
        }

        if (!assessment.recommendedSolution.isNullOrBlank()) {
            SectionTitle("How to fix it")
            MarkdownContent(text = assessment.recommendedSolution)
        }

        Surface(
            shape = CardShape,
            color = OpenFieldSecondaryBackground,
            border = BorderStroke(1.dp, OpenFieldCardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Did this fix the problem?",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                )
                when (didFixWork) {
                    null -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onVerify(true) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, OpenFieldSuccess)
                        ) { Text("Yes, it's fixed", color = OpenFieldSuccess, fontWeight = FontWeight.SemiBold) }
                        OutlinedButton(
                            onClick = { onVerify(false) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, OpenFieldError)
                        ) { Text("No, not yet", color = OpenFieldError, fontWeight = FontWeight.SemiBold) }
                    }
                    true -> Text(
                        "Great! This session is saved in your recent sessions.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = OpenFieldSuccess, fontWeight = FontWeight.Medium)
                    )
                    false -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Let's look at other possible causes.",
                            style = MaterialTheme.typography.bodyMedium.copy(color = OpenFieldNavyText)
                        )
                        PrimaryButton(text = "Try other causes", onClick = onExploreAlternatives, leadingIcon = Icons.Default.Search)
                    }
                }
            }
        }

        var taskAdded by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val repo = remember { OpenFieldRepository.getInstance() }

        if (!assessment.recommendedSolution.isNullOrBlank()) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        repo.createTask(
                            title = "Fix: ${assessment.category.ifBlank { "Device Issue" }}",
                            description = assessment.recommendedSolution.take(120),
                            priority = "HIGH",
                            subtaskTitles = listOfNotNull(
                                assessment.safetyNotice?.let { "Safety: $it" },
                                "Apply solution: ${assessment.recommendedSolution.take(60)}",
                                "Verify operational status"
                            )
                        )
                        taskAdded = true
                    }
                },
                enabled = !taskAdded,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (taskAdded) OpenFieldSuccess else OpenFieldPrimaryBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = if (taskAdded) Icons.Default.CheckCircle else Icons.Default.Build,
                    contentDescription = null,
                    tint = if (taskAdded) OpenFieldSuccess else OpenFieldPrimaryBlue,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (taskAdded) "Added to Tasks" else "Add to Maintenance Tasks",
                    color = if (taskAdded) OpenFieldSuccess else OpenFieldPrimaryBlue,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        var exportedToWriter by remember { mutableStateOf(false) }
        OutlinedButton(
            onClick = {
                val title = problemTitle.ifBlank { assessment.category.ifBlank { "Diagnostic Issue" } }
                val report = buildString {
                    append("# Service Report: $title\n\n")
                    append("**Category:** ${assessment.category}\n\n")
                    if (!assessment.likelyCause.isNullOrBlank()) {
                        append("### Likely Cause\n${assessment.likelyCause}\n\n")
                    }
                    if (!assessment.recommendedSolution.isNullOrBlank()) {
                        append("### Recommended Action\n${assessment.recommendedSolution}\n\n")
                    }
                    if (!assessment.safetyNotice.isNullOrBlank()) {
                        append("### Safety Notice\n${assessment.safetyNotice}\n\n")
                    }
                    if (history.isNotEmpty()) {
                        append("### Diagnostic Steps Performed\n")
                        history.forEachIndexed { i, h ->
                            append("${i + 1}. **${h.question}** -> ${h.selectedOptionText}\n")
                        }
                    }
                }
                repo.sharedContextManager.handoffTroubleshootToWriter(title, report)
                exportedToWriter = true
                onNavigateToWriter?.invoke()
            },
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, if (exportedToWriter) OpenFieldSuccess else OpenFieldPrimaryBlue),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(
                imageVector = if (exportedToWriter) Icons.Default.CheckCircle else Icons.Default.Edit,
                contentDescription = null,
                tint = if (exportedToWriter) OpenFieldSuccess else OpenFieldPrimaryBlue,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (exportedToWriter) "Exported to Writer" else "Export Service Report to Writer",
                color = if (exportedToWriter) OpenFieldSuccess else OpenFieldPrimaryBlue,
                fontWeight = FontWeight.SemiBold
            )
        }

        OutlinedButton(
            onClick = onNewProblem,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, OpenFieldCardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null, tint = OpenFieldNavyText, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Solve another problem", color = OpenFieldNavyText, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = OpenFieldPrimaryBlue,
    unfocusedBorderColor = OpenFieldCardBorder,
    focusedContainerColor = OpenFieldBackground,
    unfocusedContainerColor = OpenFieldBackground
)
