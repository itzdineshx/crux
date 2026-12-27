package com.openfield.app

import com.openfield.app.data.local.dao.ModeSessionDao
import com.openfield.app.data.local.entity.LearningSessionEntity
import com.openfield.app.data.local.entity.TroubleshootSessionEntity
import com.openfield.app.data.local.entity.WritingDraftEntity
import com.openfield.app.feature.ai.controller.WritingController
import com.openfield.app.feature.ai.mode.AiOrchestrator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WritingUndoStackTest {

    private class FakeModeSessionDao : ModeSessionDao {
        override fun getTroubleshootSessionsFlow() = flowOf(emptyList<TroubleshootSessionEntity>())
        override suspend fun getTroubleshootSession(id: String): TroubleshootSessionEntity? = null
        override suspend fun insertTroubleshootSession(session: TroubleshootSessionEntity) {}
        override suspend fun updateTroubleshootSession(session: TroubleshootSessionEntity) {}
        override suspend fun deleteTroubleshootSession(id: String) {}
        override fun getLearningSessionsFlow() = flowOf(emptyList<LearningSessionEntity>())
        override suspend fun getLearningSession(id: String): LearningSessionEntity? = null
        override suspend fun insertLearningSession(session: LearningSessionEntity) {}
        override suspend fun updateLearningSession(session: LearningSessionEntity) {}
        override suspend fun deleteLearningSession(id: String) {}
        override fun getWritingDraftsFlow() = flowOf(emptyList<WritingDraftEntity>())
        override suspend fun getWritingDraftsList() = emptyList<WritingDraftEntity>()
        override suspend fun getWritingDraft(id: String): WritingDraftEntity? = null
        override suspend fun insertWritingDraft(draft: WritingDraftEntity) {}
        override suspend fun updateWritingDraft(draft: WritingDraftEntity) {}
        override suspend fun getAllTroubleshootSessions() = emptyList<TroubleshootSessionEntity>()
        override suspend fun insertTroubleshootSessions(sessions: List<TroubleshootSessionEntity>) {}
        override suspend fun getAllLearningSessions() = emptyList<LearningSessionEntity>()
        override suspend fun insertLearningSessions(sessions: List<LearningSessionEntity>) {}
        override suspend fun insertWritingDrafts(drafts: List<WritingDraftEntity>) {}
        override suspend fun deleteWritingDraft(id: String) {}
        override suspend fun clearAllTroubleshootSessions() {}
        override suspend fun clearAllLearningSessions() {}
        override suspend fun clearAllWritingDrafts() {}
    }

    @Test
    fun undoLastChange_walksBackThroughMultipleRevisions() {
        val controller = WritingController(
            AiOrchestrator(FakeLocalAiEngine()),
            FakeModeSessionDao(),
            CoroutineScope(Dispatchers.Unconfined)
        )
        controller.setPrompt("Write a short note")
        controller.updateDocumentContent("Draft v1")
        controller.generateDraft()
        assertEquals(1, controller.undoDepth.value)
        assertEquals("Draft v1", controller.previousContent.value)

        controller.updateDocumentContent("Draft v2")
        controller.generateDraft()
        assertEquals(2, controller.undoDepth.value)

        controller.undoLastChange()
        assertEquals("Draft v2", controller.documentContent.value)
        assertEquals(1, controller.undoDepth.value)

        controller.undoLastChange()
        assertEquals("Draft v1", controller.documentContent.value)
        assertEquals(0, controller.undoDepth.value)
        assertNull(controller.previousContent.value)
    }
}
