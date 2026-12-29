package com.openfield.app.data.repository

import android.annotation.SuppressLint

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.openfield.app.core.components.StepItem
import com.openfield.app.core.model.AiToolItem
import com.openfield.app.core.model.ChatMessage
import com.openfield.app.core.model.ChatSession
import com.openfield.app.core.model.DocumentItem
import com.openfield.app.core.model.ImageAnalysisResult
import com.openfield.app.core.model.KnowledgeCollection
import com.openfield.app.core.model.KnowledgePack
import com.openfield.app.core.model.KnowledgeSource
import com.openfield.app.core.model.LearningTopic
import com.openfield.app.core.model.ToolFilterCategory
import com.openfield.app.core.model.TroubleshootStep
import com.openfield.app.core.text.Markdown
import com.openfield.app.data.local.OpenFieldDatabase
import com.openfield.app.data.local.entity.ChatMessageEntity
import com.openfield.app.data.local.entity.ChatSessionEntity
import com.openfield.app.data.local.entity.CollectionSourceCrossRefEntity
import com.openfield.app.data.local.entity.DocumentEntity
import com.openfield.app.data.local.entity.KnowledgeCollectionEntity
import com.openfield.app.data.local.entity.KnowledgePackArticleEntity
import com.openfield.app.data.local.entity.SavedAnswerEntity
import com.openfield.app.feature.library.KnowledgePackInstallResult
import com.openfield.app.feature.ai.controller.ChatController
import com.openfield.app.feature.ai.controller.DocumentQaController
import com.openfield.app.feature.ai.controller.ImageAnalysisController
import com.openfield.app.feature.ai.controller.LearningController
import com.openfield.app.feature.ai.controller.TroubleshootingController
import com.openfield.app.feature.ai.controller.WritingController
import com.openfield.app.feature.ai.mode.LenientJson
import com.openfield.app.feature.ai.engine.AiEngineState
import com.openfield.app.feature.ai.engine.AiGenerationConfig
import com.openfield.app.feature.ai.engine.LocalAiEngine
import com.openfield.app.feature.ai.mode.AiOrchestrator
import com.openfield.app.feature.ai.mode.PromptBuilder
import com.openfield.app.feature.ai.mode.StructuredOutputParser
import com.openfield.app.feature.ai.model.ModelRepository
import com.openfield.app.feature.tasks.TaskPlan
import com.openfield.app.feature.ai.tools.ExplainConceptUseCase
import com.openfield.app.feature.ai.tools.ReframeUseCase
import com.openfield.app.feature.ai.tools.SummarizeUseCase
import com.openfield.app.feature.ai.tools.TaskPlannerUseCase
import com.openfield.app.feature.ai.tools.TranslateUseCase
import com.openfield.app.feature.ai.tools.WriteContentUseCase
import com.openfield.app.feature.document.rag.CrossSourceRetriever
import com.openfield.app.feature.document.rag.DocumentChunker
import com.openfield.app.feature.document.rag.DocumentQaUseCase
import com.openfield.app.feature.document.rag.DocumentRetriever
import com.openfield.app.feature.document.rag.PdfTextExtractor
import com.openfield.app.feature.document.rag.UnifiedSearchEngine
import com.openfield.app.feature.library.KnowledgePackManager
import com.openfield.app.feature.problem.ProblemSolverUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class AppSettings(
    val offlineMode: Boolean = true,
    val selectedModel: String = "Gemma 4 E2B IT (Local)",
    val availableModels: List<String> = listOf("Gemma 4 E2B IT"),
    val language: String = "English",
    val themeMode: String = "System Default",
    val telemetryEnabled: Boolean = false,
    val preferredExplanationLevel: String = "Beginner",
    val preferredResponseLength: String = "Balanced",
    val preferredWritingTone: String = "Professional",
    val preferredMeasurementUnits: String = "Metric",
    val preferredFormattingStyle: String = "Standard",
    val userCustomMemory: String = ""
)

class OpenFieldRepository(
    private val context: Context,
    val database: OpenFieldDatabase,
    val modelRepository: ModelRepository,
    val aiEngine: LocalAiEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    private val dateFormat = ThreadLocal.withInitial { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

    val pdfExtractor = PdfTextExtractor(context)
    val documentChunker = DocumentChunker()
    val documentRetriever = DocumentRetriever(database.documentDao())
    val documentQaUseCase = DocumentQaUseCase(database.documentDao(), documentRetriever, aiEngine)

    val summarizeUseCase = SummarizeUseCase(aiEngine)
    val explainUseCase = ExplainConceptUseCase(aiEngine)
    val translateUseCase = TranslateUseCase(aiEngine)
    val reframeUseCase = ReframeUseCase(aiEngine)
    val writeContentUseCase = WriteContentUseCase(aiEngine)
    val taskPlannerUseCase = TaskPlannerUseCase(aiEngine)
    val problemSolverUseCase = ProblemSolverUseCase(aiEngine)

    // Shared AI Orchestration & Mode Controllers
    val orchestrator = AiOrchestrator(
        aiEngine = aiEngine,
        modelFileProvider = { modelRepository.getActiveModelFile() }
    )
    val crossSourceRetriever = CrossSourceRetriever(
        database.documentDao(),
        database.knowledgePackDao(),
        database.modeSessionDao(),
        database.chatDao()
    )
    val appPluginManager = com.openfield.app.feature.plugins.AppPluginManager(context)
    val chatController = ChatController(database.chatDao(), orchestrator, scope, crossSourceRetriever, database.settingsDao(), appPluginManager)
    val imageAnalysisHistoryManager = com.openfield.app.feature.image.ImageAnalysisHistoryManager(
        settingsDao = database.settingsDao(),
        historyDir = java.io.File(context.filesDir, "image_history"),
        scope = scope
    )
    val imageAnalysisController = ImageAnalysisController(orchestrator, scope, imageAnalysisHistoryManager)
    val toolHistoryManager = com.openfield.app.feature.tools.ToolHistoryManager(
        settingsDao = database.settingsDao(),
        scope = scope
    )
    val documentQaHistoryManager = com.openfield.app.feature.document.QaThreadHistoryManager(
        settingsDao = database.settingsDao(),
        settingsKey = com.openfield.app.feature.document.QaThreadHistoryManager.DOC_QA_KEY,
        scope = scope
    )
    val crossSourceQaHistoryManager = com.openfield.app.feature.document.QaThreadHistoryManager(
        settingsDao = database.settingsDao(),
        settingsKey = com.openfield.app.feature.document.QaThreadHistoryManager.CROSS_SOURCE_QA_KEY,
        scope = scope
    )
    val documentQaController = DocumentQaController(
        database.documentDao(),
        documentRetriever,
        pdfExtractor,
        documentChunker,
        orchestrator,
        scope,
        documentQaHistoryManager
    )
    val troubleshootingController = TroubleshootingController(orchestrator, database.modeSessionDao(), scope)
    val learningController = LearningController(orchestrator, database.modeSessionDao(), scope)
    val writingController = WritingController(orchestrator, database.modeSessionDao(), scope, database.collectionDao())

    val voiceLanguageManager = com.openfield.app.feature.voice.VoiceLanguageManager(context)
    val voiceInputManager = com.openfield.app.feature.voice.VoiceInputManager(context, voiceLanguageManager)
    val knowledgePackManager = KnowledgePackManager(database.knowledgePackDao(), database.collectionDao())

    // Phase 3 Unified Personal Knowledge System
    val collectionDao = database.collectionDao()
    val knowledgeSourceRegistry = KnowledgeSourceRegistry(
        database.documentDao(),
        database.chatDao(),
        database.modeSessionDao(),
        database.knowledgePackDao(),
        database.collectionDao()
    )
    val unifiedSearchEngine = UnifiedSearchEngine(
        database.documentDao(),
        database.chatDao(),
        database.modeSessionDao(),
        database.knowledgePackDao()
    )
    val crossSourceQaController = com.openfield.app.feature.ai.controller.CrossSourceQaController(
        crossSourceRetriever,
        orchestrator,
        scope,
        crossSourceQaHistoryManager
    )
    val localMemoryManager = com.openfield.app.feature.ai.memory.LocalMemoryManager(
        database.settingsDao(),
        scope
    )
    val sharedContextManager = com.openfield.app.feature.ai.context.SharedContextManager(
        database.taskSessionDao(),
        scope
    )
    val backupManager = com.openfield.app.data.local.BackupManager(database)

    // Reactive Collections Flow
    val collections: StateFlow<List<KnowledgeCollection>> = database.collectionDao().getCollectionsFlow()
        .map { entities ->
            entities.map { entity ->
                val count = database.collectionDao().getSourceCountForCollection(entity.id)
                KnowledgeCollection(
                    id = entity.id,
                    name = entity.name,
                    description = entity.description,
                    colorHex = entity.colorHex,
                    sourceCount = count,
                    createdAt = entity.createdAt,
                    updatedAt = entity.updatedAt
                )
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    suspend fun createCollection(name: String, description: String, colorHex: Long): String {
        val id = "col_${System.currentTimeMillis()}"
        val entity = KnowledgeCollectionEntity(
            id = id,
            name = name,
            description = description,
            colorHex = colorHex
        )
        database.collectionDao().insertCollection(entity)
        return id
    }

    suspend fun deleteCollection(id: String) {
        database.collectionDao().deleteCollection(id)
    }

    val tasks: StateFlow<List<com.openfield.app.data.local.entity.TaskItemEntity>> = database.taskDao().getAllTasksFlow()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    suspend fun createTask(
        title: String,
        description: String,
        priority: String = "MEDIUM",
        subtaskTitles: List<String> = emptyList(),
        dueDate: Long? = null
    ): String {
        val taskId = "task_${System.currentTimeMillis()}"
        val subtasks = subtaskTitles.mapIndexed { idx, stTitle ->
            mapOf("id" to "st_${taskId}_$idx", "title" to stTitle, "isCompleted" to false)
        }
        val subtasksJson = LenientJson.write(subtasks)
        val entity = com.openfield.app.data.local.entity.TaskItemEntity(
            id = taskId,
            title = title,
            description = description,
            status = "PENDING",
            priority = priority,
            dueDate = dueDate,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            subtasksJson = subtasksJson
        )
        database.taskDao().insertTask(entity)
        if (dueDate != null) {
            runCatching {
                com.openfield.app.feature.tasks.TaskReminderScheduler.scheduleReminder(context, taskId, title, dueDate)
            }
        }
        return taskId
    }

    suspend fun toggleSubtask(taskId: String, subtaskId: String) {
        val task = database.taskDao().getTaskById(taskId) ?: return
        val rawList = (LenientJson.parse(task.subtasksJson) as? List<*>) ?: return
        val updated = rawList.map { item ->
            val map = (item as? Map<*, *>)?.toMutableMap() ?: return@map item
            if (map["id"] == subtaskId) {
                val current = map["isCompleted"] as? Boolean ?: false
                map["isCompleted"] = !current
            }
            map
        }
        val anyDone = updated.any { (it as? Map<*, *>)?.get("isCompleted") == true }
        val allDone = updated.all { (it as? Map<*, *>)?.get("isCompleted") == true }
        val newStatus = when {
            allDone && updated.isNotEmpty() -> "COMPLETED"
            anyDone -> "IN_PROGRESS"
            else -> "PENDING"
        }
        database.taskDao().updateTask(
            task.copy(
                subtasksJson = LenientJson.write(updated),
                status = newStatus,
                updatedAt = System.currentTimeMillis()
            )
        )
        if (newStatus == "COMPLETED") {
            runCatching {
                com.openfield.app.feature.tasks.TaskReminderScheduler.cancelReminder(context, taskId)
            }
        }
    }

    suspend fun deleteTask(taskId: String) {
        runCatching {
            com.openfield.app.feature.tasks.TaskReminderScheduler.cancelReminder(context, taskId)
        }
        database.taskDao().deleteTask(taskId)
    }

    suspend fun updateTask(
        taskId: String,
        title: String,
        description: String,
        priority: String,
        subtaskTitles: List<String>
    ) {
        val existing = database.taskDao().getTaskById(taskId) ?: return
        val existingSubtasks = (LenientJson.parse(existing.subtasksJson) as? List<*>) ?: emptyList<Any>()
        val existingCompletedMap = existingSubtasks.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val t = map["title"]?.toString() ?: return@mapNotNull null
            val done = map["isCompleted"] as? Boolean ?: false
            t to done
        }.toMap()

        val newSubtasks = subtaskTitles.mapIndexed { idx, stTitle ->
            val wasDone = existingCompletedMap[stTitle] ?: false
            mapOf("id" to "st_${taskId}_$idx", "title" to stTitle, "isCompleted" to wasDone)
        }
        val allDone = newSubtasks.all { it["isCompleted"] == true }
        val newStatus = if (allDone && newSubtasks.isNotEmpty()) "COMPLETED" else if (newSubtasks.any { it["isCompleted"] == true }) "IN_PROGRESS" else "PENDING"

        database.taskDao().updateTask(
            existing.copy(
                title = title,
                description = description,
                priority = priority,
                subtasksJson = LenientJson.write(newSubtasks),
                status = newStatus,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun planTaskWithAi(goalPrompt: String): TaskPlan? {
        val prompt = PromptBuilder.buildTaskPlanningPrompt(goalPrompt)
        val sb = StringBuilder()
        aiEngine.generateStream(prompt, AiGenerationConfig(temperature = 0.3, topP = 0.9)).collect { token ->
            sb.append(token)
        }
        return StructuredOutputParser.parseTaskPlan(sb.toString())
    }

    fun exportTaskToWriter(task: com.openfield.app.data.local.entity.TaskItemEntity) {
        val rawList = (LenientJson.parse(task.subtasksJson) as? List<*>) ?: emptyList<Any>()
        val subtasks = rawList.mapNotNull {
            val map = it as? Map<*, *> ?: return@mapNotNull null
            val title = map["title"]?.toString() ?: ""
            val isCompleted = map["isCompleted"] as? Boolean ?: false
            title to isCompleted
        }

        val checklistMarkdown = buildString {
            append("# Task: ${task.title}\n\n")
            if (task.description.isNotBlank()) {
                append("${task.description}\n\n")
            }
            append("**Priority:** ${task.priority} | **Status:** ${task.status}\n\n")
            append("### Action Checklist\n")
            if (subtasks.isEmpty()) {
                append("_No individual action steps specified._\n")
            } else {
                subtasks.forEach { (stTitle, done) ->
                    val box = if (done) "[x]" else "[ ]"
                    append("- $box $stTitle\n")
                }
            }
        }
        sharedContextManager.handoffToWriter(
            title = "Task: ${task.title}",
            initialDraft = checklistMarkdown
        )
    }

    suspend fun addSourceToCollection(collectionId: String, sourceId: String, sourceType: String) {
        val ref = CollectionSourceCrossRefEntity(
            collectionId = collectionId,
            sourceId = sourceId,
            sourceType = sourceType
        )
        database.collectionDao().addSourceToCollection(ref)
    }

    suspend fun removeSourceFromCollection(collectionId: String, sourceId: String) {
        database.collectionDao().removeSourceFromCollection(collectionId, sourceId)
    }

    // Chat sessions & messages — backed by Room, no seed data.
    val sessions: StateFlow<List<ChatSession>> = database.chatDao().getSessionsFlow()
        .map { entities ->
            entities.map { entity ->
                ChatSession(
                    id = entity.id,
                    title = entity.title,
                    preview = entity.preview,
                    lastUpdated = formatTimestamp(entity.lastUpdated),
                    messageCount = entity.messageCount,
                    isPinned = entity.isPinned
                )
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())


    private val _currentImageAnalysis = MutableStateFlow<ImageAnalysisResult?>(null)
    val currentImageAnalysis: StateFlow<ImageAnalysisResult?> = _currentImageAnalysis.asStateFlow()

    private val _isAnalyzingImage = MutableStateFlow(false)
    val isAnalyzingImage: StateFlow<Boolean> = _isAnalyzingImage.asStateFlow()

    private val _savedImageAnalyses = MutableStateFlow<List<ImageAnalysisResult>>(emptyList())
    val savedImageAnalyses: StateFlow<List<ImageAnalysisResult>> = _savedImageAnalyses.asStateFlow()

    val documents: StateFlow<List<DocumentItem>> = database.documentDao().getDocumentsFlow()
        .map { entities ->
            entities.map { entity ->
                DocumentItem(
                    id = entity.id,
                    name = entity.name,
                    size = entity.formattedSize,
                    pageCount = entity.pageCount,
                    summary = entity.summary,
                    keyPoints = listOf(
                        "Pages: ${entity.pageCount}",
                        if (entity.isScanned) "Scanned document (OCR required)" else "Full text indexed locally"
                    ),
                    sampleQuestions = emptyList(),
                    isCustomImport = true
                )
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _troubleshootingSteps = MutableStateFlow<List<TroubleshootStep>>(emptyList())
    val troubleshootingSteps: StateFlow<List<TroubleshootStep>> = _troubleshootingSteps.asStateFlow()

    private val _currentStepIndex = MutableStateFlow(0)
    val currentStepIndex: StateFlow<Int> = _currentStepIndex.asStateFlow()

    private val _selectedOptions = MutableStateFlow<Map<Int, String>>(emptyMap())
    val selectedOptions: StateFlow<Map<Int, String>> = _selectedOptions.asStateFlow()

    private val _currentTopic = MutableStateFlow<LearningTopic?>(null)
    val currentTopic: StateFlow<LearningTopic?> = _currentTopic.asStateFlow()

    private val _tools = MutableStateFlow<List<AiToolItem>>(emptyList())
    val tools: StateFlow<List<AiToolItem>> = _tools.asStateFlow()

    val knowledgePacks: StateFlow<List<KnowledgePack>> = database.knowledgePackDao().getKnowledgePacksFlow()
        .map { entities ->
            entities.filter { it.isInstalled || KnowledgePackManager.isAvailableInCatalog(it.id) }.map { entity ->
                val manifest = KnowledgePackManager.CURATED_CATALOG.find { it.packId == entity.id }
                KnowledgePack(
                    id = entity.id,
                    title = entity.title,
                    description = entity.description,
                    size = entity.size,
                    isInstalled = entity.isInstalled,
                    category = entity.category,
                    iconColorHex = entity.iconColorHex,
                    topics = parseTopics(entity.topicsJson),
                    version = manifest?.version ?: "1.0.0"
                )
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val savedAnswers: StateFlow<List<SavedAnswerEntity>> = database.savedAnswerDao().getSavedAnswersFlow()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _settings = MutableStateFlow(AppSettings(offlineMode = voiceLanguageManager.offlineMode.value))
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    init {
        initTools()
        autoLoadModelIfInstalled()
        monitorInstalledModel()
        scope.launch(Dispatchers.IO) {
            val sDao = database.settingsDao()
            val savedTheme = sDao.getSetting("pref_theme_mode")
            val savedOffline = sDao.getSetting("pref_offline_mode")?.toBooleanStrictOrNull()
            val savedModel = sDao.getSetting("pref_selected_model")
            val savedLanguage = sDao.getSetting("pref_language")
            val savedExpLevel = sDao.getSetting("pref_explanation_level")
            val savedRespLen = sDao.getSetting("pref_response_length")
            val savedTone = sDao.getSetting("pref_writing_tone")
            val savedUnits = sDao.getSetting("pref_measurement_units")
            val savedFormat = sDao.getSetting("pref_formatting_style")
            val savedMemory = sDao.getSetting("pref_user_custom_memory")
            if (savedOffline != null) {
                voiceLanguageManager.setOfflineMode(savedOffline)
            }
            _settings.update { current ->
                current.copy(
                    offlineMode = savedOffline ?: current.offlineMode,
                    themeMode = savedTheme?.ifBlank { null } ?: current.themeMode,
                    selectedModel = savedModel?.ifBlank { null } ?: current.selectedModel,
                    language = savedLanguage?.ifBlank { null } ?: current.language,
                    preferredExplanationLevel = savedExpLevel?.ifBlank { null } ?: current.preferredExplanationLevel,
                    preferredResponseLength = savedRespLen?.ifBlank { null } ?: current.preferredResponseLength,
                    preferredWritingTone = savedTone?.ifBlank { null } ?: current.preferredWritingTone,
                    preferredMeasurementUnits = savedUnits?.ifBlank { null } ?: current.preferredMeasurementUnits,
                    preferredFormattingStyle = savedFormat?.ifBlank { null } ?: current.preferredFormattingStyle,
                    userCustomMemory = savedMemory ?: current.userCustomMemory
                )
            }
            knowledgePackManager.seedDefaultPacksIfEmpty()
        }
    }

    private fun monitorInstalledModel() {
        scope.launch {
            modelRepository.installationState.collect { state ->
                if (state is com.openfield.app.feature.ai.model.ModelInstallationState.Installed) {
                    if (!aiEngine.isReady() && aiEngine.engineState.value !is com.openfield.app.feature.ai.engine.AiEngineState.Loading) {
                        aiEngine.initialize(state.activeFile)
                    }
                }
            }
        }
    }

    private fun autoLoadModelIfInstalled() {
        scope.launch {
            val file = modelRepository.getActiveModelFile() ?: return@launch
            if (!aiEngine.isReady()) {
                aiEngine.initialize(file)
            }
        }
    }

    private suspend fun ensureEngineReady(): String? {
        val state = aiEngine.engineState.value
        if (state is AiEngineState.Ready || state is AiEngineState.Generating) return null

        return when (state) {
            is AiEngineState.Loading -> {
                val finalState = aiEngine.engineState.first {
                    it is AiEngineState.Ready || it is AiEngineState.Error
                }
                if (finalState is AiEngineState.Ready) null
                else "AI model failed to load: ${(finalState as? AiEngineState.Error)?.message ?: "unknown error"}"
            }
            is AiEngineState.Error -> "AI model error: ${state.message}. Please restart the app."
            else -> {
                if (modelRepository.getActiveModelFile() == null) {
                    "No on-device AI model is installed. Open AI Model Management to download or import the model."
                } else {
                    "AI model not ready. Please restart the app."
                }
            }
        }
    }

    /**
     * User-triggered engine initialization. Call from a visible UI action (the "Load model"
     * button in AI Model Management), never from the chat-send path, so that a native abort
     * is attributable to a specific user action.
     */
    suspend fun loadActiveModel(): Result<Unit> {
        val file = modelRepository.getActiveModelFile()
            ?: return Result.failure(IllegalStateException("No model installed"))
        return aiEngine.initialize(file)
    }

    private fun initTools() {
        _tools.value = listOf(
            AiToolItem(
                id = "image_analysis",
                title = "Image Analysis",
                description = "Identify, describe and get details from images",
                category = ToolFilterCategory.IMAGE,
                iconName = "image",
                inputPlaceholder = "Describe what you would like to analyze...",
                sampleInput = "",
                sampleOutput = ""
            ),
            AiToolItem(
                id = "doc_qa",
                title = "Document Q&A",
                description = "Ask questions about PDFs, manuals and notes",
                category = ToolFilterCategory.DOCUMENT,
                iconName = "document",
                inputPlaceholder = "Type a question regarding your document...",
                sampleInput = "",
                sampleOutput = ""
            ),
            AiToolItem(
                id = "summarize",
                title = "Summarize",
                description = "Get a short, clear summary of long content",
                category = ToolFilterCategory.TEXT,
                iconName = "summarize",
                inputPlaceholder = "Paste long text, articles, or notes to summarize...",
                sampleInput = "",
                sampleOutput = ""
            ),
            AiToolItem(
                id = "explain",
                title = "Explain",
                description = "Learn any topic in a simple way",
                category = ToolFilterCategory.TEXT,
                iconName = "explain",
                inputPlaceholder = "Enter any concept (e.g. Gravity, Wi-Fi, Electric motor, Quantum computing)...",
                sampleInput = "",
                sampleOutput = ""
            ),
            AiToolItem(
                id = "write_create",
                title = "Write & Create",
                description = "Help with writing, ideas and drafts",
                category = ToolFilterCategory.TEXT,
                iconName = "write",
                inputPlaceholder = "Describe what you want to write or outline...",
                sampleInput = "",
                sampleOutput = ""
            ),
            AiToolItem(
                id = "translate",
                title = "Translate",
                description = "Translate text between languages offline",
                category = ToolFilterCategory.TEXT,
                iconName = "translate",
                inputPlaceholder = "Enter text to translate offline...",
                sampleInput = "",
                sampleOutput = ""
            ),
            AiToolItem(
                id = "reframe",
                title = "Reframe / Improve",
                description = "Make text clearer, shorter or better",
                category = ToolFilterCategory.TEXT,
                iconName = "reframe",
                inputPlaceholder = "Paste text to improve...",
                sampleInput = "",
                sampleOutput = ""
            ),
            AiToolItem(
                id = "tasks",
                title = "Workflows & Checklists",
                description = "Automated checklists and action-oriented task planning",
                category = ToolFilterCategory.TEXT,
                iconName = "tasks",
                inputPlaceholder = "Describe task or workflow to plan...",
                sampleInput = "",
                sampleOutput = ""
            )
        )
    }

    // -------------------------------------------------------------
    // CHAT
    // -------------------------------------------------------------

    fun getSessionMessages(sessionId: String): Flow<List<ChatMessage>> =
        chatController.getMessagesFlow(sessionId, ::parseSteps)

    fun sendMessage(
        sessionId: String,
        userPrompt: String,
        imageUri: String? = null,
        knowledgeScopeId: String? = null,
        knowledgeScopeTitle: String? = null,
        mode: String? = null
    ) {
        val s = _settings.value
        val memoryContext = localMemoryManager.buildContextForPrompt()
        val combined = listOf(s.userCustomMemory, memoryContext).filter { it.isNotBlank() }.joinToString("\n").ifBlank { null }
        chatController.sendMessage(
            sessionId = sessionId,
            userPrompt = userPrompt,
            language = s.language,
            responseLength = s.preferredResponseLength,
            explanationLevel = s.preferredExplanationLevel,
            measurementUnits = s.preferredMeasurementUnits,
            customMemory = combined,
            imageUri = imageUri,
            knowledgeScopeId = knowledgeScopeId,
            knowledgeScopeTitle = knowledgeScopeTitle,
            mode = mode
        )
    }

    fun editAndBranchMessage(
        sessionId: String,
        userMessageId: String,
        revisedText: String,
        mode: String? = null
    ) {
        val s = _settings.value
        val memoryContext = localMemoryManager.buildContextForPrompt()
        val combined = listOf(s.userCustomMemory, memoryContext).filter { it.isNotBlank() }.joinToString("\n").ifBlank { null }
        chatController.editAndBranchMessage(
            sessionId = sessionId,
            userMessageId = userMessageId,
            revisedText = revisedText,
            language = s.language,
            responseLength = s.preferredResponseLength,
            explanationLevel = s.preferredExplanationLevel,
            measurementUnits = s.preferredMeasurementUnits,
            customMemory = combined,
            mode = mode
        )
    }

    suspend fun createNewSessionNow(title: String): String {
        val newId = UUID.randomUUID().toString()
        val entity = ChatSessionEntity(
            id = newId,
            title = title.ifBlank { "New chat" }.take(60),
            preview = "New conversation",
            lastUpdated = System.currentTimeMillis(),
            messageCount = 0
        )
        database.chatDao().insertSession(entity)
        return newId
    }

    suspend fun searchConversations(query: String): List<ChatSession> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext sessions.value
        val matches = database.chatDao().searchSessionsWithMessages(query)
        matches.map { entity ->
            ChatSession(
                id = entity.id,
                title = entity.title,
                preview = entity.preview,
                lastUpdated = formatTimestamp(entity.lastUpdated),
                messageCount = entity.messageCount,
                isPinned = entity.isPinned
            )
        }
    }

    fun deleteSession(sessionId: String) {
        scope.launch {
            database.chatDao().deleteSession(sessionId)
            database.chatDao().deleteMessagesForSession(sessionId)
            database.collectionDao().removeSourceFromAllCollections(sessionId, "CONVERSATION")
        }
    }

    fun renameSession(sessionId: String, newTitle: String) {
        if (newTitle.isBlank()) return
        scope.launch {
            val entity = database.chatDao().getSession(sessionId) ?: return@launch
            database.chatDao().updateSession(entity.copy(title = newTitle.trim()))
        }
    }

    fun togglePinSession(sessionId: String) {
        scope.launch {
            val entity = database.chatDao().getSession(sessionId) ?: return@launch
            database.chatDao().updateSession(entity.copy(isPinned = !entity.isPinned))
        }
    }

    fun clearSessionMessages(sessionId: String) {
        scope.launch {
            database.chatDao().deleteMessagesForSession(sessionId)
            val session = database.chatDao().getSession(sessionId)
            if (session != null) {
                database.chatDao().updateSession(session.copy(preview = "No messages", messageCount = 0))
            }
        }
    }

    // -------------------------------------------------------------
    // IMAGE ANALYSIS
    // -------------------------------------------------------------

    fun analyzeSelectedImage(uri: Uri, context: Context, prompt: String? = null) {
        imageAnalysisController.setImage(context, uri)
        imageAnalysisController.analyzeImage(prompt)
    }

    fun saveCurrentAnalysis() {
        val sections = imageAnalysisController.analysisSections.value ?: return
        val result = ImageAnalysisResult(
            id = UUID.randomUUID().toString(),
            title = sections.subject,
            commonName = sections.possibleIdentification?.let(Markdown::stripInline) ?: sections.subject,
            scientificName = "",
            family = "",
            keyFeatures = sections.importantDetails.map(Markdown::stripInline),
            safetyNotice = sections.uncertaintyAndLimitations?.let(Markdown::toPlainText).orEmpty(),
            imageUri = imageAnalysisController.selectedImageUri.value,
            rawText = imageAnalysisController.rawAnalysisText.value
        )
        _currentImageAnalysis.value = result
        _savedImageAnalyses.update { listOf(result) + it }
    }

    // -------------------------------------------------------------
    // DOCUMENTS (real PDFBox extraction + chunking)
    // -------------------------------------------------------------

    fun importRealDocument(context: Context, uri: Uri) {
        documentQaController.importPdf(context, uri)
    }

    fun deleteDocument(docId: String) {
        scope.launch {
            database.withTransaction {
                database.documentDao().deleteDocument(docId)
                database.documentDao().deleteChunksForDocument(docId)
                database.collectionDao().removeSourceFromAllCollections(docId, "DOCUMENT")
            }
        }
    }

    fun deleteWritingDraft(draftId: String) {
        scope.launch {
            database.withTransaction {
                database.modeSessionDao().deleteWritingDraft(draftId)
                database.collectionDao().removeSourceFromAllCollections(draftId, "NOTE")
            }
        }
    }

    // -------------------------------------------------------------
    // TROUBLESHOOTING — real on-device diagnostic generation
    // -------------------------------------------------------------

    fun startTroubleshootForProblem(problem: String) {
        scope.launch {
            val error = ensureEngineReady()
            if (error != null) {
                _troubleshootingSteps.value = listOf(
                    TroubleshootStep(
                        stepIndex = 1,
                        totalSteps = 1,
                        categoryTitle = "Guided Troubleshooting",
                        subtitle = error,
                        question = "AI model required",
                        options = emptyList()
                    )
                )
                _currentStepIndex.value = 0
                _selectedOptions.value = emptyMap()
                return@launch
            }

            val diagnosis = StringBuilder()
            try {
                problemSolverUseCase.diagnoseStream(problem).collect { token -> diagnosis.append(token) }
            } catch (e: Exception) {
                diagnosis.append("Failed to generate diagnostic: ${e.message}")
            }

            _troubleshootingSteps.value = listOf(
                TroubleshootStep(
                    stepIndex = 1,
                    totalSteps = 1,
                    categoryTitle = "Guided Troubleshooting",
                    subtitle = problem.take(120),
                    question = "Diagnostic result",
                    instruction = diagnosis.toString(),
                    options = emptyList(),
                    solutionRecommendation = null
                )
            )
            _currentStepIndex.value = 0
            _selectedOptions.value = emptyMap()
        }
    }

    fun getCurrentTroubleshootStep(): TroubleshootStep? {
        val steps = _troubleshootingSteps.value
        val index = _currentStepIndex.value
        return if (index in steps.indices) steps[index] else null
    }

    fun selectTroubleshootOption(stepIndex: Int, optionId: String) {
        _selectedOptions.update { it + (stepIndex to optionId) }
    }

    fun nextTroubleshootStep() {
        if (_currentStepIndex.value < _troubleshootingSteps.value.size - 1) {
            _currentStepIndex.value += 1
        }
    }

    fun prevTroubleshootStep() {
        if (_currentStepIndex.value > 0) {
            _currentStepIndex.value -= 1
        }
    }

    fun resetTroubleshootWorkflow() {
        _troubleshootingSteps.value = emptyList()
        _currentStepIndex.value = 0
        _selectedOptions.value = emptyMap()
    }

    // -------------------------------------------------------------
    // LEARNING — real on-device explanation generation only
    // -------------------------------------------------------------

    fun setTopic(topicPrompt: String) {
        scope.launch {
            val error = ensureEngineReady()
            if (error != null) {
                _currentTopic.value = LearningTopic(
                    id = UUID.randomUUID().toString(),
                    prompt = topicPrompt,
                    definition = error,
                    inShortPoints = emptyList(),
                    diagramTitle = "",
                    suggestions = emptyList()
                )
                return@launch
            }

            val generated = StringBuilder()
            try {
                explainUseCase.execute(topicPrompt).collect { token -> generated.append(token) }
            } catch (e: Exception) {
                _currentTopic.value = LearningTopic(
                    id = UUID.randomUUID().toString(),
                    prompt = topicPrompt,
                    definition = "Generation failed: ${e.message}",
                    inShortPoints = emptyList(),
                    diagramTitle = "",
                    suggestions = emptyList()
                )
                return@launch
            }

            val fullText = generated.toString()
            val lines = fullText.lines().filter { it.isNotBlank() }
            val definition = lines.firstOrNull() ?: ""
            val points = lines
                .filter { it.startsWith("-") || it.startsWith("•") || it.matches(Regex("^\\d+\\..*")) }
                .map { it.trimStart('-', '•', '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '.', ' ') }
                .take(6)

            _currentTopic.value = LearningTopic(
                id = UUID.randomUUID().toString(),
                prompt = topicPrompt,
                definition = definition,
                inShortPoints = points,
                diagramTitle = topicPrompt,
                suggestions = emptyList()
            )
        }
    }

    // -------------------------------------------------------------
    // AI TOOLS — streaming inference only, no mock output
    // -------------------------------------------------------------

    fun executeToolActionStream(
        toolId: String,
        input: String,
        targetLanguage: String = "Spanish"
    ): Flow<String> {
        return when (toolId) {
            "summarize" -> summarizeUseCase.execute(input)
            "explain" -> explainUseCase.execute(input)
            "translate" -> translateUseCase.execute(input, targetLanguage)
            "reframe" -> reframeUseCase.execute(input)
            "write_create" -> writeContentUseCase.execute(input)
            "tasks" -> taskPlannerUseCase.execute(input)
            else -> aiEngine.generateStream(input)
        }
    }

    // -------------------------------------------------------------
    // KNOWLEDGE PACKS (installed state persisted in Room)
    // -------------------------------------------------------------

    fun toggleKnowledgePack(packId: String) {
        scope.launch(Dispatchers.IO) {
            knowledgePackManager.togglePackInstallation(packId)
        }
    }

    fun updateKnowledgePack(packId: String) {
        scope.launch(Dispatchers.IO) {
            knowledgePackManager.updatePackToLatest(packId)
        }
    }

    fun getArticlesForPackFlow(packId: String): Flow<List<KnowledgePackArticleEntity>> {
        return knowledgePackManager.getArticlesForPackFlow(packId)
    }

    suspend fun getArticle(id: String): KnowledgePackArticleEntity? {
        return knowledgePackManager.getArticleById(id)
    }

    fun importKnowledgePackZip(context: Context, uri: Uri, onResult: (Result<KnowledgePackInstallResult>) -> Unit) {
        scope.launch(Dispatchers.IO) {
            val res = knowledgePackManager.installPackFromUri(context, uri)
            withContext(Dispatchers.Main) {
                onResult(res)
            }
        }
    }

    fun downloadAndInstallKnowledgePack(
        context: Context,
        packId: String,
        onProgress: ((Float) -> Unit)? = null,
        onResult: (Result<KnowledgePackInstallResult>) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            val res = knowledgePackManager.downloadAndInstallPack(packId, context, onProgress)
            withContext(Dispatchers.Main) {
                onResult(res)
            }
        }
    }

    // -------------------------------------------------------------
    // SAVED ANSWERS (PRD Screen S-14)
    // -------------------------------------------------------------

    fun saveAnswer(question: String, answer: String, sourceTitle: String, sourceType: String = "CHAT") {
        scope.launch(Dispatchers.IO) {
            val entity = SavedAnswerEntity(
                id = "saved_${UUID.randomUUID()}",
                question = question.trim(),
                answer = answer.trim(),
                sourceTitle = sourceTitle.trim(),
                sourceType = sourceType
            )
            database.savedAnswerDao().insertSavedAnswer(entity)
        }
    }

    fun deleteSavedAnswer(id: String) {
        scope.launch(Dispatchers.IO) {
            database.savedAnswerDao().deleteSavedAnswer(id)
        }
    }

    // -------------------------------------------------------------
    // CLEAR ALL OPENFIELD DATA (PRD Section 44 & Screen S-15)
    // -------------------------------------------------------------

    suspend fun clearAllUserData() = withContext(Dispatchers.IO) {
        chatController.clearForReset()
        documentQaController.cancelIndexing()
        documentQaController.stopAnswer()
        documentQaController.clearMessages()
        documentQaController.clearDocumentSelection()
        crossSourceQaController.setScope(emptyList())
        imageAnalysisController.reset()
        imageAnalysisHistoryManager.clearAll()
        toolHistoryManager.clearAll()
        documentQaHistoryManager.clearAll()
        crossSourceQaHistoryManager.clearAll()
        troubleshootingController.reset()
        learningController.reset()
        writingController.clearAll()
        sharedContextManager.clearPendingHandoff()
        aiEngine.unload()
        localMemoryManager.clearForReset {
            database.withTransaction {
                database.chatDao().clearAllMessages()
                database.chatDao().clearAllSessions()
                database.documentDao().clearAllChunks()
                database.documentDao().clearAllDocuments()
                database.modeSessionDao().clearAllWritingDrafts()
                database.modeSessionDao().clearAllTroubleshootSessions()
                database.modeSessionDao().clearAllLearningSessions()
                database.taskDao().clearAll()
                database.taskSessionDao().clearAll()
                database.collectionDao().clearAllCrossRefs()
                database.collectionDao().clearAllCollections()
                database.savedAnswerDao().clearAllSavedAnswers()
                database.settingsDao().deleteSetting(com.openfield.app.feature.ai.context.LocalMemoryExtractor.KEY_MEMORIES)
                database.settingsDao().deleteSetting(com.openfield.app.feature.ai.memory.LocalMemoryManager.SETTINGS_KEY)
                database.settingsDao().deleteSetting("calc_expression_history")
            }
        }
        clearUserCustomMemory()
        for (permission in context.contentResolver.persistedUriPermissions) {
            if (permission.isReadPermission) {
                context.contentResolver.releasePersistableUriPermission(
                    permission.uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        clearAppCache(context)
    }

    // -------------------------------------------------------------
    // SETTINGS
    // -------------------------------------------------------------

    private fun persistSetting(key: String, value: String) {
        scope.launch(Dispatchers.IO) {
            database.settingsDao().setSetting(com.openfield.app.data.local.entity.SettingEntity(key, value))
        }
    }

    fun updateOfflineMode(enabled: Boolean) {
        voiceLanguageManager.setOfflineMode(enabled)
        _settings.update { it.copy(offlineMode = enabled) }
        persistSetting("pref_offline_mode", enabled.toString())
    }

    fun updateThemeMode(theme: String) {
        _settings.update { it.copy(themeMode = theme) }
        persistSetting("pref_theme_mode", theme)
    }

    fun updateModel(model: String) {
        _settings.update { it.copy(selectedModel = model) }
        persistSetting("pref_selected_model", model)
    }

    fun updateLanguage(lang: String) {
        _settings.update { it.copy(language = lang) }
        persistSetting("pref_language", lang)
    }

    fun updatePreferredExplanationLevel(level: String) {
        _settings.update { it.copy(preferredExplanationLevel = level) }
        persistSetting("pref_explanation_level", level)
    }

    fun updatePreferredResponseLength(length: String) {
        _settings.update { it.copy(preferredResponseLength = length) }
        persistSetting("pref_response_length", length)
    }

    fun updatePreferredWritingTone(tone: String) {
        _settings.update { it.copy(preferredWritingTone = tone) }
        persistSetting("pref_writing_tone", tone)
    }

    fun updatePreferredMeasurementUnits(units: String) {
        _settings.update { it.copy(preferredMeasurementUnits = units) }
        persistSetting("pref_measurement_units", units)
    }

    fun updatePreferredFormattingStyle(style: String) {
        _settings.update { it.copy(preferredFormattingStyle = style) }
        persistSetting("pref_formatting_style", style)
    }

    fun updateUserCustomMemory(memory: String) {
        val trimmed = memory.trim()
        _settings.update { it.copy(userCustomMemory = trimmed) }
        persistSetting("pref_user_custom_memory", trimmed)
    }

    fun clearUserCustomMemory() {
        _settings.update { it.copy(userCustomMemory = "") }
        persistSetting("pref_user_custom_memory", "")
    }

    fun clearAppCache(context: Context): Long {
        var bytesDeleted = 0L
        try {
            bytesDeleted = context.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            context.cacheDir.listFiles()?.forEach { file ->
                file.deleteRecursively()
            }
        } catch (ignored: Exception) {}
        return bytesDeleted
    }

    private fun formatTimestamp(millis: Long): String {
        return try {
            val now = System.currentTimeMillis()
            val diff = now - millis
            if (diff < 60_000) "Just now"
            else if (diff < 24 * 3600 * 1000) timeFormat.get()?.format(Date(millis)).orEmpty()
            else dateFormat.get()?.format(Date(millis)).orEmpty()
        } catch (e: Exception) {
            ""
        }
    }

    private fun parseTopics(json: String): List<String> {
        return try {
            val array = org.json.JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optString(i).trim()
                    if (item.isNotBlank()) add(item)
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun parseSteps(stepsJson: String?): List<StepItem> {
        if (stepsJson.isNullOrBlank()) return emptyList()
        return try {
            stepsJson.lines().mapIndexed { idx, line ->
                StepItem(idx + 1, line.trimStart('-', '•', '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '.', ' '))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    companion object {
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var INSTANCE: OpenFieldRepository? = null

        fun initialize(
            context: Context,
            database: OpenFieldDatabase,
            modelRepository: ModelRepository,
            aiEngine: LocalAiEngine
        ): OpenFieldRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: OpenFieldRepository(
                    context = context.applicationContext,
                    database = database,
                    modelRepository = modelRepository,
                    aiEngine = aiEngine
                ).also { INSTANCE = it }
            }
        }

        fun getInstance(): OpenFieldRepository {
            return INSTANCE ?: throw IllegalStateException(
                "OpenFieldRepository must be initialized in Application.onCreate() before calling getInstance()"
            )
        }
    }
}
