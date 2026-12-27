package com.openfield.app

import com.openfield.app.data.local.dao.TaskSessionDao
import com.openfield.app.data.local.entity.TaskSessionEntity
import com.openfield.app.feature.ai.context.ContextWindowOptimizer
import com.openfield.app.feature.ai.context.SharedContextHandoff
import com.openfield.app.feature.ai.context.SharedContextManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeTaskSessionDao : TaskSessionDao {
    val sessions = mutableMapOf<String, TaskSessionEntity>()

    override suspend fun insertSession(session: TaskSessionEntity) {
        sessions[session.id] = session
    }

    override suspend fun updateSession(session: TaskSessionEntity) {
        sessions[session.id] = session
    }

    override suspend fun deleteSession(id: String) {
        sessions.remove(id)
    }

    override fun getActiveSessionsFlow(): Flow<List<TaskSessionEntity>> {
        return flowOf(sessions.values.filter { it.status == "ACTIVE" }.sortedByDescending { it.updatedAt })
    }

    override suspend fun getLatestActiveSession(): TaskSessionEntity? {
        return sessions.values.filter { it.status == "ACTIVE" }.maxByOrNull { it.updatedAt }
    }

    override suspend fun updateSessionStatus(id: String, status: String, timestamp: Long) {
        sessions[id]?.let { existing ->
            sessions[id] = existing.copy(status = status, updatedAt = timestamp)
        }
    }

    override fun getAllSessionsFlow(): Flow<List<TaskSessionEntity>> {
        return flowOf(sessions.values.sortedByDescending { it.updatedAt })
    }

    override suspend fun getAllSessions(): List<TaskSessionEntity> {
        return sessions.values.sortedByDescending { it.updatedAt }
    }

    override suspend fun getSession(id: String): TaskSessionEntity? {
        return sessions[id]
    }

    override suspend fun clearAll() {
        sessions.clear()
    }
}

class SharedContextManagerTest {

    private lateinit var fakeDao: FakeTaskSessionDao
    private lateinit var manager: SharedContextManager

    @Before
    fun setUp() {
        fakeDao = FakeTaskSessionDao()
        manager = SharedContextManager(fakeDao, CoroutineScope(Dispatchers.Unconfined))
    }

    @Test
    fun handoffToWriter_setsPendingHandoffProperly() {
        manager.handoffToWriter(
            title = "Maintenance Summary",
            initialDraft = "The scanner roller must be cleaned every 500 scans.",
            sourceDocIds = listOf("doc_manual_1")
        )

        val pending = manager.pendingHandoff.value
        assertNotNull(pending)
        assertEquals("DOCUMENT_QA", pending!!.sourceWorkspace)
        assertEquals("CREATE_WRITE", pending.targetWorkspace)
        assertEquals("Maintenance Summary", pending.title)
        assertEquals("The scanner roller must be cleaned every 500 scans.", pending.textSnippet)
        assertEquals(listOf("doc_manual_1"), pending.sourceReferences)

        val persisted = fakeDao.sessions[pending.id]
        assertNotNull(persisted)
        assertEquals("ACTIVE", persisted!!.status)
        assertEquals("Maintenance Summary", persisted.title)
    }

    @Test
    fun handoffToTroubleshooter_setsImageAndProblemSummary() {
        manager.handoffToTroubleshooter(
            problemSummary = "Flashing amber LED error on control board",
            imagePath = "/data/user/0/cache/board.jpg"
        )

        val pending = manager.pendingHandoff.value
        assertNotNull(pending)
        assertEquals("IMAGE_ANALYSIS", pending!!.sourceWorkspace)
        assertEquals("PROBLEM_SOLVER", pending.targetWorkspace)
        assertEquals("/data/user/0/cache/board.jpg", pending.imagePath)
    }

    @Test
    fun consumePendingHandoff_clearsPendingState_andMarksConsumedInDao() = runBlocking {
        manager.handoffToWriter(
            title = "Exported Notes",
            initialDraft = "Initial draft notes content."
        )
        val pending = manager.pendingHandoff.value
        assertNotNull(pending)
        val id = pending!!.id
        assertEquals("ACTIVE", fakeDao.sessions[id]?.status)

        val consumed = manager.consumePendingHandoff()
        assertNotNull(consumed)
        assertEquals("Exported Notes", consumed!!.title)
        assertNull(manager.pendingHandoff.value)

        assertEquals("CONSUMED", fakeDao.sessions[id]?.status)
    }

    @Test
    fun clearPendingHandoff_marksSessionDismissedInDao() = runBlocking {
        manager.handoffToAskAi(
            question = "How does local LLM inference work?",
            contextPassages = listOf("LiteRT-LM runs quantized weights on CPU.")
        )
        val pending = manager.pendingHandoff.value
        assertNotNull(pending)
        val id = pending!!.id
        assertEquals("ACTIVE", fakeDao.sessions[id]?.status)

        manager.clearPendingHandoff()
        assertNull(manager.pendingHandoff.value)
        assertEquals("DISMISSED", fakeDao.sessions[id]?.status)
    }

    @Test
    fun handoffLearnToWriter_boundsTo1000Tokens() {
        val largeNotes = "Lesson section content discussing technical specifications. ".repeat(150)
        manager.handoffLearnToWriter(
            topic = "Operating Systems",
            lessonNotes = largeNotes
        )

        val pending = manager.pendingHandoff.value
        assertNotNull(pending)
        assertEquals("LEARN_EXPLAIN", pending!!.sourceWorkspace)
        assertEquals("CREATE_WRITE", pending.targetWorkspace)
        assertEquals("Study Notes: Operating Systems", pending.title)
        assertNotNull(pending.textSnippet)

        val tokenEstimate = ContextWindowOptimizer.estimateTokens(pending.textSnippet!!)
        assertTrue("Expected token estimate <= 1000, got $tokenEstimate", tokenEstimate <= 1000)
    }

    @Test
    fun handoffTroubleshootToWriter_setsProblemTitleAndReport() {
        val largeLog = "Step diagnosis observation and resolution notes. ".repeat(150)
        manager.handoffTroubleshootToWriter(
            problemTitle = "Overheating Battery",
            repairLog = largeLog
        )

        val pending = manager.pendingHandoff.value
        assertNotNull(pending)
        assertEquals("PROBLEM_SOLVER", pending!!.sourceWorkspace)
        assertEquals("CREATE_WRITE", pending.targetWorkspace)
        assertEquals("Service Report: Overheating Battery", pending.title)
        assertNotNull(pending.textSnippet)

        val tokenEstimate = ContextWindowOptimizer.estimateTokens(pending.textSnippet!!)
        assertTrue("Expected token estimate <= 1000, got $tokenEstimate", tokenEstimate <= 1000)
    }

    @Test
    fun restoreLatestActiveHandoff_recoversUnconsumedSession() = runBlocking {
        val activeEntity = TaskSessionEntity(
            id = "sess_active_101",
            title = "Unfinished Diagnostic",
            createdAt = 1000L,
            updatedAt = 2000L,
            status = "ACTIVE",
            sourceWorkspace = "IMAGE_ANALYSIS",
            targetWorkspace = "PROBLEM_SOLVER",
            contextPayload = "Camera inspection shows cracked capacitor",
            tagsJson = "[]"
        )
        fakeDao.insertSession(activeEntity)

        val newManager = SharedContextManager(fakeDao, CoroutineScope(Dispatchers.Unconfined))
        assertNull(newManager.pendingHandoff.value)

        val restored = newManager.restoreLatestActiveHandoff()
        assertNotNull(restored)
        assertEquals("sess_active_101", restored!!.id)
        assertEquals("IMAGE_ANALYSIS", restored.sourceWorkspace)
        assertEquals("PROBLEM_SOLVER", restored.targetWorkspace)
        assertEquals("Unfinished Diagnostic", restored.title)
        assertEquals("Camera inspection shows cracked capacitor", restored.textSnippet)
        assertEquals(restored, newManager.pendingHandoff.value)
    }

    @Test
    fun handoffToTasks_setsTargetWorkspaceAndBoundsTokens() {
        val largeTaskText = "Detailed task planning and action items list. ".repeat(150)
        manager.handoffToTasks(
            sourceWorkspace = "LEARN_EXPLAIN",
            title = "Study Checklist",
            taskSummary = largeTaskText
        )

        val pending = manager.pendingHandoff.value
        assertNotNull(pending)
        assertEquals("LEARN_EXPLAIN", pending!!.sourceWorkspace)
        assertEquals("TASK_AUTOMATION", pending.targetWorkspace)
        assertEquals("Study Checklist", pending.title)
        assertNotNull(pending.textSnippet)

        val tokenEstimate = ContextWindowOptimizer.estimateTokens(pending.textSnippet!!)
        assertTrue("Expected token estimate <= 1000, got $tokenEstimate", tokenEstimate <= 1000)
    }

    @Test
    fun handoffResearchToWriter_preservesSourceReferences() {
        manager.handoffResearchToWriter(
            title = "Comparative Synthesis",
            synthesisReport = "Research paper comparison report.",
            sourceDocIds = listOf("doc_1", "doc_2", "pack_1")
        )

        val pending = manager.pendingHandoff.value
        assertNotNull(pending)
        assertEquals("CROSS_SOURCE_QA", pending!!.sourceWorkspace)
        assertEquals("CREATE_WRITE", pending.targetWorkspace)
        assertEquals("Comparative Synthesis", pending.title)
        assertEquals("Research paper comparison report.", pending.textSnippet)
        assertEquals(listOf("doc_1", "doc_2", "pack_1"), pending.sourceReferences)
    }

    @Test
    fun concurrentHandoffAndConsume_doesNotDeadlockOrCorruptState() = runBlocking {
        kotlinx.coroutines.coroutineScope {
            val jobs = (1..50).map { i ->
                async(Dispatchers.Default) {
                    manager.handoffToWriter(
                        title = "Concurrent Task $i",
                        initialDraft = "Snippet content $i"
                    )
                    manager.consumePendingHandoff()
                }
            }
            jobs.forEach { it.await() }
        }
    }
}
