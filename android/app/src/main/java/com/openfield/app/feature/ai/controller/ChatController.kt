package com.openfield.app.feature.ai.controller

import com.openfield.app.core.model.ChatMessage
import com.openfield.app.core.text.Markdown
import com.openfield.app.data.local.dao.ChatDao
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class ChatController(
    private val chatDao: ChatDao,
    private val orchestrator: AiOrchestrator,
    private val scope: CoroutineScope,
    private val crossSourceRetriever: CrossSourceRetriever? = null
) {
    private val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

    private var activeGenerationJob: Job? = null

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    fun getMessagesFlow(sessionId: String): Flow<List<ChatMessage>> {
        return chatDao.getMessagesFlow(sessionId).map { entities ->
            entities.map { entity ->
                val (cleanSourcePage, validation) = com.openfield.app.feature.document.rag.CitationValidationResult.decodeFromSourcePage(entity.sourcePage)
                ChatMessage(
                    id = entity.id,
                    isUser = entity.isUser,
                    text = entity.text,
                    timestamp = formatTimestamp(entity.timestamp),
                    steps = emptyList(),
                    imageUri = entity.imageUri,
                    sourcePage = cleanSourcePage,
                    citationValidation = validation,
                    isComplete = entity.isComplete
                )
            }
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
        mode: String? = null
    ) {
        val assistantMsgId = UUID.randomUUID().toString()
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

            val accumulated = StringBuilder()
            var lastWrite = 0L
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
                            language = language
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
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastWrite >= STREAM_WRITE_INTERVAL_MS) {
                        lastWrite = nowMs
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

    fun regenerateLastResponse(sessionId: String) {
        scope.launch(Dispatchers.IO) {
            val messages = chatDao.getMessages(sessionId)
            val lastUserMsg = messages.lastOrNull { it.isUser } ?: return@launch
            messages.filter { !it.isUser && it.timestamp > lastUserMsg.timestamp }
                .forEach { chatDao.deleteMessage(it.id) }
            startGeneration(sessionId, lastUserMsg.text, insertUserMessage = false)
        }
    }

    fun stopGeneration() {
        orchestrator.cancelGeneration()
        activeGenerationJob?.cancel()
    }

    private companion object {
        const val STREAM_WRITE_INTERVAL_MS = 160L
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
