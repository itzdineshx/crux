package com.openfield.app.feature.ai.controller

import com.openfield.app.core.model.ChatMessage
import com.openfield.app.core.text.Markdown
import com.openfield.app.data.local.dao.ChatDao
import com.openfield.app.data.local.dao.SettingsDao
import com.openfield.app.data.local.entity.ChatMessageEntity
import com.openfield.app.feature.ai.mode.AiOrchestrator
import com.openfield.app.feature.ai.mode.LearningLevel
import com.openfield.app.feature.ai.mode.ModeConfigRegistry
import com.openfield.app.feature.ai.mode.OpenFieldMode
import com.openfield.app.feature.ai.mode.PromptBuilder
import com.openfield.app.feature.document.rag.CrossSourceRetriever
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class StreamingAssistantState(
    val sessionId: String,
    val messageId: String,
    val text: String,
    val isComplete: Boolean = false
)

class ChatController(
    private val chatDao: ChatDao,
    private val orchestrator: AiOrchestrator,
    private val scope: CoroutineScope,
    private val crossSourceRetriever: CrossSourceRetriever? = null,
    private val settingsDao: SettingsDao? = null
) {
    private val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

    private var activeGenerationJob: Job? = null

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _streamingMessage = MutableStateFlow<StreamingAssistantState?>(null)
    val streamingMessage: StateFlow<StreamingAssistantState?> = _streamingMessage.asStateFlow()

    private val messageVersions = mutableMapOf<String, MutableList<String>>()
    private val activeVersionIndices = MutableStateFlow<Map<String, Int>>(emptyMap())

    fun switchMessageVersion(sessionId: String? = null, messageId: String, newIndex: Int) {
        val versions = messageVersions[messageId] ?: return
        if (newIndex in versions.indices) {
            activeVersionIndices.value = activeVersionIndices.value + (messageId to newIndex)
            val targetText = versions[newIndex]
            if (sessionId != null) {
                scope.launch(Dispatchers.IO) {
                    chatDao.updateMessageContent(messageId, targetText, isComplete = true)
                    val allMessages = chatDao.getMessages(sessionId)
                    val msg = allMessages.firstOrNull { it.id == messageId }
                    if (msg != null) {
                        if (msg.isUser) {
                            val asstMsg = allMessages.firstOrNull { !it.isUser && it.timestamp > msg.timestamp }
                            if (asstMsg != null) {
                                val asstVersions = messageVersions[asstMsg.id]
                                if (!asstVersions.isNullOrEmpty()) {
                                    val asstIdx = newIndex.coerceIn(0, asstVersions.size - 1)
                                    activeVersionIndices.value = activeVersionIndices.value + (asstMsg.id to asstIdx)
                                    chatDao.updateMessageContent(asstMsg.id, asstVersions[asstIdx], isComplete = true)
                                }
                            }
                        } else {
                            val userMsg = allMessages.lastOrNull { it.isUser && it.timestamp < msg.timestamp }
                            if (userMsg != null) {
                                val userVersions = messageVersions[userMsg.id]
                                if (!userVersions.isNullOrEmpty()) {
                                    val userIdx = newIndex.coerceIn(0, userVersions.size - 1)
                                    activeVersionIndices.value = activeVersionIndices.value + (userMsg.id to userIdx)
                                    chatDao.updateMessageContent(userMsg.id, userVersions[userIdx], isComplete = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun switchMessageVersion(messageId: String, newIndex: Int) {
        switchMessageVersion(null, messageId, newIndex)
    }

    fun getMessagesFlow(sessionId: String): Flow<List<ChatMessage>> {
        return combine(chatDao.getMessagesFlow(sessionId), _streamingMessage, activeVersionIndices) { entities, streaming, versionIndices ->
            val hasStreaming = streaming != null && streaming.sessionId == sessionId
            val list = ArrayList<ChatMessage>(entities.size + (if (hasStreaming && entities.none { it.id == streaming?.messageId }) 1 else 0))
            var matchedStreaming = false

            for (entity in entities) {
                val (cleanSourcePage, validation) = com.openfield.app.feature.document.rag.CitationValidationResult.decodeFromSourcePage(entity.sourcePage)
                val isThisStreaming = hasStreaming && streaming?.messageId == entity.id
                if (isThisStreaming) matchedStreaming = true

                val storedVersions = messageVersions.getOrPut(entity.id) { mutableListOf(entity.text) }
                if (entity.text.isNotBlank() && !storedVersions.contains(entity.text)) {
                    storedVersions.add(entity.text)
                }
                val activeIdx = (versionIndices[entity.id] ?: (storedVersions.size - 1)).coerceIn(0, maxOf(0, storedVersions.size - 1))
                val displayText = if (isThisStreaming && streaming != null) streaming.text else storedVersions.getOrElse(activeIdx) { entity.text }

                list.add(
                    ChatMessage(
                        id = entity.id,
                        isUser = entity.isUser,
                        text = displayText,
                        timestamp = formatTimestamp(entity.timestamp),
                        steps = emptyList(),
                        imageUri = entity.imageUri,
                        sourcePage = cleanSourcePage,
                        citationValidation = validation,
                        isComplete = if (isThisStreaming && streaming != null) streaming.isComplete else entity.isComplete,
                        versions = storedVersions.toList(),
                        currentVersionIndex = activeIdx
                    )
                )
            }

            if (hasStreaming && !matchedStreaming && streaming != null) {
                list.add(
                    ChatMessage(
                        id = streaming.messageId,
                        isUser = false,
                        text = streaming.text,
                        timestamp = formatTimestamp(System.currentTimeMillis()),
                        steps = emptyList(),
                        imageUri = null,
                        sourcePage = null,
                        citationValidation = null,
                        isComplete = streaming.isComplete,
                        versions = listOf(streaming.text),
                        currentVersionIndex = 0
                    )
                )
            }

            list
        }
    }

    fun sendMessage(
        sessionId: String,
        userPrompt: String,
        language: String? = null,
        responseLength: String? = null,
        explanationLevel: String? = null,
        measurementUnits: String? = null,
        customMemory: String? = null,
        imageUri: String? = null,
        knowledgeScopeId: String? = null,
        knowledgeScopeTitle: String? = null,
        mode: String? = null
    ) {
        if (userPrompt.isBlank() && imageUri.isNullOrBlank()) return
        startGeneration(
            sessionId = sessionId,
            userPrompt = userPrompt.trim(),
            insertUserMessage = true,
            language = language,
            responseLength = responseLength,
            explanationLevel = explanationLevel,
            measurementUnits = measurementUnits,
            customMemory = customMemory,
            imageUri = imageUri,
            knowledgeScopeId = knowledgeScopeId,
            knowledgeScopeTitle = knowledgeScopeTitle,
            mode = mode
        )
    }

    private fun startGeneration(
        sessionId: String,
        userPrompt: String,
        insertUserMessage: Boolean,
        language: String? = null,
        responseLength: String? = null,
        explanationLevel: String? = null,
        measurementUnits: String? = null,
        customMemory: String? = null,
        imageUri: String? = null,
        knowledgeScopeId: String? = null,
        knowledgeScopeTitle: String? = null,
        mode: String? = null,
        targetAssistantMsgId: String? = null
    ) {
        val assistantMsgId = targetAssistantMsgId ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        activeGenerationJob?.cancel()
        _isGenerating.value = true
        activeGenerationJob = scope.launch(Dispatchers.IO) {
            val thisJob = coroutineContext.job
            val userMsgId = UUID.randomUUID().toString()
            if (insertUserMessage) {
                chatDao.insertMessage(
                    ChatMessageEntity(
                        id = userMsgId,
                        sessionId = sessionId,
                        isUser = true,
                        text = userPrompt,
                        timestamp = now,
                        imageUri = imageUri,
                        isComplete = true
                    )
                )
                if (userPrompt.isNotBlank() && settingsDao != null) {
                    val facts = com.openfield.app.feature.ai.context.LocalMemoryExtractor.extractDurableFacts(userPrompt)
                    if (facts.isNotEmpty()) {
                        com.openfield.app.feature.ai.context.LocalMemoryExtractor.saveFacts(settingsDao, facts)
                    }
                }
            }

            val history = chatDao.getMessages(sessionId).filter { it.id != assistantMsgId && it.id != userMsgId }
            val resolvedIntent = com.openfield.app.feature.ai.context.ConversationContextPipeline.resolveIntent(userPrompt, mode, history)
            val resolvedMode = when {
                !imageUri.isNullOrBlank() -> "IMAGE"
                !knowledgeScopeId.isNullOrBlank() -> "DOCUMENT"
                mode != null -> mode
                resolvedIntent.intent == com.openfield.app.feature.ai.context.UserIntent.DIAGNOSTIC_TROUBLESHOOT -> "SOLVE"
                resolvedIntent.intent == com.openfield.app.feature.ai.context.UserIntent.STRUCTURED_LESSON ||
                resolvedIntent.intent == com.openfield.app.feature.ai.context.UserIntent.WORKFLOW_PROCESS ||
                resolvedIntent.intent == com.openfield.app.feature.ai.context.UserIntent.SYSTEM_ARCHITECTURE ||
                resolvedIntent.intent == com.openfield.app.feature.ai.context.UserIntent.CONCEPT_COMPARISON ||
                resolvedIntent.intent == com.openfield.app.feature.ai.context.UserIntent.DIAGRAM_SCHEMATIC -> "EXPLAIN"
                resolvedIntent.intent == com.openfield.app.feature.ai.context.UserIntent.CODE_ONLY -> "CODE"
                else -> null
            }

            if (targetAssistantMsgId == null) {
                chatDao.insertMessage(
                    ChatMessageEntity(
                        id = assistantMsgId,
                        sessionId = sessionId,
                        isUser = false,
                        text = "",
                        timestamp = now + 1,
                        stepsJson = if (resolvedMode != null) "MODE:$resolvedMode" else null,
                        isComplete = false
                    )
                )
            } else {
                chatDao.updateMessageContent(assistantMsgId, "", isComplete = false)
            }

            chatDao.getSession(sessionId)?.let { session ->
                val isFirstMessage = session.messageCount == 0
                val displayTitle = if (userPrompt.isNotBlank()) userPrompt else "Image Analysis"
                chatDao.updateSession(
                    session.copy(
                        title = if (isFirstMessage && session.title.equals("New chat", ignoreCase = true)) {
                            Markdown.preview(displayTitle, 40)
                        } else session.title,
                        preview = Markdown.preview(displayTitle, 60),
                        lastUpdated = now,
                        messageCount = session.messageCount + if (insertUserMessage) 2 else 1
                    )
                )
            }

            if (!orchestrator.awaitReady()) {
                chatDao.updateMessageContent(
                    assistantMsgId,
                    "The on-device AI model isn't loaded yet. Open **AI Model Management** to download or load the model, then try again.",
                    isComplete = true
                )
                _isGenerating.value = false
                return@launch
            }

            _streamingMessage.value = StreamingAssistantState(
                sessionId = sessionId,
                messageId = assistantMsgId,
                text = "",
                isComplete = false
            )

            val accumulated = StringBuilder()
            var lastCheckpoint = System.currentTimeMillis()
            var activeEvidence: List<com.openfield.app.core.model.KnowledgeEvidence>? = null
            var baseCitationLabel: String? = null
            try {
                val flow: Flow<String> = when {
                    !imageUri.isNullOrBlank() -> {
                        orchestrator.streamImageAnalysis(
                            imagePath = imageUri,
                            userQuestion = userPrompt.ifBlank { "Describe and analyze this image in detail." }
                        )
                    }
                    resolvedMode.equals("IMAGE", ignoreCase = true) -> {
                        val prompt = "You are an expert visual diagnosis assistant. The user is asking about visual diagnosis, image details, or camera observations:\n\n$userPrompt"
                        orchestrator.aiEngine.generateConversationStream(sessionId, prompt, ModeConfigRegistry.get(OpenFieldMode.ANALYZE_IMAGE).defaultGenConfig)
                    }
                    !knowledgeScopeId.isNullOrBlank() && crossSourceRetriever != null -> {
                        val evidence = crossSourceRetriever.retrieveEvidence(userPrompt, listOf(knowledgeScopeId), maxTotalChunks = 5)
                        if (evidence.isNotEmpty()) {
                            activeEvidence = evidence
                            val excerpts = evidence.map { Pair(it.pageNumber ?: 1, it.text) }
                            val pages = evidence.mapNotNull { it.pageNumber }.distinct().sorted().joinToString(", ") { "p. $it" }
                            val citation = if (pages.isNotBlank()) {
                                "${knowledgeScopeTitle ?: evidence.first().sourceTitle} • $pages"
                            } else {
                                knowledgeScopeTitle ?: evidence.first().sourceTitle
                            }
                            baseCitationLabel = citation
                            chatDao.updateMessageSourcePage(assistantMsgId, citation)
                            orchestrator.streamDocumentQa(
                                documentName = knowledgeScopeTitle ?: evidence.first().sourceTitle,
                                excerptsWithPages = excerpts,
                                question = userPrompt
                            )
                        } else {
                            orchestrator.streamAskAi(
                                sessionId = sessionId,
                                userPrompt = userPrompt,
                                language = language,
                                responseLength = responseLength,
                                explanationLevel = explanationLevel,
                                measurementUnits = measurementUnits,
                                customMemory = customMemory
                            )
                        }
                    }
                    resolvedMode.equals("WRITE", ignoreCase = true) -> {
                        val prompt = "You are a professional writing assistant in Create & Write studio. Produce a clear, polished, well-structured draft for the following request. Include an engaging title and clear sections:\n\n$userPrompt"
                        orchestrator.aiEngine.generateConversationStream(sessionId, prompt, ModeConfigRegistry.get(OpenFieldMode.CREATE_WRITE).defaultGenConfig)
                    }
                    resolvedMode.equals("SUMMARIZE", ignoreCase = true) -> {
                        val prompt = "Provide a structured executive summary and key takeaways of the following content:\n\n$userPrompt"
                        orchestrator.aiEngine.generateConversationStream(sessionId, prompt, ModeConfigRegistry.get(OpenFieldMode.ASK_AI).defaultGenConfig)
                    }
                    resolvedMode.equals("TRANSLATE", ignoreCase = true) -> {
                        val targetLang = language ?: "Spanish"
                        val prompt = "Translate the following text accurately into $targetLang. Output only the clear translation without chat filler:\n\n$userPrompt"
                        orchestrator.aiEngine.generateConversationStream(sessionId, prompt, ModeConfigRegistry.get(OpenFieldMode.ASK_AI).defaultGenConfig)
                    }
                    else -> {
                        val level = when {
                            explanationLevel?.contains("adv", true) == true -> LearningLevel.ADVANCED
                            explanationLevel?.contains("inter", true) == true -> LearningLevel.INTERMEDIATE
                            else -> LearningLevel.BEGINNER
                        }
                        val prompt = com.openfield.app.feature.ai.context.ConversationContextPipeline.buildContextAwarePrompt(
                            userPrompt = userPrompt,
                            mode = resolvedMode,
                            history = history,
                            level = level,
                            responseLength = responseLength,
                            language = language,
                            customMemory = customMemory
                        )
                        val baseGenConfig = when (resolvedIntent.intent) {
                            com.openfield.app.feature.ai.context.UserIntent.DIAGNOSTIC_TROUBLESHOOT ->
                                ModeConfigRegistry.get(OpenFieldMode.SOLVE_PROBLEM).defaultGenConfig
                            com.openfield.app.feature.ai.context.UserIntent.STRUCTURED_LESSON,
                            com.openfield.app.feature.ai.context.UserIntent.WORKFLOW_PROCESS,
                            com.openfield.app.feature.ai.context.UserIntent.SYSTEM_ARCHITECTURE,
                            com.openfield.app.feature.ai.context.UserIntent.CONCEPT_COMPARISON,
                            com.openfield.app.feature.ai.context.UserIntent.DIAGRAM_SCHEMATIC,
                            com.openfield.app.feature.ai.context.UserIntent.SIMPLIFIED_EXPLANATION ->
                                ModeConfigRegistry.get(OpenFieldMode.LEARN_EXPLAIN).defaultGenConfig
                            else ->
                                ModeConfigRegistry.get(OpenFieldMode.ASK_AI).defaultGenConfig
                        }
                        val dynamicMaxTokens = when {
                            responseLength?.contains("concise", ignoreCase = true) == true -> 450
                            level == LearningLevel.ADVANCED || responseLength?.contains("detail", ignoreCase = true) == true -> 2048
                            level == LearningLevel.INTERMEDIATE -> 1200
                            else -> baseGenConfig.maxTokens
                        }
                        val genConfig = baseGenConfig.copy(maxTokens = dynamicMaxTokens)
                        orchestrator.aiEngine.generateConversationStream(sessionId, prompt, genConfig)
                    }
                }

                flow.collect { token ->
                    accumulated.append(token)
                    _streamingMessage.value = StreamingAssistantState(
                        sessionId = sessionId,
                        messageId = assistantMsgId,
                        text = accumulated.toString(),
                        isComplete = false
                    )
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastCheckpoint >= CHECKPOINT_INTERVAL_MS) {
                        lastCheckpoint = nowMs
                        chatDao.updateMessageContent(assistantMsgId, accumulated.toString(), isComplete = false)
                    }
                }
            } catch (e: CancellationException) {
                // Stopped by the user — keep whatever was generated.
            } catch (e: Exception) {
                if (accumulated.isBlank()) accumulated.append("Sorry, something went wrong while generating a reply: ${e.message}")
            } finally {
                withContext(NonCancellable) {
                    val finalText = accumulated.toString().trim().ifEmpty { "_Response stopped._" }
                    chatDao.updateMessageContent(assistantMsgId, finalText, isComplete = true)
                    val versions = messageVersions.getOrPut(assistantMsgId) { mutableListOf() }
                    if (!versions.contains(finalText)) versions.add(finalText)
                    activeVersionIndices.value = activeVersionIndices.value + (assistantMsgId to (versions.size - 1))
                    _streamingMessage.value = null

                    val evidenceList = activeEvidence
                    val citationLabel = baseCitationLabel
                    if (!evidenceList.isNullOrEmpty() && citationLabel != null) {
                        val validation = com.openfield.app.feature.document.rag.CitationValidator.validate(finalText, evidenceList)
                        val encodedSourcePage = validation.encodeToSourcePage(citationLabel)
                        chatDao.updateMessageSourcePage(assistantMsgId, encodedSourcePage)
                    }

                    chatDao.getSession(sessionId)?.let { session ->
                        chatDao.updateSession(session.copy(preview = Markdown.preview(finalText, 60)))
                    }
                    if (activeGenerationJob === thisJob) _isGenerating.value = false
                }
            }
        }
    }

    fun editAndBranchMessage(
        sessionId: String,
        userMessageId: String,
        revisedText: String,
        language: String? = null,
        responseLength: String? = null,
        explanationLevel: String? = null,
        measurementUnits: String? = null,
        customMemory: String? = null,
        mode: String? = null
    ) {
        scope.launch(Dispatchers.IO) {
            val allMessages = chatDao.getMessages(sessionId)
            val userMsg = allMessages.firstOrNull { it.id == userMessageId } ?: return@launch
            val assistantMsg = allMessages.firstOrNull { !it.isUser && it.timestamp > userMsg.timestamp }

            // 1. Version user message
            val userVersions = messageVersions.getOrPut(userMsg.id) { mutableListOf() }
            if (userMsg.text.isNotBlank() && !userVersions.contains(userMsg.text)) {
                userVersions.add(userMsg.text)
            }
            if (!userVersions.contains(revisedText)) {
                userVersions.add(revisedText)
            }
            val newUserIdx = userVersions.indexOf(revisedText)
            activeVersionIndices.value = activeVersionIndices.value + (userMsg.id to newUserIdx)
            chatDao.updateMessageContent(userMsg.id, revisedText, isComplete = true)

            // 2. Version assistant message and overwrite in-place
            if (assistantMsg != null) {
                val asstVersions = messageVersions.getOrPut(assistantMsg.id) { mutableListOf() }
                if (assistantMsg.text.isNotBlank() && !asstVersions.contains(assistantMsg.text)) {
                    asstVersions.add(assistantMsg.text)
                }

                // Delete any trailing downstream messages after assistantMsg
                val downstream = allMessages.filter { it.timestamp > assistantMsg.timestamp }
                for (d in downstream) {
                    chatDao.deleteMessage(d.id)
                }

                chatDao.updateMessageContent(assistantMsg.id, "", isComplete = false)

                startGeneration(
                    sessionId = sessionId,
                    userPrompt = revisedText,
                    insertUserMessage = false,
                    language = language,
                    responseLength = responseLength,
                    explanationLevel = explanationLevel,
                    measurementUnits = measurementUnits,
                    customMemory = customMemory,
                    mode = mode,
                    targetAssistantMsgId = assistantMsg.id
                )
            } else {
                startGeneration(
                    sessionId = sessionId,
                    userPrompt = revisedText,
                    insertUserMessage = false,
                    language = language,
                    responseLength = responseLength,
                    explanationLevel = explanationLevel,
                    measurementUnits = measurementUnits,
                    customMemory = customMemory,
                    mode = mode
                )
            }
        }
    }

    fun regenerateLastResponse(sessionId: String) {
        scope.launch(Dispatchers.IO) {
            val messages = chatDao.getMessages(sessionId)
            val lastUserMsg = messages.lastOrNull { it.isUser } ?: return@launch
            val assistantMessages = messages.filter { !it.isUser && it.timestamp > lastUserMsg.timestamp }
            for (msg in assistantMessages) {
                if (msg.text.isNotBlank()) {
                    val versions = messageVersions.getOrPut(msg.id) { mutableListOf() }
                    if (!versions.contains(msg.text)) versions.add(msg.text)
                }
                chatDao.deleteMessage(msg.id)
            }
            startGeneration(sessionId, lastUserMsg.text, insertUserMessage = false)
        }
    }

    fun stopGeneration() {
        orchestrator.cancelGeneration()
        activeGenerationJob?.cancel()
        _streamingMessage.value = null
    }

    private companion object {
        const val CHECKPOINT_INTERVAL_MS = 4000L
    }

    fun clearSession(sessionId: String) {
        scope.launch(Dispatchers.IO) {
            chatDao.deleteMessagesForSession(sessionId)
            chatDao.getSession(sessionId)?.let {
                chatDao.updateSession(it.copy(preview = "No messages", messageCount = 0))
            }
        }
    }

    private fun formatTimestamp(millis: Long): String {
        return try {
            val now = System.currentTimeMillis()
            val diff = now - millis
            if (diff < 60_000) "Just now"
            else if (diff < 24 * 3600 * 1000) timeFormat.format(Date(millis))
            else dateFormat.format(Date(millis))
        } catch (e: Exception) {
            ""
        }
    }
}
