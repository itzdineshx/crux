package com.openfield.app.core.components

import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import com.openfield.app.feature.ai.mode.LearningLevel
import com.openfield.app.feature.ai.mode.LessonMarkupParser
import com.openfield.app.feature.document.rag.CitationValidationResult
import com.openfield.app.feature.learn.DynamicLessonRenderer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.openfield.app.core.text.Markdown
import com.openfield.app.core.theme.BubbleShapeUser
import com.openfield.app.feature.ai.mode.StructuredOutputParser
import com.openfield.app.feature.ai.mode.LenientJson
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldError
import com.openfield.app.core.theme.OpenFieldErrorBg
import com.openfield.app.core.theme.OpenFieldMutedText
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimary
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueBorder
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldSuccess
import com.openfield.app.core.theme.OpenFieldSuccessBg
import com.openfield.app.core.theme.OpenFieldWarning
import com.openfield.app.core.theme.OpenFieldWarningBg
import com.openfield.app.core.theme.OpenFieldUserBubbleBg
import com.openfield.app.core.theme.OpenFieldUserBubbleText
import com.openfield.app.core.theme.LocalCruxPalette

data class StepItem(
    val number: Int,
    val text: String
)

@Composable
fun ChatMessageBubble(
    isUser: Boolean,
    message: String,
    modifier: Modifier = Modifier,
    timestamp: String? = null,
    steps: List<StepItem> = emptyList(),
    imageUri: Any? = null,
    sourcePage: String? = null,
    citationValidation: CitationValidationResult? = null,
    isComplete: Boolean = true,
    generationStatus: String? = null,
    mode: String? = null,
    pendingLabel: String = "Thinking…",
    onSourceClick: (() -> Unit)? = null,
    onSpeakClick: (() -> Unit)? = null,
    isSpeaking: Boolean = false,
    onSaveClick: (() -> Unit)? = null,
    isSaved: Boolean = false,
    onShareClick: (() -> Unit)? = null,
    onOpenInStudio: ((String) -> Unit)? = null,
    onCreateChecklist: ((String) -> Unit)? = null,
    onAskQuiz: ((String) -> Unit)? = null,
    onTranslate: ((String) -> Unit)? = null,
    onFollowUpAction: ((String) -> Unit)? = null,
    onEditClick: (() -> Unit)? = null,
    onEditPrompt: ((String) -> Unit)? = null,
    version: Int = 1,
    totalVersions: Int = 1,
    onPrevVersion: (() -> Unit)? = null,
    onNextVersion: (() -> Unit)? = null
) {
    if (isUser) {
        UserMessage(
            message = message,
            imageUri = imageUri,
            timestamp = timestamp,
            modifier = modifier,
            onEditClick = onEditClick,
            onEditPrompt = onEditPrompt,
            version = version,
            totalVersions = totalVersions,
            onPrevVersion = onPrevVersion,
            onNextVersion = onNextVersion
        )
    } else {
        AssistantMessage(
            message = message,
            modifier = modifier,
            timestamp = timestamp,
            steps = steps,
            imageUri = imageUri,
            sourcePage = sourcePage,
            citationValidation = citationValidation,
            isComplete = isComplete,
            generationStatus = generationStatus,
            mode = mode,
            pendingLabel = pendingLabel,
            onSourceClick = onSourceClick,
            onSpeakClick = onSpeakClick,
            isSpeaking = isSpeaking,
            onSaveClick = onSaveClick,
            isSaved = isSaved,
            onShareClick = onShareClick,
            onOpenInStudio = onOpenInStudio,
            onCreateChecklist = onCreateChecklist,
            onAskQuiz = onAskQuiz,
            onTranslate = onTranslate,
            onFollowUpAction = onFollowUpAction,
            version = version,
            totalVersions = totalVersions,
            onPrevVersion = onPrevVersion,
            onNextVersion = onNextVersion
        )
    }
}

@Composable
private fun UserMessage(
    message: String,
    imageUri: Any?,
    timestamp: String?,
    modifier: Modifier,
    onEditClick: (() -> Unit)? = null,
    onEditPrompt: ((String) -> Unit)? = null,
    version: Int = 1,
    totalVersions: Int = 1,
    onPrevVersion: (() -> Unit)? = null,
    onNextVersion: (() -> Unit)? = null
) {
    var isEditing by remember { mutableStateOf(false) }
    var editInput by remember(message) { mutableStateOf(message) }
    val focusRequester = remember { FocusRequester() }
    val isDark = LocalCruxPalette.current.isDark

    LaunchedEffect(isEditing) {
        if (isEditing) {
            editInput = message
            try {
                focusRequester.requestFocus()
            } catch (e: Exception) {
                // Ignore if not attached yet
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.End
    ) {
        if (isEditing) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = OpenFieldUserBubbleBg,
                border = BorderStroke(1.5.dp, OpenFieldPrimaryBlue),
                modifier = Modifier
                    .fillMaxWidth(0.95f)
                    .padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                tint = OpenFieldPrimaryBlue,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Edit Prompt",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = OpenFieldPrimaryBlue,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            )
                        }
                        Text(
                            text = "Branches conversation",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = OpenFieldMutedText,
                                fontSize = 10.5.sp
                            )
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isDark) Color(0xFF1E1E22) else Color(0xFFF7F7F9),
                        border = BorderStroke(1.dp, if (isDark) Color(0xFF333338) else Color(0xFFE4E4E8)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        BasicTextField(
                            value = editInput,
                            onValueChange = { editInput = it },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                color = OpenFieldUserBubbleText
                            ),
                            cursorBrush = SolidColor(OpenFieldPrimaryBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                                .padding(12.dp)
                                .focusRequester(focusRequester)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                editInput = message
                                isEditing = false
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Transparent
                        ) {
                            Text(
                                text = "Cancel",
                                color = OpenFieldSecondaryText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            onClick = {
                                if (editInput.isNotBlank()) {
                                    isEditing = false
                                    if (onEditPrompt != null) {
                                        onEditPrompt(editInput.trim())
                                    } else {
                                        onEditClick?.invoke()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = OpenFieldPrimaryBlue
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "Send",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Send",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Surface(
                shape = BubbleShapeUser,
                color = OpenFieldUserBubbleBg,
                border = BorderStroke(1.dp, if (isDark) Color(0xFF38383D) else OpenFieldPrimaryBlueBorder.copy(alpha = 0.45f)),
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clickable(
                        enabled = onEditPrompt != null || onEditClick != null,
                        onClick = {
                            isEditing = true
                            onEditClick?.invoke()
                        }
                    )
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                    if (imageUri != null) {
                        AttachmentImage(imageUri)
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (message.isNotBlank()) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = OpenFieldUserBubbleText
                            )
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.padding(top = 3.dp, end = 2.dp)
            ) {
                if (totalVersions > 1) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        IconButton(
                            onClick = { onPrevVersion?.invoke() },
                            enabled = version > 1,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Previous version",
                                tint = if (version > 1) (if (isDark) Color(0xFFE2E2E8) else OpenFieldNavyText) else OpenFieldMutedText.copy(alpha = 0.35f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        Text(
                            text = "$version/$totalVersions",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFFE2E2E8) else OpenFieldNavyText
                            )
                        )
                        IconButton(
                            onClick = { onNextVersion?.invoke() },
                            enabled = version < totalVersions,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Next version",
                                tint = if (version < totalVersions) (if (isDark) Color(0xFFE2E2E8) else OpenFieldNavyText) else OpenFieldMutedText.copy(alpha = 0.35f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
                if (onEditPrompt != null || onEditClick != null) {
                    Surface(
                        onClick = {
                            isEditing = true
                            onEditClick?.invoke()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDark) Color(0xFF2C2C30) else Color(0xFFF0F0F3),
                        border = BorderStroke(0.8.dp, if (isDark) Color(0xFF3E3E44) else Color(0xFFE2E2E6)),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit prompt",
                                tint = OpenFieldPrimaryBlue,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Edit",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    color = OpenFieldPrimaryBlue,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }
                if (!timestamp.isNullOrBlank()) {
                    Text(
                        text = timestamp,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, color = OpenFieldMutedText)
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantMessage(
    message: String,
    modifier: Modifier,
    timestamp: String?,
    steps: List<StepItem>,
    imageUri: Any?,
    sourcePage: String?,
    citationValidation: CitationValidationResult? = null,
    isComplete: Boolean,
    generationStatus: String?,
    mode: String?,
    pendingLabel: String,
    onSourceClick: (() -> Unit)?,
    onSpeakClick: (() -> Unit)?,
    isSpeaking: Boolean,
    onSaveClick: (() -> Unit)?,
    isSaved: Boolean,
    onShareClick: (() -> Unit)?,
    onOpenInStudio: ((String) -> Unit)? = null,
    onCreateChecklist: ((String) -> Unit)? = null,
    onAskQuiz: ((String) -> Unit)? = null,
    onTranslate: ((String) -> Unit)? = null,
    onFollowUpAction: ((String) -> Unit)? = null,
    version: Int = 1,
    totalVersions: Int = 1,
    onPrevVersion: (() -> Unit)? = null,
    onNextVersion: (() -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.Top
    ) {
        CruxLogo(size = 28.dp, modifier = Modifier.padding(top = 2.dp))
        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            val effectiveMode = mode ?: detectModeFromContent(message, imageUri, sourcePage)
            if (effectiveMode != null) {
                ModeResultBadge(effectiveMode)
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (imageUri != null) {
                AttachmentImage(imageUri, isVisionAnalysis = true)
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (generationStatus != null) {
                val label = when (generationStatus) {
                    "CANCELLED" -> "Response stopped"
                    "MODEL_UNAVAILABLE" -> "The local model is unavailable. Open AI Model Management to load it."
                    "INTERRUPTED" -> "Response interrupted"
                    "NO_EVIDENCE" -> "The selected sources contain insufficient evidence for this question."
                    else -> "Response failed"
                }
                Text(label, style = MaterialTheme.typography.labelMedium)
                if (message.isNotBlank()) MarkdownContent(text = message)
            } else if (message.isBlank() && !isComplete) {
                TypingIndicator(label = pendingLabel)
            } else if (message.isNotBlank()) {
                when {
                    effectiveMode.equals("WRITE", ignoreCase = true) -> {
                        WritingStudioResultCard(
                            text = message,
                            isComplete = isComplete,
                            onSaveClick = onSaveClick,
                            onCopyClick = {
                                clipboard.setText(AnnotatedString(message))
                                Toast.makeText(context, "Draft copied to clipboard", Toast.LENGTH_SHORT).show()
                            },
                            onFollowUpAction = onFollowUpAction
                        )
                    }
                    effectiveMode.equals("SOLVE", ignoreCase = true) ||
                        effectiveMode.equals("TROUBLESHOOT", ignoreCase = true) ||
                        message.trimStart().startsWith("DIAGNOSTIC_STEP:", ignoreCase = true) -> {
                        TroubleshootResultCard(
                            text = message,
                            isComplete = isComplete,
                            onFollowUpAction = onFollowUpAction
                        )
                    }
                    effectiveMode.equals("EXPLAIN", ignoreCase = true) ||
                        effectiveMode.equals("LEARN", ignoreCase = true) ||
                        (message.trimStart().startsWith("TITLE:", ignoreCase = true) &&
                            LessonMarkupParser.parse(message, "Lesson", LearningLevel.BEGINNER, isFinal = isComplete).let { it.hasMarkup && it.lesson.hasContent }) -> {
                        TutorLessonResultCard(
                            text = message,
                            isComplete = isComplete,
                            onFollowUpAction = onFollowUpAction
                        )
                    }
                    effectiveMode.equals("IMAGE", ignoreCase = true) -> {
                        VisionResultCard(
                            text = message,
                            isComplete = isComplete,
                            onFollowUpAction = onFollowUpAction
                        )
                    }
                    else -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            MarkdownContent(
                                text = message,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 3.dp),
                                onOpenInStudio = onOpenInStudio
                            )
                            if (!isComplete) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StreamingCursor()
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Generating...",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 11.sp,
                                            color = OpenFieldPrimaryBlue,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (steps.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                MarkdownContent(
                    text = "**Try these steps:**\n\n" + steps.joinToString("\n") { "${it.number}. ${it.text}" },
                    onOpenInStudio = onOpenInStudio
                )
            }

            if (sourcePage != null && isComplete) {
                Spacer(modifier = Modifier.height(12.dp))
                SourceReferenceCard(pageLabel = sourcePage, onClick = onSourceClick ?: {})
            }

            if (citationValidation != null && isComplete && (citationValidation.citations.isNotEmpty() || citationValidation.hasHallucinations)) {
                Spacer(modifier = Modifier.height(8.dp))
                CitationValidationBadge(validation = citationValidation)
            }

            if (isComplete && message.isNotBlank()) {
                if (effectiveMode == null || effectiveMode.equals("ASK_AI", ignoreCase = true)) {
                    // Proactive Contextual Follow-Up Suggestions based strictly on content
                    if (onFollowUpAction != null) {
                        val suggestions = remember(message) { deriveChatFollowUpSuggestions(message) }
                        if (suggestions.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(top = 8.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                suggestions.forEach { suggestion ->
                                    HandoffChip(
                                        icon = Icons.Default.AutoAwesome,
                                        label = suggestion,
                                        onClick = { onFollowUpAction(suggestion) }
                                    )
                                }
                            }
                        }
                    }
                }

                MessageActions(
                    message = message,
                    timestamp = timestamp,
                    onSpeakClick = onSpeakClick,
                    isSpeaking = isSpeaking,
                    onSaveClick = onSaveClick,
                    isSaved = isSaved,
                    onShareClick = onShareClick,
                    version = version,
                    totalVersions = totalVersions,
                    onPrevVersion = onPrevVersion,
                    onNextVersion = onNextVersion
                )
            }
        }
    }
}

@Composable
private fun HandoffChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = OpenFieldSecondaryBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = OpenFieldPrimary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = OpenFieldNavyText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            )
        }
    }
}

fun deriveChatFollowUpSuggestions(message: String): List<String> {
    val lower = message.lowercase()
    return when {
        lower.contains("```") -> listOf(
            "Explain this code step-by-step",
            "How do I run and test this?",
            "Can you optimize this code?",
            "Show an alternative approach"
        )
        lower.contains("error") || lower.contains("fail") || lower.contains("exception") || lower.contains("crash") -> listOf(
            "How do I fix this error?",
            "Why does this error happen?",
            "Show the corrected code"
        )
        lower.contains("vs") || lower.contains("compare") || lower.contains("difference") || lower.contains("better") -> listOf(
            "Which one should I choose?",
            "What are the key trade-offs?",
            "Show a side-by-side example"
        )
        lower.contains("step") || lower.contains("1.") || lower.contains("guide") -> listOf(
            "What are common pitfalls to avoid?",
            "Show a real-world example",
            "Summarize the key takeaway"
        )
        lower.contains("why") || lower.contains("how does") || lower.contains("concept") -> listOf(
            "Explain with an everyday analogy",
            "Give another practical example",
            "What should I learn next?"
        )
        lower.length > 250 -> listOf(
            "Summarize in 3 bullet points",
            "Explain more simply",
            "What is the most important takeaway?"
        )
        else -> listOf(
            "Tell me more about this",
            "Explain with an analogy",
            "Show a practical example"
        )
    }
}

@Composable
private fun MessageActions(
    message: String,
    timestamp: String?,
    onSpeakClick: (() -> Unit)?,
    isSpeaking: Boolean,
    onSaveClick: (() -> Unit)?,
    isSaved: Boolean,
    onShareClick: (() -> Unit)?,
    version: Int = 1,
    totalVersions: Int = 1,
    onPrevVersion: (() -> Unit)? = null,
    onNextVersion: (() -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Row(
        modifier = Modifier.padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (totalVersions > 1) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(OpenFieldSecondaryBackground)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                IconButton(
                    onClick = { onPrevVersion?.invoke() },
                    enabled = version > 1,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Previous version",
                        tint = if (version > 1) OpenFieldNavyText else OpenFieldMutedText.copy(alpha = 0.4f),
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = "$version/$totalVersions",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OpenFieldNavyText
                    ),
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                IconButton(
                    onClick = { onNextVersion?.invoke() },
                    enabled = version < totalVersions,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Next version",
                        tint = if (version < totalVersions) OpenFieldNavyText else OpenFieldMutedText.copy(alpha = 0.4f),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
        }

        ActionIcon(
            icon = Icons.Default.ContentCopy,
            description = "Copy response",
            onClick = {
                clipboard.setText(AnnotatedString(Markdown.toPlainText(message)))
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            }
        )
        if (onSaveClick != null) {
            ActionIcon(
                icon = if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                description = if (isSaved) "Saved" else "Save answer",
                onClick = onSaveClick,
                active = isSaved
            )
        }
        if (onSpeakClick != null) {
            ActionIcon(
                icon = if (isSpeaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                description = if (isSpeaking) "Stop reading" else "Read aloud",
                onClick = onSpeakClick,
                active = isSpeaking
            )
        }
        if (onShareClick != null) {
            ActionIcon(
                icon = Icons.Default.Share,
                description = "Share",
                onClick = onShareClick
            )
        }
        if (!timestamp.isNullOrBlank()) {
            Text(
                text = timestamp,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, color = OpenFieldMutedText),
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

@Composable
private fun ActionIcon(icon: ImageVector, description: String, onClick: () -> Unit, active: Boolean = false) {
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (active) OpenFieldPrimaryBlue else OpenFieldSecondaryText.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun AttachmentImage(imageUri: Any, isVisionAnalysis: Boolean = false) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .height(180.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(OpenFieldSecondaryBackground)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(imageUri)
                .crossfade(true)
                .build(),
            contentDescription = "Attached image",
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize()
        )
        if (isVisionAnalysis) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = OpenFieldPrimaryBlue.copy(alpha = 0.88f),
                modifier = Modifier
                    .padding(8.dp)
                    .align(Alignment.TopStart)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Visibility,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Vision Grounded",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            }
        }
    }
}

/** Renders AI-generated markdown as formatted blocks. Kept for existing call sites. */
@Composable
fun MarkdownText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier
) {
    MarkdownContent(text = text, style = style, modifier = modifier)
}

@Composable
fun StreamingCursor(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "cursor")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(450),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursorAlpha"
    )
    Box(
        modifier = modifier
            .size(width = 8.dp, height = 15.dp)
            .clip(RoundedCornerShape(3.dp))
            .alpha(alpha)
            .background(if (LocalCruxPalette.current.isDark) Color(0xFF38BDF8) else OpenFieldPrimaryBlue)
    )
}

@Composable
private fun ModeResultBadge(mode: String) {
    val (icon, title, subtitle) = when (mode.uppercase()) {
        "IMAGE" -> Triple(Icons.Default.CameraAlt, "VISION ANALYSIS", "CRUX Vision")
        "SOLVE", "TROUBLESHOOT" -> Triple(Icons.Default.Build, "DIAGNOSTIC WORKFLOW", "Step-by-Step")
        "EXPLAIN", "LEARN" -> Triple(Icons.Default.Lightbulb, "INTERACTIVE LESSON", "Tutor")
        "WRITE" -> Triple(Icons.Default.EditNote, "WRITING STUDIO", "Draft")
        "DOCUMENT" -> Triple(Icons.Default.Description, "DOCUMENT GROUNDED", "Evidence-Based")
        "SUMMARIZE" -> Triple(Icons.Default.Description, "EXECUTIVE SUMMARY", "Key Takeaways")
        "TRANSLATE" -> Triple(Icons.Default.Translate, "TRANSLATION", "Multi-Language")
        else -> Triple(Icons.Default.AutoAwesome, mode, "CRUX AI")
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = OpenFieldPrimaryBlueLight,
        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = OpenFieldPrimaryBlue,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = OpenFieldPrimaryBlue,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.5.sp
                )
            )
            Box(
                modifier = Modifier
                    .size(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(OpenFieldPrimaryBlue.copy(alpha = 0.5f))
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = OpenFieldNavyText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            )
        }
    }
}

@Composable
private fun TroubleshootResultCard(
    text: String,
    isComplete: Boolean,
    onFollowUpAction: ((String) -> Unit)?
) {
    val step = remember(text) { parseTroubleshootStep(text) }
    val hasHazardWarning = text.contains("hazard", ignoreCase = true) ||
            text.contains("safety", ignoreCase = true) ||
            text.contains("warning", ignoreCase = true) ||
            text.contains("caution", ignoreCase = true)

    Column(modifier = Modifier.fillMaxWidth()) {
        if (step != null) {
            // Structured diagnostic step view
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFF0D9488).copy(alpha = 0.12f),
                border = BorderStroke(1.dp, Color(0xFF0D9488).copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Build, contentDescription = null, tint = Color(0xFF0D9488), modifier = Modifier.size(13.dp))
                    Text(
                        text = if (step.stepNumber != null) "DIAGNOSTIC STEP ${step.stepNumber}" else "DIAGNOSTIC STEP",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold, fontSize = 11.sp,
                            color = Color(0xFF0D9488), letterSpacing = 0.5.sp
                        )
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = step.action,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold, color = OpenFieldNavyText, fontSize = 16.sp, lineHeight = 22.sp
                )
            )
            if (step.rationale != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = OpenFieldPrimaryBlue,
                        modifier = Modifier.size(16.dp).padding(top = 2.dp))
                    Text(text = step.rationale, style = MaterialTheme.typography.bodyMedium.copy(
                        color = OpenFieldSecondaryText, fontSize = 13.5.sp, lineHeight = 19.sp))
                }
            }
            if (step.expectedObservation != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = OpenFieldPrimaryBlue.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Visibility, contentDescription = null, tint = OpenFieldPrimaryBlue,
                            modifier = Modifier.size(16.dp).padding(top = 1.dp))
                        Column {
                            Text(
                                text = "Expected Observation",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = OpenFieldPrimaryBlue,
                                    fontSize = 11.sp
                                )
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = step.expectedObservation,
                                style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldNavyText, fontSize = 12.5.sp, lineHeight = 18.sp))
                        }
                    }
                }
            }
            if (step.hazardWarning != null && !step.hazardWarning.equals("null", ignoreCase = true) && !step.hazardWarning.equals("none", ignoreCase = true)) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = OpenFieldWarningBg,
                    border = BorderStroke(1.dp, OpenFieldWarning.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = OpenFieldWarning, modifier = Modifier.size(18.dp))
                        Text(text = step.hazardWarning, style = MaterialTheme.typography.bodySmall.copy(
                            color = OpenFieldNavyText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 17.sp))
                    }
                }
            }
            if (step.options.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "OBSERVATION OPTIONS:",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        color = OpenFieldSecondaryText, letterSpacing = 0.5.sp
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
                step.options.forEach { opt ->
                    Surface(
                        onClick = { onFollowUpAction?.invoke(opt) },
                        shape = RoundedCornerShape(8.dp),
                        color = OpenFieldSecondaryBackground,
                        border = BorderStroke(1.dp, OpenFieldCardBorder),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    ) {
                        Text(
                            text = opt,
                            style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldNavyText, fontSize = 12.5.sp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            val cleanRemaining = step.remainingText
                .replace(Regex("""(?s)```(?:[a-zA-Z0-9_-]+)?\s*[\s\S]*?```"""), "")
                .replace(Regex("""(?s)```[\s\S]*"""), "")
                .replace(Regex("""(?s)\{[\s\S]*?\}"""), "")
                .replace(Regex("""(?s)\{[\s\S]*"""), "")
                .trim()
            if (cleanRemaining.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                MarkdownContent(text = cleanRemaining, modifier = Modifier.fillMaxWidth())
            }
        } else {
            // Fallback: plain markdown with hazard banner
            if (hasHazardWarning) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = OpenFieldWarningBg,
                    border = BorderStroke(1.dp, OpenFieldWarning.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Warning, contentDescription = "Safety Alert", tint = OpenFieldWarning, modifier = Modifier.size(18.dp))
                        Text(text = "Safety Precaution: Ensure proper safety measures before inspecting components.",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = OpenFieldNavyText, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp))
                    }
                }
            }
            val cleanText = text
                .replace(Regex("""(?s)```(?:json)?\s*\{[\s\S]*?\}\s*```"""), "")
                .replace(Regex("""(?s)\{[\s\S]*?"(?:step_action|diagnostic_step)"[\s\S]*?\}"""), "")
                .trim()
            if (cleanText.isNotBlank()) {
                MarkdownContent(text = cleanText, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
            }
        }

        if (!isComplete) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StreamingCursor()
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Analyzing diagnostic step...",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp, color = OpenFieldPrimaryBlue, fontWeight = FontWeight.Medium
                    )
                )
            }
        } else if (onFollowUpAction != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "FEEDBACK OBSERVATION:",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    color = OpenFieldSecondaryText, letterSpacing = 0.5.sp
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ObservationActionButton(
                    icon = Icons.Default.CheckCircle, label = "Fixed / Worked",
                    tint = Color(0xFF2E7D32),
                    onClick = { onFollowUpAction("It worked! The issue is resolved.") }
                )
                ObservationActionButton(
                    icon = Icons.Default.Cancel, label = "Still Broken / Next Step",
                    tint = Color(0xFFC62828),
                    onClick = { onFollowUpAction("I completed this check, but the issue remains. What should I inspect next?") }
                )
                ObservationActionButton(
                    icon = Icons.AutoMirrored.Filled.HelpOutline, label = "Need Simpler Step",
                    tint = OpenFieldPrimaryBlue,
                    onClick = { onFollowUpAction("Can you explain this step more simply or provide a safer alternative check?") }
                )
            }
        }
    }
}

@Composable
private fun ObservationActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = OpenFieldNavyText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
    }
}

@Composable
private fun TutorLessonResultCard(
    text: String,
    isComplete: Boolean,
    onFollowUpAction: ((String) -> Unit)?
) {
    val selectedOptions = remember(text) { mutableStateMapOf<Int, String>() }
    val revealedHints = remember(text) { mutableStateMapOf<Int, Boolean>() }
    val parsedResult = remember(text, isComplete) {
        val markup = LessonMarkupParser.parse(text, "Lesson", LearningLevel.BEGINNER, isFinal = isComplete)
        if (markup.hasMarkup && markup.lesson.hasContent) {
            markup
        } else {
            val jsonLesson = com.openfield.app.feature.ai.mode.StructuredOutputParser.parseStructuredLesson(text, "Lesson", LearningLevel.BEGINNER)
            if (jsonLesson != null && jsonLesson.hasContent) {
                LessonMarkupParser.Result(jsonLesson, activeBlock = null, hasMarkup = true, quizzesStarted = jsonLesson.quizzes.size)
            } else {
                markup
            }
        }
    }
    val lesson = parsedResult.lesson
    val quizBlocks = remember(text, lesson, parsedResult.hasMarkup) {
        val letters = listOf("A", "B", "C", "D", "E")
        if (lesson.quizzes.isNotEmpty()) {
            lesson.quizzes.map { q ->
                val optionsWithLetters = q.options.mapIndexed { idx, opt ->
                    (letters.getOrNull(idx) ?: ('A' + idx).toString()) to Markdown.stripInline(opt)
                }
                val correctLetter = letters.getOrNull(q.correctOptionIndex) ?: "A"
                ParsedQuiz(Markdown.stripInline(q.question), optionsWithLetters, correctLetter, Markdown.stripInline(q.explanation))
            }
        } else if (parsedResult.hasMarkup) {
            emptyList()
        } else {
            listOfNotNull(parseLessonQuiz(text))
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (parsedResult.hasMarkup && lesson.hasContent) {
            if (lesson.title.isNotBlank()) {
                Text(
                    text = Markdown.stripInline(lesson.title),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        color = OpenFieldNavyText
                    ),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            if (lesson.overview.isNotBlank()) {
                MarkdownContent(
                    text = lesson.overview,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                )
            }
            DynamicLessonRenderer(lesson = lesson)
        } else {
            MarkdownContent(
                text = text,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
            )
        }

        if (!isComplete) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StreamingCursor()
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Preparing lesson blocks...",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp,
                        color = OpenFieldPrimaryBlue,
                        fontWeight = FontWeight.Medium
                    )
                )
            }
        } else {
            if (quizBlocks.isNotEmpty()) {
                val answeredCount = selectedOptions.size
                val correctCount = quizBlocks.withIndex().count { (idx, qb) ->
                    selectedOptions[idx]?.equals(qb.correctLetter, ignoreCase = true) == true
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = OpenFieldPrimaryBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (quizBlocks.size > 1) "KNOWLEDGE CHECKS (${quizBlocks.size})" else "KNOWLEDGE CHECK",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = OpenFieldPrimaryBlue,
                                letterSpacing = 0.5.sp
                            )
                        )
                    }
                    if (answeredCount > 0) {
                        Text(
                            text = "$correctCount/${quizBlocks.size} correct",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (correctCount == quizBlocks.size) OpenFieldSuccess else OpenFieldSecondaryText,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                quizBlocks.forEachIndexed { qIdx, quizBlock ->
                    val selectedOption = selectedOptions[qIdx]
                    val hintShown = revealedHints[qIdx] == true
                    val hintText = lesson.quizzes.getOrNull(qIdx)?.hint?.takeIf { it.isNotBlank() }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = OpenFieldSecondaryBackground,
                        border = BorderStroke(1.dp, OpenFieldCardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            if (quizBlocks.size > 1) {
                                Text(
                                    text = "Question ${qIdx + 1} of ${quizBlocks.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = OpenFieldSecondaryText,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 10.5.sp
                                    )
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            Text(
                                text = quizBlock.question,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp,
                                    color = OpenFieldNavyText
                                )
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            quizBlock.options.forEach { (letter, optText) ->
                                val isSelected = selectedOption == letter
                                val isCorrect = letter.equals(quizBlock.correctLetter, ignoreCase = true)
                                val showAsCorrect = selectedOption != null && isCorrect
                                val containerColor = when {
                                    isSelected && isCorrect -> OpenFieldSuccessBg
                                    isSelected && !isCorrect -> OpenFieldErrorBg
                                    showAsCorrect -> OpenFieldSuccessBg.copy(alpha = 0.55f)
                                    else -> OpenFieldBackground
                                }
                                val borderColor = when {
                                    isSelected && isCorrect -> OpenFieldSuccess
                                    isSelected && !isCorrect -> OpenFieldError
                                    showAsCorrect -> OpenFieldSuccess.copy(alpha = 0.6f)
                                    else -> OpenFieldCardBorder
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = containerColor,
                                    border = BorderStroke(1.dp, borderColor),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp)
                                        .clickable { selectedOptions[qIdx] = letter }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "$letter)",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected || showAsCorrect) OpenFieldNavyText else OpenFieldSecondaryText
                                            )
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = optText,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = OpenFieldNavyText,
                                                fontSize = 12.5.sp,
                                                lineHeight = 17.sp
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isSelected || showAsCorrect) {
                                            Icon(
                                                imageVector = if (isCorrect) Icons.Default.CheckCircle else Icons.Default.Cancel,
                                                contentDescription = null,
                                                tint = if (isCorrect) OpenFieldSuccess else OpenFieldError,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (hintText != null && selectedOption == null) {
                                Spacer(modifier = Modifier.height(6.dp))
                                if (hintShown) {
                                    Text(
                                        text = "Hint: ${Markdown.stripInline(hintText)}",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = OpenFieldSecondaryText,
                                            fontSize = 12.sp
                                        )
                                    )
                                } else {
                                    Text(
                                        text = "Show hint",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = OpenFieldPrimaryBlue,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.5.sp
                                        ),
                                        modifier = Modifier
                                            .clickable { revealedHints[qIdx] = true }
                                            .padding(vertical = 2.dp)
                                    )
                                }
                            }

                            if (selectedOption != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                val isCorrect = selectedOption.equals(quizBlock.correctLetter, ignoreCase = true)
                                Text(
                                    text = if (isCorrect) "Correct! ${quizBlock.why}" else "Answer: ${quizBlock.correctLetter}. ${quizBlock.why}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = if (isCorrect) OpenFieldSuccess else OpenFieldError,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }

            if (onFollowUpAction != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HandoffChip(
                        icon = Icons.Default.Lightbulb,
                        label = "Explain More Simply",
                        onClick = { onFollowUpAction("Can you explain this concept more simply with an everyday analogy?") }
                    )
                    HandoffChip(
                        icon = Icons.Default.AutoAwesome,
                        label = "Another Example",
                        onClick = { onFollowUpAction("Can you give me another practical, real-world example of this?") }
                    )
                    HandoffChip(
                        icon = Icons.AutoMirrored.Filled.HelpOutline,
                        label = "Give Practice Question",
                        onClick = { onFollowUpAction("Give me a practice quiz question to test my understanding.") }
                    )
                    HandoffChip(
                        icon = Icons.Default.Description,
                        label = "Summarize",
                        onClick = { onFollowUpAction("Summarize the key takeaway of this lesson in 2 bullet points.") }
                    )
                    HandoffChip(
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        label = "Next Topic",
                        onClick = { onFollowUpAction("I understood that. What's the next related concept I should learn?") }
                    )
                }
            }
        }
    }
}

@Composable
private fun WritingStudioResultCard(
    text: String,
    isComplete: Boolean,
    onSaveClick: (() -> Unit)?,
    onCopyClick: () -> Unit,
    onFollowUpAction: ((String) -> Unit)?
) {
    var isRawMode by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    var editedText by remember(text) { mutableStateOf(text) }
    val clipboardManager = LocalClipboardManager.current
    val wordCount = remember(editedText) { editedText.split(Regex("\\s+")).count { it.isNotBlank() } }
    val readTime = (wordCount / 200).coerceAtLeast(1)

    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = OpenFieldBackground,
            border = BorderStroke(1.dp, OpenFieldCardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = OpenFieldPrimaryBlue.copy(alpha = 0.08f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(12.dp))
                            Text(
                                text = "$wordCount words • ~$readTime min read",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = OpenFieldPrimaryBlue,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                )
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(OpenFieldSecondaryBackground)
                                .padding(2.dp)
                        ) {
                            Surface(
                                onClick = { isRawMode = false; isEditing = false },
                                shape = RoundedCornerShape(4.dp),
                                color = if (!isRawMode && !isEditing) OpenFieldBackground else Color.Transparent
                            ) {
                                Text(
                                    text = "Preview",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = if (!isRawMode && !isEditing) OpenFieldPrimaryBlue else OpenFieldSecondaryText,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp
                                    )
                                )
                            }
                            Surface(
                                onClick = { isRawMode = true; isEditing = false },
                                shape = RoundedCornerShape(4.dp),
                                color = if (isRawMode) OpenFieldBackground else Color.Transparent
                            ) {
                                Text(
                                    text = "Raw",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = if (isRawMode) OpenFieldPrimaryBlue else OpenFieldSecondaryText,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp
                                    )
                                )
                            }
                        }
                        Surface(
                            onClick = { isEditing = !isEditing; if (isEditing) isRawMode = false },
                            shape = RoundedCornerShape(6.dp),
                            color = if (isEditing) OpenFieldPrimaryBlue.copy(alpha = 0.12f) else Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null,
                                    tint = if (isEditing) OpenFieldPrimaryBlue else OpenFieldSecondaryText,
                                    modifier = Modifier.size(12.dp))
                                Text("Edit", style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (isEditing) OpenFieldPrimaryBlue else OpenFieldSecondaryText,
                                    fontWeight = FontWeight.SemiBold, fontSize = 11.sp))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                when {
                    isEditing -> {
                        BasicTextField(
                            value = editedText,
                            onValueChange = { editedText = it },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp),
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = OpenFieldNavyText
                            ),
                            cursorBrush = SolidColor(OpenFieldPrimaryBlue),
                            decorationBox = { innerTextField ->
                                Box(modifier = Modifier.padding(4.dp)) { innerTextField() }
                            }
                        )
                    }
                    isRawMode -> {
                        Text(
                            text = editedText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = OpenFieldNavyText
                            ),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                    else -> {
                        MarkdownContent(text = editedText, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        if (!isComplete) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StreamingCursor()
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Drafting document in Studio...",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp,
                        color = OpenFieldPrimaryBlue,
                        fontWeight = FontWeight.Medium
                    )
                )
            }
        } else {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HandoffChip(
                    icon = Icons.Default.ContentCopy,
                    label = "Copy Draft",
                    onClick = { clipboardManager.setText(AnnotatedString(editedText)) }
                )
                if (onSaveClick != null) {
                    HandoffChip(icon = Icons.Default.Bookmark, label = "Save to Library", onClick = onSaveClick)
                }
                if (onFollowUpAction != null) {
                    HandoffChip(
                        icon = Icons.Default.AutoAwesome,
                        label = "Polish & Flow",
                        onClick = { onFollowUpAction("Polish this draft for better flow, tone, and conciseness.") }
                    )
                    HandoffChip(
                        icon = Icons.Default.EditNote,
                        label = "Shorten 30%",
                        onClick = { onFollowUpAction("Shorten this draft by 30% while retaining all essential points.") }
                    )
                    HandoffChip(
                        icon = Icons.Default.Description,
                        label = "Add Outline",
                        onClick = { onFollowUpAction("Add a structured outline and summary bullets to this draft.") }
                    )
                }
            }
        }
    }
}

@Composable
private fun VisionResultCard(
    text: String,
    isComplete: Boolean,
    onFollowUpAction: ((String) -> Unit)?
) {
    val hasCaution = text.contains("uncertain", ignoreCase = true) ||
            text.contains("caveat", ignoreCase = true) ||
            text.contains("limitation", ignoreCase = true) ||
            text.contains("safety", ignoreCase = true) ||
            text.contains("edib", ignoreCase = true) ||
            text.contains("toxic", ignoreCase = true)

    Column(modifier = Modifier.fillMaxWidth()) {
        MarkdownContent(text = text, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))

        if (hasCaution) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = OpenFieldWarningBg,
                border = BorderStroke(1.dp, OpenFieldWarning.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = OpenFieldWarning, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Visual Identification Advisory: Confirm critical identifications independently.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = OpenFieldNavyText,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.5.sp
                        )
                    )
                }
            }
        }

        if (!isComplete) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StreamingCursor()
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Analyzing visual features...",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp,
                        color = OpenFieldPrimaryBlue,
                        fontWeight = FontWeight.Medium
                    )
                )
            }
        } else if (onFollowUpAction != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HandoffChip(
                    icon = Icons.Default.Build,
                    label = "Troubleshoot this issue",
                    onClick = { onFollowUpAction("Can you guide me through troubleshooting and fixing the issue shown in this image step by step?") }
                )
                HandoffChip(
                    icon = Icons.Default.Lightbulb,
                    label = "Explain how it works",
                    onClick = { onFollowUpAction("Explain the working mechanism and components visible in this image.") }
                )
            }
        }
    }
}

private data class ParsedQuiz(
    val question: String,
    val options: List<Pair<String, String>>,
    val correctLetter: String,
    val why: String
)

private fun parseLessonQuiz(text: String): ParsedQuiz? {
    if (!text.contains("QUIZ", ignoreCase = true)) return null
    val lines = text.lines().map { it.trim() }
    val quizLineIdx = lines.indexOfFirst { it.startsWith("QUIZ:", ignoreCase = true) || it.contains("QUIZ:", ignoreCase = true) }
    if (quizLineIdx == -1) return null

    val question = lines[quizLineIdx].substringAfter("QUIZ:").trim().ifBlank {
        lines.getOrNull(quizLineIdx + 1) ?: "Test your understanding"
    }

    val options = mutableListOf<Pair<String, String>>()
    var answerLetter = "A"
    var whyText = ""

    for (i in (quizLineIdx + 1) until lines.size) {
        val line = lines[i]
        when {
            line.matches(Regex("^[A-D]\\)\\s*.+")) -> {
                val letter = line.take(1)
                val optText = line.substring(2).trim()
                options.add(letter to optText)
            }
            line.startsWith("ANSWER:", ignoreCase = true) -> {
                answerLetter = line.substringAfter("ANSWER:").trim().take(1).uppercase()
            }
            line.startsWith("WHY:", ignoreCase = true) -> {
                whyText = line.substringAfter("WHY:").trim()
            }
        }
    }

    if (options.isEmpty()) return null
    return ParsedQuiz(question, options, answerLetter, whyText)
}

private data class TroubleshootStep(
    val action: String,
    val rationale: String?,
    val expectedObservation: String?,
    val hazardWarning: String?,
    val stepNumber: Int? = null,
    val options: List<String> = emptyList(),
    val remainingText: String = ""
)

private fun parseTroubleshootStep(text: String): TroubleshootStep? {
    if (text.isBlank()) return null

    // 1. Try JSON extraction (handles both raw JSON and ```json ... ``` code fences)
    try {
        val jsonCandidate = StructuredOutputParser.extractJsonString(text)
            ?: run {
                val start = text.indexOf('{')
                val end = text.lastIndexOf('}')
                if (start in 0 until end) text.substring(start, end + 1) else null
            }

        if (jsonCandidate != null) {
            val map = LenientJson.parseObject(jsonCandidate)
            val obj = try { org.json.JSONObject(jsonCandidate) } catch (_: Exception) { null }

            val action = obj?.optString("step_action")?.ifBlank { null }
                ?: obj?.optString("action")?.ifBlank { null }
                ?: obj?.optString("question")?.ifBlank { null }
                ?: obj?.optString("title")?.ifBlank { null }
                ?: (map?.get("step_action") as? String)
                ?: (map?.get("action") as? String)
                ?: (map?.get("question") as? String)
                ?: (map?.get("title") as? String)

            if (action != null) {
                val stepNum = when {
                    obj != null && obj.has("diagnostic_step") -> obj.optInt("diagnostic_step")
                    obj != null && obj.has("currentStepNumber") -> obj.optInt("currentStepNumber")
                    obj != null && obj.has("step") -> obj.optInt("step")
                    obj != null && obj.has("step_number") -> obj.optInt("step_number")
                    map?.get("diagnostic_step") is Number -> (map["diagnostic_step"] as Number).toInt()
                    map?.get("currentStepNumber") is Number -> (map["currentStepNumber"] as Number).toInt()
                    map?.get("step") is Number -> (map["step"] as Number).toInt()
                    map?.get("step_number") is Number -> (map["step_number"] as Number).toInt()
                    else -> 1
                }
                val rationale = obj?.optString("rationale")?.ifBlank { null }
                    ?: obj?.optString("explanation")?.ifBlank { null }
                    ?: obj?.optString("reason")?.ifBlank { null }
                    ?: (map?.get("rationale") as? String)
                    ?: (map?.get("explanation") as? String)
                    ?: (map?.get("reason") as? String)

                val observation = obj?.optString("expected_observation")?.ifBlank { null }
                    ?: obj?.optString("expectedObservation")?.ifBlank { null }
                    ?: obj?.optString("observation")?.ifBlank { null }
                    ?: obj?.optString("expected")?.ifBlank { null }
                    ?: (map?.get("expected_observation") as? String)
                    ?: (map?.get("expectedObservation") as? String)
                    ?: (map?.get("observation") as? String)
                    ?: (map?.get("expected") as? String)

                val rawHazard = obj?.optString("hazard_warning")?.ifBlank { null }
                    ?: obj?.optString("hazardWarning")?.ifBlank { null }
                    ?: obj?.optString("safetyNotice")?.ifBlank { null }
                    ?: obj?.optString("warning")?.ifBlank { null }
                    ?: obj?.optString("caution")?.ifBlank { null }
                    ?: (map?.get("hazard_warning") as? String)
                    ?: (map?.get("hazardWarning") as? String)
                    ?: (map?.get("safetyNotice") as? String)
                    ?: (map?.get("warning") as? String)
                    ?: (map?.get("caution") as? String)

                val hazard = if (rawHazard.equals("null", ignoreCase = true) || rawHazard.equals("none", ignoreCase = true)) null else rawHazard

                val options = mutableListOf<String>()
                val optArray = obj?.optJSONArray("options")
                if (optArray != null) {
                    for (i in 0 until optArray.length()) {
                        val item = optArray.opt(i)
                        if (item is org.json.JSONObject) {
                            val t = item.optString("text").ifBlank { item.optString("action") }
                            if (t.isNotBlank()) options.add(t)
                        } else if (item is String && item.isNotBlank()) {
                            options.add(item)
                        }
                    }
                } else if (map?.get("options") is List<*>) {
                    (map["options"] as List<*>).forEach { opt ->
                        if (opt is String && opt.isNotBlank()) options.add(opt)
                        else if (opt is Map<*, *>) {
                            val t = (opt["text"] ?: opt["action"])?.toString()
                            if (!t.isNullOrBlank()) options.add(t)
                        }
                    }
                }

                // Strip the matched JSON code block so it doesn't get rendered as raw code
                val remaining = text
                    .replace(Regex("""(?s)```(?:[a-zA-Z0-9_-]+)?\s*[\s\S]*?```"""), "")
                    .replace(Regex("""(?s)```[\s\S]*"""), "")
                    .replace(Regex("""(?s)\{[\s\S]*?\}"""), "")
                    .replace(Regex("""(?s)\{[\s\S]*"""), "")
                    .replace(jsonCandidate, "")
                    .trim()

                return TroubleshootStep(
                    action = action,
                    rationale = rationale,
                    expectedObservation = observation,
                    hazardWarning = hazard,
                    stepNumber = stepNum,
                    options = options,
                    remainingText = remaining
                )
            }
        }
    } catch (_: Exception) {
        // Fall back to direct regex and line-based parsing
    }

    // 2. Direct regex extraction for JSON fields if braces or formatting was imperfect
    val actionMatch = Regex("""(?i)["']?(?:step_action|action|question)["']?\s*:\s*["']([^"'\r\n]+)["']""").find(text)
    if (actionMatch != null) {
        val action = actionMatch.groupValues[1].trim()
        val stepNum = Regex("""(?i)["']?(?:diagnostic_step|step_number|stepNumber|step)["']?\s*:\s*(\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        val rationale = Regex("""(?i)["']?(?:rationale|explanation|reason)["']?\s*:\s*["']([^"'\r\n]+)["']""").find(text)?.groupValues?.get(1)?.trim()
        val observation = Regex("""(?i)["']?(?:expected_observation|expectedObservation|observation|expected)["']?\s*:\s*["']([^"'\r\n]+)["']""").find(text)?.groupValues?.get(1)?.trim()
        val rawHazard = Regex("""(?i)["']?(?:hazard_warning|hazardWarning|safetyNotice|warning|hazard|caution)["']?\s*:\s*["']([^"'\r\n]+)["']""").find(text)?.groupValues?.get(1)?.trim()
        val hazard = if (rawHazard.equals("null", ignoreCase = true) || rawHazard.equals("none", ignoreCase = true)) null else rawHazard

        val remaining = text
            .replace(Regex("""(?s)```(?:[a-zA-Z0-9_-]+)?\s*[\s\S]*?```"""), "")
            .replace(Regex("""(?s)```[\s\S]*"""), "")
            .replace(Regex("""(?s)\{[\s\S]*?\}"""), "")
            .replace(Regex("""(?s)\{[\s\S]*"""), "")
            .trim()

        return TroubleshootStep(
            action = action,
            rationale = rationale,
            expectedObservation = observation,
            hazardWarning = hazard,
            stepNumber = stepNum,
            options = emptyList(),
            remainingText = remaining
        )
    }

    // 3. Line-based tagged parsing
    val lines = text.lines()
    var action: String? = null
    var rationale: String? = null
    var observation: String? = null
    var hazard: String? = null
    var stepNum: Int? = null
    for (line in lines) {
        val t = line.trim()
        when {
            t.startsWith("DIAGNOSTIC_STEP:", ignoreCase = true) || t.startsWith("STEP_NUMBER:", ignoreCase = true) -> {
                stepNum = t.substringAfter(":").trim().filter { it.isDigit() }.toIntOrNull()
            }
            t.startsWith("Step Action:", ignoreCase = true) ->
                action = t.substringAfter(":").trim().ifBlank { null }
            t.startsWith("ACTION:", ignoreCase = true) ->
                action = t.substringAfter(":").trim().ifBlank { null }
            t.startsWith("Action:", ignoreCase = true) && action == null ->
                action = t.substringAfter(":").trim().ifBlank { null }
            t.startsWith("Rationale:", ignoreCase = true) || t.startsWith("RATIONALE:", ignoreCase = true) ->
                rationale = t.substringAfter(":").trim().ifBlank { null }
            t.startsWith("Expected Observation:", ignoreCase = true) || t.startsWith("EXPECTED:", ignoreCase = true) ->
                observation = t.substringAfter(":").trim().ifBlank { null }
            t.startsWith("Hazard Warning:", ignoreCase = true) || t.startsWith("HAZARD:", ignoreCase = true) ->
                hazard = t.substringAfter(":").trim().ifBlank { null }
            t.startsWith("⚠️") ->
                if (hazard == null) hazard = t.removePrefix("⚠️").trim().ifBlank { null }
        }
    }
    return if (action != null) TroubleshootStep(action, rationale, observation, hazard, stepNumber = stepNum) else null
}

private fun detectModeFromContent(text: String, imageUri: Any?, sourcePage: String?): String? {
    if (imageUri != null) return "IMAGE"
    if (sourcePage != null) return "DOCUMENT"
    val trimmed = text.trimStart()
    if (trimmed.startsWith("DIAGNOSTIC_STEP:", ignoreCase = true)) return "SOLVE"
    if (trimmed.startsWith("TITLE:", ignoreCase = true) &&
        (trimmed.contains("\nOVERVIEW:", ignoreCase = true) || trimmed.contains("\nKEY:", ignoreCase = true) || trimmed.contains("\nSECTION:", ignoreCase = true))) {
        return "EXPLAIN"
    }
    return null
}

@Composable
fun CitationValidationBadge(
    validation: CitationValidationResult,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    val isFlagged = validation.hasHallucinations || validation.invalidCount > 0

    val bgColor = if (isFlagged) OpenFieldWarningBg else OpenFieldSuccessBg
    val borderColor = if (isFlagged) OpenFieldWarning.copy(alpha = 0.5f) else OpenFieldSuccess.copy(alpha = 0.4f)
    val iconTint = if (isFlagged) OpenFieldWarning else OpenFieldSuccess
    val titleText = if (validation.citations.isEmpty()) {
        "No evidence references in this answer"
    } else if (isFlagged) {
        "Citation Warning: ${validation.invalidCount} unverified citation(s)"
    } else {
        "Evidence references matched (${validation.validCount}/${validation.citations.size})"
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clickable { isExpanded = !isExpanded }
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (isFlagged) Icons.Default.Warning else Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = OpenFieldNavyText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    ),
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = OpenFieldSecondaryText,
                    modifier = Modifier.size(16.dp)
                )
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                ) {
                    for (c in validation.citations) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (c.isValid) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (c.isValid) OpenFieldSuccess else OpenFieldWarning,
                                modifier = Modifier
                                    .size(13.dp)
                                    .padding(top = 2.dp)
                            )
                            Column {
                                Text(
                                    text = c.rawText,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = OpenFieldNavyText
                                    )
                                )
                                val detailText = if (c.isValid) {
                                    val sourceInfo = c.sourceTitle ?: "retrieved evidence"
                                    val pageInfo = if (c.pageNumber != null) " (Page ${c.pageNumber})" else ""
                                    "Grounded in $sourceInfo$pageInfo"
                                } else {
                                    c.reason ?: "Claim or page reference was not found in retrieved evidence"
                                }
                                Text(
                                    text = detailText,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        color = if (c.isValid) OpenFieldSecondaryText else OpenFieldError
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
