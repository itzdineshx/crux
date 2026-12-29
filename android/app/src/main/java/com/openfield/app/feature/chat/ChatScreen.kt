package com.openfield.app.feature.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.core.components.ActiveContextBanner
import com.openfield.app.core.components.ChatBottomComposer
import com.openfield.app.core.components.ChatMessageBubble
import com.openfield.app.core.components.ConfirmationDialog
import com.openfield.app.core.components.ContextBudgetBar
import com.openfield.app.core.components.OpenFieldLogo
import com.openfield.app.core.components.ScreenTopBar
import com.openfield.app.core.components.TokenBudgetEstimator
import com.openfield.app.core.components.UnifiedOmnibar
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldError
import com.openfield.app.core.theme.OpenFieldMutedText
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.data.repository.OpenFieldRepository
import com.openfield.app.feature.ai.context.SharedContextHandoff
import com.openfield.app.feature.ai.model.ModelInstallationState
import com.openfield.app.feature.voice.SpeechSynthesisManager
import com.openfield.app.feature.voice.rememberVoiceInput
import kotlinx.coroutines.launch

private data class ChatStarterCategory(
    val icon: String,
    val title: String,
    val prompt: String
)

private val chatStarters = listOf(
    ChatStarterCategory("💡", "Explain Simply", "Explain how a battery works in simple terms"),
    ChatStarterCategory("⚡", "Troubleshoot", "My phone battery drains very quickly — why?"),
    ChatStarterCategory("📚", "Study & Learn", "What are the most effective techniques to study for exams?"),
    ChatStarterCategory("✍️", "Draft & Outline", "Help me structure an outline for an introductory essay")
)

@Composable
fun ChatScreen(
    sessionId: String,
    onNavigateBack: () -> Unit,
    onNavigateToStudio: (() -> Unit)? = null,
    onNavigateToTasks: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    repository: OpenFieldRepository = OpenFieldRepository.getInstance()
) {
    val messageFlow = remember(repository, sessionId) { repository.getSessionMessages(sessionId) }
    val messages by messageFlow.collectAsState(initial = emptyList())
    val conversationMode = remember(messages) {
        messages.lastOrNull { !it.isUser && it.mode != null }?.mode
    }
    val isGenerating by repository.chatController.isGenerating.collectAsState()
    val savedAnswers by repository.savedAnswers.collectAsState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val showScrollToBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            messages.isNotEmpty() && lastVisible < messages.lastIndex
        }
    }

    val savedAnswersByText = remember(savedAnswers) { savedAnswers.associateBy { it.answer } }
    var inputMessage by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var activeHandoff by remember { mutableStateOf<SharedContextHandoff?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var showModelSwitcher by remember { mutableStateOf(false) }
    val modelState by repository.modelRepository.installationState.collectAsState()
    val activeModelShortName = (modelState as? com.openfield.app.feature.ai.model.ModelInstallationState.Installed)
        ?.activeModel?.shortName ?: "Models"
    var showClearDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val handoff = repository.sharedContextManager.consumePendingHandoff()
            ?: repository.sharedContextManager.restoreLatestActiveHandoff()
        if (handoff != null && handoff.targetWorkspace == "ASK_AI") {
            activeHandoff = handoff
            if (!handoff.textSnippet.isNullOrBlank()) {
                inputMessage = handoff.textSnippet
            }
        }
    }

    val context = LocalContext.current
    val voice = rememberVoiceInput { recognized ->
        inputMessage = if (inputMessage.isBlank()) recognized else "$inputMessage $recognized"
    }

    val speechManager = remember { SpeechSynthesisManager(context) }
    val isSpeaking by speechManager.isSpeaking.collectAsState()
    val currentUtteranceId by speechManager.currentUtteranceId.collectAsState()

    DisposableEffect(Unit) {
        onDispose { speechManager.release() }
    }

    fun send(text: String) {
        if (text.isBlank() || isGenerating) return
        val currentSettings = repository.settings.value
        val structuredMemory = repository.localMemoryManager.buildContextForPrompt()
        val combinedMemory = listOf(currentSettings.userCustomMemory, structuredMemory)
            .filter { it.isNotBlank() }
            .joinToString("\n")
            .ifBlank { null }

        repository.chatController.sendMessage(
            sessionId = sessionId,
            userPrompt = text,
            language = currentSettings.language,
            responseLength = currentSettings.preferredResponseLength,
            explanationLevel = currentSettings.preferredExplanationLevel,
            measurementUnits = currentSettings.preferredMeasurementUnits,
            customMemory = combinedMemory
        )
        inputMessage = ""
    }

    var userScrolledUp by remember { mutableStateOf(false) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (messages.isNotEmpty() && lastVisible < messages.lastIndex) {
                userScrolledUp = true
            }
        }
    }

    // Scroll to bottom when a NEW message is added (user just sent or assistant reply arrived)
    LaunchedEffect(messages.size) {
        userScrolledUp = false
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex, Int.MAX_VALUE)
    }
    // During streaming: only follow the bottom if user hasn't scrolled up, is not scrolling, and is near bottom
    LaunchedEffect(messages.lastOrNull()?.text?.length, messages.lastOrNull()?.isComplete) {
        if (!userScrolledUp && !listState.isScrollInProgress && messages.isNotEmpty()) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (lastVisible >= messages.lastIndex - 2) {
                listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
            }
        }
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = "CRUX",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                actions = {
                    Surface(
                        onClick = { showModelSwitcher = true },
                        shape = RoundedCornerShape(16.dp),
                        color = OpenFieldSecondaryBackground,
                        border = BorderStroke(1.dp, OpenFieldCardBorder)
                    ) {
                        Text(
                            text = activeModelShortName,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = OpenFieldNavyText,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                    if (showModelSwitcher) {
                        com.openfield.app.feature.ai.model.ModelSwitcherSheet(
                            modelRepository = repository.modelRepository,
                            onDismiss = { showModelSwitcher = false }
                        )
                    }
                    IconButton(onClick = {
                        repository.chatController.stopGeneration()
                        onNavigateBack()
                    }) {
                        Icon(imageVector = Icons.Default.EditNote, contentDescription = "New conversation", tint = OpenFieldNavyText)
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Chat options", tint = OpenFieldNavyText)
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            modifier = Modifier.background(OpenFieldCardBackground)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Regenerate response", color = if (messages.any { it.isUser } && !isGenerating) OpenFieldNavyText else OpenFieldMutedText) },
                                onClick = {
                                    showMenu = false
                                    val s = repository.settings.value
                                    val mem = listOf(s.userCustomMemory, repository.localMemoryManager.buildContextForPrompt())
                                        .filter { it.isNotBlank() }.joinToString("\n").ifBlank { null }
                                    repository.chatController.regenerateLastResponse(
                                        sessionId = sessionId,
                                        language = s.language,
                                        responseLength = s.preferredResponseLength,
                                        explanationLevel = s.preferredExplanationLevel,
                                        measurementUnits = s.preferredMeasurementUnits,
                                        customMemory = mem
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.Autorenew, contentDescription = null, tint = if (messages.any { it.isUser } && !isGenerating) OpenFieldNavyText else OpenFieldMutedText) },
                                enabled = messages.any { it.isUser } && !isGenerating
                            )
                            DropdownMenuItem(
                                text = { Text("Share as Markdown", color = if (messages.isNotEmpty()) OpenFieldNavyText else OpenFieldMutedText) },
                                onClick = {
                                    showMenu = false
                                    val markdown = ChatExportFormatter.formatConversationMarkdown(
                                        title = messages.firstOrNull { it.isUser }?.text?.take(48),
                                        messages = messages
                                    )
                                    val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(android.content.Intent.EXTRA_TEXT, markdown)
                                    }
                                    context.startActivity(android.content.Intent.createChooser(shareIntent, "Share Conversation"))
                                },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, tint = if (messages.isNotEmpty()) OpenFieldNavyText else OpenFieldMutedText) },
                                enabled = messages.isNotEmpty()
                            )
                            DropdownMenuItem(
                                text = { Text("Clear messages", color = if (messages.isNotEmpty()) OpenFieldNavyText else OpenFieldMutedText) },
                                onClick = {
                                    showMenu = false
                                    showClearDialog = true
                                },
                                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null, tint = if (messages.isNotEmpty()) OpenFieldNavyText else OpenFieldMutedText) },
                                enabled = messages.isNotEmpty()
                            )
                            DropdownMenuItem(
                                text = { Text("Delete conversation", color = OpenFieldError) },
                                onClick = {
                                    showMenu = false
                                    repository.chatController.stopGeneration()
                                    repository.deleteSession(sessionId)
                                    onNavigateBack()
                                },
                                leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = OpenFieldError) }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            Column(modifier = Modifier.imePadding()) {
                activeHandoff?.let { handoff ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        ActiveContextBanner(
                            handoff = handoff,
                            onDismiss = {
                                repository.sharedContextManager.clearPendingHandoff()
                                activeHandoff = null
                            }
                        )
                    }
                }
                val pendingPluginAction by repository.appPluginManager.pendingAction.collectAsState()
                pendingPluginAction?.let { action ->
                    com.openfield.app.feature.plugins.PendingPluginActionCard(
                        action = action,
                        onConfirm = {
                            val res = repository.appPluginManager.executePendingAction { title, notes ->
                                scope.launch { repository.createTask(title = title, description = notes) }
                            }
                            res.onFailure { err ->
                                android.widget.Toast.makeText(context, err.message ?: "Action failed", android.widget.Toast.LENGTH_LONG).show()
                            }
                        },
                        onDismiss = { repository.appPluginManager.dismissPendingAction() }
                    )
                }
                val maxTokens = (modelState as? ModelInstallationState.Installed)?.activeModel?.contextLength
                    ?: TokenBudgetEstimator.DEFAULT_MAX_TOKENS
                val usedTokens = remember(messages, inputMessage) {
                    TokenBudgetEstimator.estimateConversationTokens(
                        messages = messages.map { it.text },
                        draft = inputMessage
                    )
                }
                ContextBudgetBar(usedTokens = usedTokens, maxTokens = maxTokens)
                UnifiedOmnibar(
                    value = inputMessage,
                    onValueChange = { inputMessage = it },
                    onSend = { prompt, imageUri, scopeId, scopeTitle, mode ->
                        if ((prompt.isNotBlank() || imageUri != null) && !isGenerating) {
                            val currentSettings = repository.settings.value
                            val structuredMemory = repository.localMemoryManager.buildContextForPrompt()
                            val combinedMemory = listOf(currentSettings.userCustomMemory, structuredMemory)
                                .filter { it.isNotBlank() }
                                .joinToString("\n")
                                .ifBlank { null }

                            repository.chatController.sendMessage(
                                sessionId = sessionId,
                                userPrompt = prompt,
                                language = currentSettings.language,
                                responseLength = currentSettings.preferredResponseLength,
                                explanationLevel = currentSettings.preferredExplanationLevel,
                                measurementUnits = currentSettings.preferredMeasurementUnits,
                                customMemory = combinedMemory,
                                imageUri = imageUri,
                                knowledgeScopeId = scopeId,
                                knowledgeScopeTitle = scopeTitle,
                                mode = mode
                            )
                            inputMessage = ""
                        }
                    },
                    onVoiceClick = voice.toggle,
                    isListening = voice.isListening,
                    voiceRecordingHint = voice.recordingHint,
                    onStopListening = voice.stop,
                    onCancelListening = voice.cancel,
                    isGenerating = isGenerating,
                    onStopGenerating = { repository.chatController.stopGeneration() },
                    placeholder = "Ask a follow-up, attach photo or pack…",
                    initialMode = conversationMode,
                    onNavigateToStudio = onNavigateToStudio
                )
            }
        },
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(OpenFieldBackground)
        ) {
            if (messages.isEmpty()) {
                ChatEmptyState(onSuggestion = ::send)
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        val existingSaved = savedAnswersByText[msg.text]
                        val isSaved = existingSaved != null

                        ChatMessageBubble(
                            isUser = msg.isUser,
                            message = msg.text,
                            timestamp = msg.timestamp,
                            steps = msg.steps,
                            imageUri = msg.imageUri,
                            sourcePage = msg.sourcePage,
                            citationValidation = msg.citationValidation,
                            isComplete = msg.isComplete,
                            generationStatus = msg.generationStatus,
                            mode = msg.mode,
                            onEditClick = if (msg.isUser) {
                                { inputMessage = msg.text }
                            } else null,
                            onEditPrompt = if (msg.isUser) {
                                { editedText ->
                                    repository.editAndBranchMessage(sessionId, msg.id, editedText, mode = msg.mode)
                                }
                            } else null,
                            version = msg.currentVersionIndex + 1,
                            totalVersions = maxOf(1, msg.versions.size),
                            onPrevVersion = if (msg.currentVersionIndex > 0) {
                                { repository.chatController.switchMessageVersion(sessionId, msg.id, msg.currentVersionIndex - 1) }
                            } else null,
                            onNextVersion = if (msg.currentVersionIndex < msg.versions.size - 1) {
                                { repository.chatController.switchMessageVersion(sessionId, msg.id, msg.currentVersionIndex + 1) }
                            } else null,
                            onFollowUpAction = { actionText -> send(actionText) },
                            onSpeakClick = if (!msg.isUser && msg.text.isNotBlank()) {
                                {
                                    if (isSpeaking && currentUtteranceId == msg.id) speechManager.stop()
                                    else speechManager.speak(msg.text, msg.id)
                                }
                            } else null,
                            isSpeaking = isSpeaking && currentUtteranceId == msg.id,
                            isSaved = isSaved,
                            onSaveClick = if (!msg.isUser && msg.text.isNotBlank() && msg.isComplete) {
                                {
                                    if (existingSaved != null) {
                                        repository.deleteSavedAnswer(existingSaved.id)
                                        android.widget.Toast.makeText(context, "Removed from Saved Answers", android.widget.Toast.LENGTH_SHORT).show()
                                    } else {
                                        val idx = messages.indexOf(msg)
                                        val prompt = if (idx > 0) messages[idx - 1].text else "Chat Question"
                                        repository.saveAnswer(
                                            question = prompt,
                                            answer = msg.text,
                                            sourceTitle = "Chat Conversation",
                                            sourceType = "CHAT"
                                        )
                                        android.widget.Toast.makeText(context, "Saved to Library", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else null,
                            onShareClick = if (!msg.isUser && msg.text.isNotBlank() && msg.isComplete) {
                                {
                                    val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(android.content.Intent.EXTRA_TEXT, msg.text)
                                    }
                                    context.startActivity(android.content.Intent.createChooser(shareIntent, "Share Answer"))
                                }
                            } else null,
                            onOpenInStudio = if (!msg.isUser && msg.text.isNotBlank() && msg.isComplete) {
                                { text ->
                                    repository.sharedContextManager.handoffToWriter(
                                        title = "Draft from Chat",
                                        initialDraft = text
                                    )
                                    onNavigateToStudio?.invoke()
                                }
                            } else null,
                            onCreateChecklist = if (!msg.isUser && msg.text.isNotBlank() && msg.isComplete) {
                                { text ->
                                    scope.launch {
                                        val lines = text.lines()
                                            .map { it.trim() }
                                            .filter { it.matches(Regex("^(?:\\d+\\.|[-*•])\\s+.+")) }
                                            .map { it.replaceFirst(Regex("^(?:\\d+\\.|[-*•])\\s+"), "") }
                                        val subtasks = if (lines.isNotEmpty()) lines.take(10) else listOf("Review generated response", "Follow up on action items")
                                        val firstLine = text.lines().firstOrNull { it.isNotBlank() }?.take(40) ?: "Chat Action Plan"
                                        repository.createTask(
                                            title = firstLine.replace(Regex("^#+\\s*"), ""),
                                            description = text.take(150),
                                            priority = "MEDIUM",
                                            subtaskTitles = subtasks
                                        )
                                        android.widget.Toast.makeText(context, "Checklist created in Workflows & Tasks!", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else null,
                            onAskQuiz = if (!msg.isUser && msg.text.isNotBlank() && msg.isComplete) {
                                { text ->
                                    val topic = text.lines().firstOrNull { it.isNotBlank() }?.take(50)?.replace(Regex("^#+\\s*"), "") ?: "the topic above"
                                    send("Give me a quick 3-question interactive quiz to test my understanding of: $topic")
                                }
                            } else null,
                            onTranslate = if (!msg.isUser && msg.text.isNotBlank() && msg.isComplete) {
                                { text ->
                                    send("Translate your previous response clearly into Spanish (or natural everyday phrasing):\n\n${text.take(300)}")
                                }
                            } else null
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showScrollToBottom,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = OpenFieldPrimaryBlue,
                        shadowElevation = 4.dp,
                        modifier = Modifier.clickable {
                            userScrolledUp = false
                            scope.launch { listState.animateScrollToItem(messages.lastIndex) }
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = "Scroll to latest",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isGenerating) "New response" else "Latest",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 12.sp
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    ConfirmationDialog(
        show = showClearDialog,
        title = "Clear conversation",
        message = "Remove all messages in this conversation?",
        confirmText = "Clear",
        isDestructive = true,
        onConfirm = {
            repository.chatController.stopGeneration()
            repository.chatController.clearSession(sessionId)
            showClearDialog = false
        },
        onDismiss = { showClearDialog = false }
    )
}

@Composable
private fun ChatEmptyState(onSuggestion: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        OpenFieldLogo(size = 56.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Ask me anything",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = OpenFieldNavyText
                )
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Private & Local AI Assistant",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = OpenFieldSecondaryText,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp
                )
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            chatStarters.forEach { item ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OpenFieldSecondaryBackground,
                    border = BorderStroke(1.dp, OpenFieldCardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSuggestion(item.prompt) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = OpenFieldPrimaryBlueLight,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(item.icon, fontSize = 18.sp)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = OpenFieldNavyText,
                                    fontSize = 13.5.sp
                                )
                            )
                            Text(
                                text = item.prompt,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = OpenFieldSecondaryText,
                                    fontSize = 12.sp
                                ),
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
