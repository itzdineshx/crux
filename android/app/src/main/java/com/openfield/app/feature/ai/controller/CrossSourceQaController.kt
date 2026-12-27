package com.openfield.app.feature.ai.controller

import com.openfield.app.core.model.ChatMessage
import com.openfield.app.core.model.KnowledgeCollection
import com.openfield.app.core.model.KnowledgeEvidence
import com.openfield.app.core.model.KnowledgeSource
import com.openfield.app.feature.ai.mode.AiOrchestrator
import com.openfield.app.feature.ai.mode.PromptBuilder
import com.openfield.app.feature.document.rag.CitationValidator
import com.openfield.app.feature.document.rag.CrossSourceRetriever
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import java.util.UUID

/**
 * Manages cross-source multi-document reasoning sessions, citation verification, and evidence inspection.
 */
class CrossSourceQaController(
    private val crossSourceRetriever: CrossSourceRetriever,
    private val orchestrator: AiOrchestrator,
    private val scope: CoroutineScope,
    private val historyManager: com.openfield.app.feature.document.QaThreadHistoryManager? = null
) {
    @Volatile
    private var activeThreadId: String? = null

    val historyEntries: StateFlow<List<com.openfield.app.feature.document.QaThreadEntry>>
        get() = historyManager?.entries ?: MutableStateFlow(emptyList())

    private val _selectedSources = MutableStateFlow<List<KnowledgeSource>>(emptyList())
    val selectedSources: StateFlow<List<KnowledgeSource>> = _selectedSources.asStateFlow()

    private val _activeCollection = MutableStateFlow<KnowledgeCollection?>(null)
    val activeCollection: StateFlow<KnowledgeCollection?> = _activeCollection.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _currentEvidence = MutableStateFlow<List<KnowledgeEvidence>>(emptyList())
    val currentEvidence: StateFlow<List<KnowledgeEvidence>> = _currentEvidence.asStateFlow()

    private val _showEvidenceExplorer = MutableStateFlow(false)
    val showEvidenceExplorer: StateFlow<Boolean> = _showEvidenceExplorer.asStateFlow()

    private val evidenceByMessageId = java.util.concurrent.ConcurrentHashMap<String, List<KnowledgeEvidence>>()
    private val _displayedEvidence = MutableStateFlow<List<KnowledgeEvidence>>(emptyList())
    val displayedEvidence: StateFlow<List<KnowledgeEvidence>> = _displayedEvidence.asStateFlow()

    private var activeJob: Job? = null

    fun setScope(sources: List<KnowledgeSource>, collection: KnowledgeCollection? = null) {
        stopGeneration()
        _displayedEvidence.value = emptyList()
        _showEvidenceExplorer.value = false
        evidenceByMessageId.clear()
        _selectedSources.value = sources
        _activeCollection.value = collection
        activeThreadId = null
        _messages.value = emptyList()
        _currentEvidence.value = emptyList()
    }

    fun toggleEvidenceExplorer(show: Boolean, messageId: String? = null) {
        val evidence = if (messageId == null) _currentEvidence.value else evidenceByMessageId[messageId].orEmpty()
        _displayedEvidence.value = if (show) evidence else emptyList()
        _showEvidenceExplorer.value = show && evidence.isNotEmpty()
    }

    fun askQuestion(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank() || _isGenerating.value || _selectedSources.value.isEmpty()) return

        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = trimmed,
            timestamp = "Just now"
        )
        val assistantMessageId = UUID.randomUUID().toString()
        val pendingAssistantMessage = ChatMessage(
            id = assistantMessageId,
            isUser = false,
            text = "Searching across ${selectedSources.value.size} sources…",
            timestamp = "Just now"
        )

        _messages.value = _messages.value + userMessage + pendingAssistantMessage
        _isGenerating.value = true

        activeJob = scope.launch {
            try {
                val sourceIds = _selectedSources.value.map { it.id }
                val evidence = crossSourceRetriever.retrieveEvidence(trimmed, sourceIds)
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                _currentEvidence.value = evidence
                evidenceByMessageId[assistantMessageId] = evidence
                if (evidence.isEmpty()) {
                    _messages.value = _messages.value.map { message ->
                        if (message.id == assistantMessageId) {
                            message.copy(
                                text = "The selected sources do not contain sufficient information to answer this question.",
                                isComplete = true
                            )
                        } else message
                    }
                    return@launch
                }

                val scopeTitle = _activeCollection.value?.name ?: "Selected Sources (${_selectedSources.value.size})"
                val prompt = PromptBuilder.buildCrossSourceQaPrompt(
                    query = trimmed,
                    evidenceList = evidence,
                    scopeName = scopeTitle
                )

                var accumulatedText = ""
                orchestrator.streamCrossSourceQa(prompt).collect { token ->
                    accumulatedText += token
                    _messages.value = _messages.value.map { msg ->
                        if (msg.id == assistantMessageId) {
                            msg.copy(text = accumulatedText.ifBlank { "Analyzing evidence…" })
                        } else msg
                    }
                }

                // Post-generation citation verification
                val validation = CitationValidator.validateEvidenceMarkers(accumulatedText, evidence)
                _messages.value = _messages.value.map { msg ->
                    if (msg.id == assistantMessageId) {
                        msg.copy(
                            text = accumulatedText,
                            isComplete = true,
                            sourcePage = scopeTitle,
                            citationValidation = validation
                        )
                    } else msg
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.value = _messages.value.map { msg ->
                    if (msg.id == assistantMessageId) {
                        msg.copy(text = "Unable to complete cross-source query: ${e.message}")
                    } else msg
                }
            } finally {
                _isGenerating.value = false
                persistCurrentThread()
            }
        }
    }

    private fun persistCurrentThread() {
        val manager = historyManager ?: return
        val completed = _messages.value.filter { it.isComplete && it.text.isNotBlank() }
        if (completed.isEmpty()) return
        val threadId = activeThreadId ?: UUID.randomUUID().toString().also { activeThreadId = it }
        val scopeLabel = _activeCollection.value?.name ?: "Sources (${_selectedSources.value.size})"
        val title = completed.firstOrNull { it.isUser }?.text?.take(60)?.ifBlank { null } ?: scopeLabel
        manager.saveOrUpdate(
            com.openfield.app.feature.document.QaThreadEntry(
                id = threadId,
                title = title,
                scopeLabel = scopeLabel,
                scopeIds = _selectedSources.value.map { it.id },
                messages = completed,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    fun restoreThread(entry: com.openfield.app.feature.document.QaThreadEntry) {
        stopGeneration()
        activeThreadId = entry.id
        _messages.value = entry.messages
    }

    fun deleteHistoryEntry(id: String) {
        historyManager?.deleteEntry(id)
        if (activeThreadId == id) activeThreadId = null
    }

    suspend fun clearHistory() {
        historyManager?.clearAll()
        activeThreadId = null
    }

    fun stopGeneration() {
        activeJob?.cancel()
        _isGenerating.value = false
    }
}
