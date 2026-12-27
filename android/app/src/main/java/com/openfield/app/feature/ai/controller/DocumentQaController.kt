package com.openfield.app.feature.ai.controller

import android.content.Context
import android.net.Uri
import com.openfield.app.feature.ai.mode.PromptBuilder
import com.openfield.app.core.model.ChatMessage
import com.openfield.app.core.model.DocumentItem
import com.openfield.app.data.local.dao.DocumentDao
import com.openfield.app.data.local.entity.DocumentEntity
import com.openfield.app.feature.ai.mode.AiOrchestrator
import com.openfield.app.feature.document.rag.DocumentChunker
import com.openfield.app.feature.document.rag.DocumentRetriever
import com.openfield.app.feature.document.rag.PdfTextExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class DocumentIndexingState(
    val isIndexing: Boolean = false,
    val documentName: String = "",
    val currentStep: String = "",
    val processedPages: Int = 0,
    val totalPages: Int = 0,
    val progressFraction: Float = 0f,
    val error: String? = null
)

class DocumentQaController(
    private val documentDao: DocumentDao,
    private val retriever: DocumentRetriever,
    private val pdfExtractor: PdfTextExtractor,
    private val chunker: DocumentChunker,
    private val orchestrator: AiOrchestrator,
    private val scope: CoroutineScope,
    private val historyManager: com.openfield.app.feature.document.QaThreadHistoryManager? = null
) {
    @Volatile
    private var activeThreadId: String? = null

    val historyEntries: StateFlow<List<com.openfield.app.feature.document.QaThreadEntry>>
        get() = historyManager?.entries ?: MutableStateFlow(emptyList())
    val documents: StateFlow<List<DocumentItem>> = documentDao.getDocumentsFlow()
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
                        if (entity.isScanned) "Scanned document (OCR processed)" else "Indexed locally via FTS4"
                    ),
                    sampleQuestions = emptyList(),
                    isCustomImport = true
                )
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _activeDocumentId = MutableStateFlow<String?>(null)
    val activeDocumentId: StateFlow<String?> = _activeDocumentId.asStateFlow()

    private val _selectedDocumentIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedDocumentIds: StateFlow<Set<String>> = _selectedDocumentIds.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isQuerying = MutableStateFlow(false)
    val isQuerying: StateFlow<Boolean> = _isQuerying.asStateFlow()

    private val _indexingState = MutableStateFlow(DocumentIndexingState())
    val indexingState: StateFlow<DocumentIndexingState> = _indexingState.asStateFlow()

    private val evidenceByMessageId = java.util.concurrent.ConcurrentHashMap<String, List<com.openfield.app.core.model.KnowledgeEvidence>>()
    private val _displayedEvidence = MutableStateFlow<List<com.openfield.app.core.model.KnowledgeEvidence>>(emptyList())
    val displayedEvidence: StateFlow<List<com.openfield.app.core.model.KnowledgeEvidence>> = _displayedEvidence.asStateFlow()

    private val _showEvidenceExplorer = MutableStateFlow(false)
    val showEvidenceExplorer: StateFlow<Boolean> = _showEvidenceExplorer.asStateFlow()

    fun openEvidenceForMessage(messageId: String): Boolean {
        val evidence = evidenceByMessageId[messageId].orEmpty()
        if (evidence.isEmpty()) return false
        _displayedEvidence.value = evidence
        _showEvidenceExplorer.value = true
        return true
    }

    fun closeEvidenceExplorer() {
        _showEvidenceExplorer.value = false
        _displayedEvidence.value = emptyList()
    }

    private var activeIndexingJob: Job? = null
    private var activeQueryJob: Job? = null

    fun selectDocument(documentId: String) {
        _activeDocumentId.value = documentId
    }

    fun toggleDocumentSelection(documentId: String) {
        val current = _selectedDocumentIds.value.toMutableSet()
        if (current.contains(documentId)) {
            current.remove(documentId)
        } else {
            current.add(documentId)
        }
        _selectedDocumentIds.value = current
        if (current.size == 1) {
            _activeDocumentId.value = current.first()
        }
    }

    fun selectAllDocuments() {
        val allIds = documents.value.map { it.id }.toSet()
        _selectedDocumentIds.value = allIds
    }

    fun clearDocumentSelection() {
        _selectedDocumentIds.value = emptySet()
    }

    fun cancelIndexing() {
        activeIndexingJob?.cancel()
        activeIndexingJob = null
        _indexingState.value = DocumentIndexingState()
    }

    fun importPdf(context: Context, uri: Uri) {
        cancelIndexing()
        activeIndexingJob = scope.launch(Dispatchers.IO) {
            _indexingState.value = DocumentIndexingState(
                isIndexing = true,
                documentName = "Opening document...",
                currentStep = "Reading document pages..."
            )
            try {
                val result = pdfExtractor.extractDocument(uri) { current, total ->
                    _indexingState.update { currentSt ->
                        currentSt.copy(
                            processedPages = current,
                            totalPages = total,
                            progressFraction = if (total > 0) current.toFloat() / total.toFloat() else 0f,
                            currentStep = "Extracting page $current of $total…"
                        )
                    }
                }
                result.fold(
                    onSuccess = { extracted ->
                        _indexingState.update { it.copy(
                            documentName = extracted.fileName,
                            currentStep = "Analyzing headings & building chunks…"
                        ) }
                        if (uri.scheme == "content") {
                            try {
                                context.contentResolver.takePersistableUriPermission(
                                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                            } catch (_: SecurityException) {
                                // Shared files can carry a temporary grant. The local index remains available.
                            }
                        }
                        val docId = UUID.randomUUID().toString()
                        val entity = DocumentEntity(
                            id = docId,
                            name = extracted.fileName,
                            uriString = uri.toString(),
                            sizeBytes = extracted.sizeBytes,
                            formattedSize = extracted.formattedSize,
                            pageCount = extracted.pageCount,
                            summary = "Document: ${extracted.fileName} (${extracted.pageCount} pages, ${extracted.totalWordCount} words)",
                            isScanned = extracted.isScanned,
                            createdAt = System.currentTimeMillis()
                        )
                        val chunks = chunker.chunkDocument(docId, extracted.pages)
                        documentDao.writeDocumentIndex(entity, chunks, replacing = false)

                        _activeDocumentId.value = docId
                        _selectedDocumentIds.value = setOf(docId)
                        _indexingState.value = DocumentIndexingState()
                    },
                    onFailure = { error ->
                        _indexingState.value = DocumentIndexingState(
                            isIndexing = false,
                            error = error.message ?: "Failed to import document"
                        )
                    }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                _indexingState.value = DocumentIndexingState()
                throw e
            } catch (e: Exception) {
                _indexingState.value = DocumentIndexingState(
                    isIndexing = false,
                    error = e.message ?: "Extraction failed"
                )
            }
        }
    }

    fun reindexDocument(context: Context, documentId: String) {
        cancelIndexing()
        activeIndexingJob = scope.launch(Dispatchers.IO) {
            val doc = documentDao.getDocument(documentId) ?: return@launch
            val uri = Uri.parse(doc.uriString)
            _indexingState.value = DocumentIndexingState(
                isIndexing = true,
                documentName = doc.name,
                currentStep = "Re-indexing: Reading document pages…"
            )
            try {
                val result = pdfExtractor.extractDocument(uri) { current, total ->
                    _indexingState.update { currentSt ->
                        currentSt.copy(
                            processedPages = current,
                            totalPages = total,
                            progressFraction = if (total > 0) current.toFloat() / total.toFloat() else 0f,
                            currentStep = "Re-extracting page $current of $total…"
                        )
                    }
                }
                result.onSuccess { extracted ->
                    _indexingState.update { it.copy(currentStep = "Rebuilding heading-aware chunks…") }
                    val chunks = chunker.chunkDocument(documentId, extracted.pages)
                    check(chunks.isNotEmpty()) { "The replacement document has no indexable text." }
                    documentDao.writeDocumentIndex(
                        doc.copy(
                            name = extracted.fileName,
                            sizeBytes = extracted.sizeBytes,
                            formattedSize = extracted.formattedSize,
                            pageCount = extracted.pageCount,
                            summary = "Document: ${extracted.fileName} (${extracted.pageCount} pages, ${extracted.totalWordCount} words)",
                            isScanned = extracted.isScanned
                        ),
                        chunks,
                        replacing = true
                    )
                    _indexingState.value = DocumentIndexingState()
                }.onFailure { error ->
                    _indexingState.value = DocumentIndexingState(
                        isIndexing = false,
                        error = "Re-indexing failed: ${error.message}"
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _indexingState.value = DocumentIndexingState(
                    error = e.message ?: "Re-indexing failed"
                )
            }
        }
    }

    fun askQuestion(question: String) {
        if (question.isBlank() || _isQuerying.value) return

        val selectedScope = _selectedDocumentIds.value
        val targetDocIds = if (selectedScope.isNotEmpty()) {
            selectedScope.toList()
        } else {
            listOfNotNull(_activeDocumentId.value ?: documents.value.firstOrNull()?.id)
        }

        if (targetDocIds.isEmpty()) {
            addAssistantMessage("No document is selected. Please import or select a document first.")
            return
        }

        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = question.trim(),
            timestamp = "Just now"
        )
        val assistantMsgId = UUID.randomUUID().toString()
        val assistantMsg = ChatMessage(
            id = assistantMsgId,
            isUser = false,
            text = "",
            timestamp = "Just now",
            isComplete = false
        )

        _messages.value = _messages.value + listOf(userMsg, assistantMsg)
        _isQuerying.value = true

        activeQueryJob = scope.launch(Dispatchers.IO) {
            try {
                if (!orchestrator.awaitReady()) {
                    updateAssistantMessage(assistantMsgId, MODEL_NOT_READY, isComplete = true)
                    return@launch
                }
                if (targetDocIds.size == 1) {
                    val docId = targetDocIds.first()
                    val doc = documentDao.getDocument(docId)
                    if (doc == null) {
                        updateAssistantMessage(assistantMsgId, "Error: Document not found in local library.", isComplete = true)
                        return@launch
                    }

                    val chunks = retriever.retrieveRelevantChunks(docId, question, maxChunks = 4)
                    if (chunks.isEmpty()) {
                        val message = if (doc.isScanned) {
                            "Notice: '${doc.name}' is an image-only document and no legible text could be recognized on the queried pages."
                        } else {
                            "The document '${doc.name}' does not contain enough relevant information to answer this question."
                        }
                        updateAssistantMessage(assistantMsgId, message, isComplete = true)
                        return@launch
                    }

                    val citedPages = chunks.map { it.pageNumber }.distinct().sorted()
                    val pageLabel = "Page ${citedPages.joinToString(", ")}"
                    val evidence = chunks.map {
                        com.openfield.app.core.model.KnowledgeEvidence(
                            evidenceId = "${docId}_p${it.pageNumber}_c${it.chunkIndex}",
                            sourceId = docId,
                            sourceTitle = doc.name,
                            sourceType = com.openfield.app.core.model.KnowledgeSourceType.DOCUMENT,
                            pageNumber = it.pageNumber,
                            text = it.text
                        )
                    }
                    evidenceByMessageId[assistantMsgId] = evidence

                    var accumulated = ""
                    orchestrator.streamCrossSourceQa(PromptBuilder.buildCrossSourceQaPrompt(question, evidence, doc.name)).collect { token ->
                        accumulated += token
                        updateAssistantMessage(assistantMsgId, accumulated, isComplete = false, sourcePage = pageLabel)
                    }
                    val validation = com.openfield.app.feature.document.rag.CitationValidator.validateEvidenceMarkers(accumulated, evidence)
                    updateAssistantMessage(assistantMsgId, accumulated, isComplete = true, sourcePage = pageLabel, citationValidation = validation)
                } else {
                    // Multi-document search scope
                    val chunks = retriever.retrieveRelevantChunksAcrossDocuments(targetDocIds, question, maxChunks = 6)
                    if (chunks.isEmpty()) {
                        updateAssistantMessage(
                            assistantMsgId,
                            "The selected ${targetDocIds.size} documents do not contain enough relevant information to answer this question.",
                            isComplete = true
                        )
                        return@launch
                    }

                    val citedPages = chunks.map { it.pageNumber }.distinct().sorted()
                    val pageLabel = "Multi-doc (Pages ${citedPages.joinToString(", ")})"
                    val titles = targetDocIds.associateWith { documentDao.getDocument(it)?.name }
                    val evidence = chunks.map {
                        com.openfield.app.core.model.KnowledgeEvidence(
                            evidenceId = "${it.documentId}_p${it.pageNumber}_c${it.chunkIndex}",
                            sourceId = it.documentId,
                            sourceTitle = titles[it.documentId] ?: "Document",
                            sourceType = com.openfield.app.core.model.KnowledgeSourceType.DOCUMENT,
                            pageNumber = it.pageNumber,
                            text = it.text
                        )
                    }
                    evidenceByMessageId[assistantMsgId] = evidence

                    var accumulated = ""
                    orchestrator.streamCrossSourceQa(PromptBuilder.buildCrossSourceQaPrompt(question, evidence, "${targetDocIds.size} selected documents")).collect { token ->
                        accumulated += token
                        updateAssistantMessage(assistantMsgId, accumulated, isComplete = false, sourcePage = pageLabel)
                    }
                    val validation = com.openfield.app.feature.document.rag.CitationValidator.validateEvidenceMarkers(accumulated, evidence)
                    updateAssistantMessage(assistantMsgId, accumulated, isComplete = true, sourcePage = pageLabel, citationValidation = validation)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                finalizeIfPending(assistantMsgId)
            } catch (e: Exception) {
                updateAssistantMessage(assistantMsgId, "Sorry, I couldn't answer that: ${e.message}", isComplete = true)
            } finally {
                finalizeIfPending(assistantMsgId)
                _isQuerying.value = false
                persistCurrentThread()
            }
        }
    }

    fun stopAnswer() {
        activeQueryJob?.cancel()
    }

    private fun finalizeIfPending(id: String) {
        val msg = _messages.value.firstOrNull { it.id == id } ?: return
        if (!msg.isComplete) updateAssistantMessage(id, msg.text.ifBlank { "_Stopped._" }, isComplete = true)
    }

    fun summarizeDocument(documentId: String) {
        if (_isQuerying.value) return
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = "Summarize document",
            timestamp = "Just now"
        )
        val assistantMsgId = UUID.randomUUID().toString()
        val assistantMsg = ChatMessage(
            id = assistantMsgId,
            isUser = false,
            text = "",
            timestamp = "Just now",
            isComplete = false
        )

        _messages.value = _messages.value + listOf(userMsg, assistantMsg)
        _isQuerying.value = true

        activeQueryJob = scope.launch(Dispatchers.IO) {
            try {
                if (!orchestrator.awaitReady()) {
                    updateAssistantMessage(assistantMsgId, MODEL_NOT_READY, isComplete = true)
                    return@launch
                }
                val doc = documentDao.getDocument(documentId) ?: return@launch
                val chunks = documentDao.getChunksForDocument(documentId).take(5)
                if (chunks.isEmpty()) {
                    updateAssistantMessage(assistantMsgId, "No indexed text found to summarize.", isComplete = true)
                    return@launch
                }

                val excerptsWithPages = chunks.map { it.pageNumber to it.text }
                var accumulated = ""
                orchestrator.streamDocumentSummary(doc.name, excerptsWithPages).collect { token ->
                    accumulated += token
                    updateAssistantMessage(assistantMsgId, accumulated, isComplete = false, sourcePage = "Pages 1-${chunks.last().pageNumber}")
                }
                updateAssistantMessage(assistantMsgId, accumulated, isComplete = true, sourcePage = "Pages 1-${chunks.last().pageNumber}")
            } catch (e: kotlinx.coroutines.CancellationException) {
                finalizeIfPending(assistantMsgId)
            } catch (e: Exception) {
                updateAssistantMessage(assistantMsgId, "Sorry, the summary failed: ${e.message}", isComplete = true)
            } finally {
                finalizeIfPending(assistantMsgId)
                _isQuerying.value = false
                persistCurrentThread()
            }
        }
    }

    fun compareDocuments(docIdA: String, docIdB: String, focusQuery: String? = null) {
        if (_isQuerying.value) return
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = "Compare selected documents${if (!focusQuery.isNullOrBlank()) " on \"$focusQuery\"" else ""}",
            timestamp = "Just now"
        )
        val assistantMsgId = UUID.randomUUID().toString()
        val assistantMsg = ChatMessage(
            id = assistantMsgId,
            isUser = false,
            text = "",
            timestamp = "Just now",
            isComplete = false
        )

        _messages.value = _messages.value + listOf(userMsg, assistantMsg)
        _isQuerying.value = true

        activeQueryJob = scope.launch(Dispatchers.IO) {
            try {
                if (!orchestrator.awaitReady()) {
                    updateAssistantMessage(assistantMsgId, MODEL_NOT_READY, isComplete = true)
                    return@launch
                }
                val docA = documentDao.getDocument(docIdA)
                val docB = documentDao.getDocument(docIdB)
                if (docA == null || docB == null) {
                    updateAssistantMessage(assistantMsgId, "Could not load both documents for comparison.", isComplete = true)
                    return@launch
                }

                val query = focusQuery ?: "core concepts principles differences"
                val chunksA = retriever.retrieveRelevantChunks(docIdA, query, maxChunks = 3)
                val chunksB = retriever.retrieveRelevantChunks(docIdB, query, maxChunks = 3)

                val excerptsA = chunksA.map { it.pageNumber to it.text }
                val excerptsB = chunksB.map { it.pageNumber to it.text }

                var accumulated = ""
                orchestrator.streamDocumentComparison(docA.name, docB.name, excerptsA, excerptsB, focusQuery).collect { token ->
                    accumulated += token
                    updateAssistantMessage(assistantMsgId, accumulated, isComplete = false, sourcePage = "${docA.name} & ${docB.name}")
                }
                updateAssistantMessage(assistantMsgId, accumulated, isComplete = true, sourcePage = "${docA.name} & ${docB.name}")
            } catch (e: kotlinx.coroutines.CancellationException) {
                finalizeIfPending(assistantMsgId)
            } catch (e: Exception) {
                updateAssistantMessage(assistantMsgId, "Sorry, the comparison failed: ${e.message}", isComplete = true)
            } finally {
                finalizeIfPending(assistantMsgId)
                _isQuerying.value = false
                persistCurrentThread()
            }
        }
    }

    fun dismissIndexingError() {
        _indexingState.value = DocumentIndexingState()
    }

    private companion object {
        const val MODEL_NOT_READY =
            "The on-device AI model isn't loaded yet. Open **AI Model Management** from the Home banner, then ask again."
    }

    private fun addAssistantMessage(text: String) {
        val msg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = false,
            text = text,
            timestamp = "Just now",
            isComplete = true
        )
        _messages.value = _messages.value + msg
    }

    private fun updateAssistantMessage(
        id: String,
        text: String,
        isComplete: Boolean,
        sourcePage: String? = null,
        citationValidation: com.openfield.app.feature.document.rag.CitationValidationResult? = null
    ) {
        val current = _messages.value.toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx != -1) {
            current[idx] = current[idx].copy(
                text = text,
                isComplete = isComplete,
                sourcePage = sourcePage ?: current[idx].sourcePage,
                citationValidation = citationValidation ?: current[idx].citationValidation
            )
            _messages.value = current
        }
    }

    private fun persistCurrentThread() {
        val manager = historyManager ?: return
        val completed = _messages.value.filter { it.isComplete && it.text.isNotBlank() }
        if (completed.isEmpty()) return
        val threadId = activeThreadId ?: UUID.randomUUID().toString().also { activeThreadId = it }
        val scopeIds = if (_selectedDocumentIds.value.isNotEmpty()) {
            _selectedDocumentIds.value.toList()
        } else {
            listOfNotNull(_activeDocumentId.value ?: documents.value.firstOrNull()?.id)
        }
        val scopeLabel = when {
            scopeIds.size > 1 -> "${scopeIds.size} documents"
            scopeIds.size == 1 -> documents.value.find { it.id == scopeIds.first() }?.name ?: "Document"
            else -> "Documents"
        }
        val title = completed.firstOrNull { it.isUser }?.text?.take(60)?.ifBlank { null } ?: scopeLabel
        manager.saveOrUpdate(
            com.openfield.app.feature.document.QaThreadEntry(
                id = threadId,
                title = title,
                scopeLabel = scopeLabel,
                scopeIds = scopeIds,
                messages = completed,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    fun restoreThread(entry: com.openfield.app.feature.document.QaThreadEntry) {
        stopAnswer()
        activeThreadId = entry.id
        if (entry.scopeIds.size == 1) {
            _activeDocumentId.value = entry.scopeIds.first()
            _selectedDocumentIds.value = entry.scopeIds.toSet()
        } else if (entry.scopeIds.isNotEmpty()) {
            _selectedDocumentIds.value = entry.scopeIds.toSet()
        }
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

    fun clearMessages() {
        activeThreadId = null
        evidenceByMessageId.clear()
        closeEvidenceExplorer()
        _messages.value = emptyList()
    }
}
