package com.openfield.app.feature.ai.context

import com.openfield.app.data.local.dao.TaskSessionDao
import com.openfield.app.data.local.entity.TaskSessionEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Payload transfer representation between OpenField workspaces.
 */
data class SharedContextHandoff(
    val id: String = UUID.randomUUID().toString(),
    val sourceWorkspace: String,
    val targetWorkspace: String,
    val title: String,
    val textSnippet: String? = null,
    val sourceReferences: List<String> = emptyList(),
    val imagePath: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Manages cross-workspace task continuity, handoffs, and session context persistence (Phase 3 Gate 4).
 */
class SharedContextManager(
    private val taskSessionDao: TaskSessionDao,
    private val scope: CoroutineScope
) {

    private val _pendingHandoff = MutableStateFlow<SharedContextHandoff?>(null)
    val pendingHandoff: StateFlow<SharedContextHandoff?> = _pendingHandoff.asStateFlow()

    fun handoffToWriter(title: String, initialDraft: String, sourceDocIds: List<String> = emptyList()) {
        val bounded = ContextWindowOptimizer.smartTrim(initialDraft, maxTokens = 1000)
        val handoff = SharedContextHandoff(
            sourceWorkspace = "DOCUMENT_QA",
            targetWorkspace = "CREATE_WRITE",
            title = title,
            textSnippet = bounded,
            sourceReferences = sourceDocIds
        )
        setPendingHandoff(handoff)
    }

    fun handoffToTroubleshooter(problemSummary: String, imagePath: String?) {
        val bounded = ContextWindowOptimizer.smartTrim(problemSummary, maxTokens = 1000)
        val handoff = SharedContextHandoff(
            sourceWorkspace = "IMAGE_ANALYSIS",
            targetWorkspace = "PROBLEM_SOLVER",
            title = problemSummary.take(40),
            textSnippet = bounded,
            imagePath = imagePath
        )
        setPendingHandoff(handoff)
    }

    fun handoffToAskAi(question: String, contextPassages: List<String> = emptyList()) {
        val combined = contextPassages.joinToString("\n\n")
        val bounded = if (combined.isNotBlank()) ContextWindowOptimizer.smartTrim(combined, maxTokens = 1000) else null
        val handoff = SharedContextHandoff(
            sourceWorkspace = "KNOWLEDGE_CENTER",
            targetWorkspace = "ASK_AI",
            title = question.take(40),
            textSnippet = bounded,
            sourceReferences = emptyList()
        )
        setPendingHandoff(handoff)
    }

    fun handoffLearnToWriter(topic: String, lessonNotes: String) {
        val bounded = ContextWindowOptimizer.smartTrim(lessonNotes, maxTokens = 1000)
        val handoff = SharedContextHandoff(
            sourceWorkspace = "LEARN_EXPLAIN",
            targetWorkspace = "CREATE_WRITE",
            title = "Study Notes: $topic",
            textSnippet = bounded
        )
        setPendingHandoff(handoff)
    }

    fun handoffTroubleshootToWriter(problemTitle: String, repairLog: String) {
        val bounded = ContextWindowOptimizer.smartTrim(repairLog, maxTokens = 1000)
        val handoff = SharedContextHandoff(
            sourceWorkspace = "PROBLEM_SOLVER",
            targetWorkspace = "CREATE_WRITE",
            title = "Service Report: $problemTitle",
            textSnippet = bounded
        )
        setPendingHandoff(handoff)
    }

    fun handoffToTasks(sourceWorkspace: String, title: String, taskSummary: String) {
        val bounded = ContextWindowOptimizer.smartTrim(taskSummary, maxTokens = 1000)
        val handoff = SharedContextHandoff(
            sourceWorkspace = sourceWorkspace,
            targetWorkspace = "TASK_AUTOMATION",
            title = title,
            textSnippet = bounded
        )
        setPendingHandoff(handoff)
    }

    fun handoffResearchToWriter(title: String, synthesisReport: String, sourceDocIds: List<String> = emptyList()) {
        val bounded = ContextWindowOptimizer.smartTrim(synthesisReport, maxTokens = 1000)
        val handoff = SharedContextHandoff(
            sourceWorkspace = "CROSS_SOURCE_QA",
            targetWorkspace = "CREATE_WRITE",
            title = title,
            textSnippet = bounded,
            sourceReferences = sourceDocIds
        )
        setPendingHandoff(handoff)
    }

    fun setPendingHandoff(handoff: SharedContextHandoff) {
        _pendingHandoff.value = handoff

        // Persist to TaskSessionEntity in Room
        scope.launch {
            val metadataJson = org.json.JSONObject().apply {
                put("sourceReferences", org.json.JSONArray(handoff.sourceReferences))
                handoff.imagePath?.let { put("imagePath", it) }
            }.toString()
            val entity = TaskSessionEntity(
                id = handoff.id,
                title = handoff.title,
                createdAt = handoff.timestamp,
                updatedAt = handoff.timestamp,
                status = "ACTIVE",
                sourceWorkspace = handoff.sourceWorkspace,
                targetWorkspace = handoff.targetWorkspace,
                contextPayload = handoff.textSnippet ?: "",
                tagsJson = metadataJson
            )
            taskSessionDao.insertSession(entity)
        }
    }

    suspend fun restoreLatestActiveHandoff(): SharedContextHandoff? {
        val latest = taskSessionDao.getLatestActiveSession()
        if (latest != null && _pendingHandoff.value == null) {
            val (restoredRefs, restoredImage) = try {
                val obj = org.json.JSONObject(latest.tagsJson)
                val arr = obj.optJSONArray("sourceReferences")
                val refs = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.optString(i)
                            if (item.isNotBlank()) add(item)
                        }
                    }
                }
                val img = obj.optString("imagePath").ifBlank { null }
                refs to img
            } catch (_: Exception) {
                emptyList<String>() to null
            }
            val handoff = SharedContextHandoff(
                id = latest.id,
                sourceWorkspace = latest.sourceWorkspace,
                targetWorkspace = latest.targetWorkspace,
                title = latest.title,
                textSnippet = latest.contextPayload.ifBlank { null },
                imagePath = restoredImage,
                sourceReferences = restoredRefs,
                timestamp = latest.updatedAt
            )
            _pendingHandoff.value = handoff
            return handoff
        }
        return null
    }

    fun consumePendingHandoff(): SharedContextHandoff? {
        val handoff = _pendingHandoff.value
        _pendingHandoff.value = null
        if (handoff != null) {
            scope.launch {
                taskSessionDao.updateSessionStatus(handoff.id, "CONSUMED")
            }
        }
        return handoff
    }

    fun clearPendingHandoff() {
        val handoff = _pendingHandoff.value
        _pendingHandoff.value = null
        if (handoff != null) {
            scope.launch {
                taskSessionDao.updateSessionStatus(handoff.id, "DISMISSED")
            }
        }
    }
}
