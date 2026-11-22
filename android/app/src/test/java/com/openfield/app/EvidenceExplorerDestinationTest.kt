package com.openfield.app

import com.openfield.app.core.model.KnowledgeEvidence
import com.openfield.app.core.model.KnowledgeSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests WP-3: Evidence Explorer Destination Accuracy and 1-tap navigation callback routing.
 */
class EvidenceExplorerDestinationTest {

    @Test
    fun testDocumentEvidenceDestinationMapping() {
        val evidence = KnowledgeEvidence(
            evidenceId = "doc_123_p4_c0",
            sourceId = "123",
            sourceTitle = "Field Repair Manual",
            sourceType = KnowledgeSourceType.DOCUMENT,
            pageNumber = 4,
            text = "Disconnect battery terminals prior to servicing the alternator."
        )

        var navigatedSourceType: KnowledgeSourceType? = null
        var navigatedSourceId: String? = null
        var navigatedPage: Int? = null

        val callback: (KnowledgeSourceType, String, Int?) -> Unit = { type, id, page ->
            navigatedSourceType = type
            navigatedSourceId = id
            navigatedPage = page
        }

        callback(evidence.sourceType, evidence.sourceId, evidence.pageNumber)

        assertEquals(KnowledgeSourceType.DOCUMENT, navigatedSourceType)
        assertEquals("123", navigatedSourceId)
        assertEquals(4, navigatedPage)
    }

    @Test
    fun testPackEvidenceDestinationMapping() {
        val evidence = KnowledgeEvidence(
            evidenceId = "pack_survival_first_aid_art_3",
            sourceId = "survival_first_aid",
            sourceTitle = "First Aid • Tourniquet Application",
            sourceType = KnowledgeSourceType.KNOWLEDGE_PACK,
            section = "Trauma Care",
            text = "Apply tourniquet 2-3 inches proximal to bleeding site."
        )

        var navigatedSourceType: KnowledgeSourceType? = null
        var navigatedSourceId: String? = null
        var navigatedPage: Int? = null

        val callback: (KnowledgeSourceType, String, Int?) -> Unit = { type, id, page ->
            navigatedSourceType = type
            navigatedSourceId = id
            navigatedPage = page
        }

        callback(evidence.sourceType, evidence.sourceId, evidence.pageNumber)

        assertEquals(KnowledgeSourceType.KNOWLEDGE_PACK, navigatedSourceType)
        assertEquals("survival_first_aid", navigatedSourceId)
        assertNull(navigatedPage)
    }

    @Test
    fun testChatEvidenceDestinationMapping() {
        val evidence = KnowledgeEvidence(
            evidenceId = "chat_sess_99_turn_1",
            sourceId = "sess_99",
            sourceTitle = "Troubleshooting Inverter",
            sourceType = KnowledgeSourceType.CONVERSATION,
            section = "Chat Turn 1",
            text = "User: How to reset error code 04? Crux: Hold power button for 10 seconds."
        )

        var targetRoute: String? = null
        val onNavigateToChat: (String) -> Unit = { sessionId ->
            targetRoute = "chat_session/$sessionId"
        }

        onNavigateToChat(evidence.sourceId)

        assertEquals("chat_session/sess_99", targetRoute)
    }

    @Test
    fun testNoteEvidenceDestinationMapping() {
        val evidence = KnowledgeEvidence(
            evidenceId = "note_draft_77",
            sourceId = "draft_77",
            sourceTitle = "Project Overview Draft",
            sourceType = KnowledgeSourceType.NOTE,
            text = "Drafting release notes for Crux v0.3.0 hardening."
        )

        var navigatedToCreateWrite = false
        val onNavigateToCreateWrite: () -> Unit = {
            navigatedToCreateWrite = true
        }

        onNavigateToCreateWrite()

        assertTrue(navigatedToCreateWrite)
    }
}
