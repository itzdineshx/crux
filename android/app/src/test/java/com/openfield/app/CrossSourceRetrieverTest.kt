package com.openfield.app

import com.openfield.app.core.model.KnowledgeSourceType
import com.openfield.app.data.local.dao.ChatDao
import com.openfield.app.data.local.dao.DocumentDao
import com.openfield.app.data.local.dao.KnowledgePackDao
import com.openfield.app.data.local.dao.ModeSessionDao
import com.openfield.app.data.local.entity.ChatMessageEntity
import com.openfield.app.data.local.entity.ChatSessionEntity
import com.openfield.app.data.local.entity.DocumentChunkEntity
import com.openfield.app.data.local.entity.DocumentEntity
import com.openfield.app.data.local.entity.KnowledgePackArticleEntity
import com.openfield.app.data.local.entity.KnowledgePackEntity
import com.openfield.app.data.local.entity.WritingDraftEntity
import com.openfield.app.feature.document.rag.CrossSourceRetriever
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class CrossSourceRetrieverTest {

    @Test
    fun retrieveEvidence_retrievesFromAllFourSourceTypes() = runBlocking {
        val testDoc = DocumentEntity(
            id = "doc_1",
            name = "Battery Manual.pdf",
            uriString = "content://doc_1",
            sizeBytes = 1024,
            formattedSize = "1 KB",
            pageCount = 5,
            summary = "Battery safety instructions",
            isScanned = false
        )
        val testDocChunk = DocumentChunkEntity(
            documentId = "doc_1",
            pageNumber = 2,
            chunkIndex = 0,
            text = "Always check the battery voltage with a multimeter before charging."
        )

        val testPack = KnowledgePackEntity(
            id = "pack_1",
            title = "Hardware Troubleshooting",
            description = "Electronics diagnostic handbook",
            size = "500 KB",
            isInstalled = true,
            category = "Hardware",
            iconColorHex = 0xFF1E88E5,
            topicsJson = "[\"battery\", \"voltage\"]"
        )
        val testPackArticle = KnowledgePackArticleEntity(
            id = "art_1",
            packId = "pack_1",
            title = "Voltage Diagnostics",
            section = "Power System",
            content = "Nominal voltage should remain steady under peak charging loads.",
            tagsJson = "[\"power\"]",
            orderIndex = 1
        )

        val testDraft = WritingDraftEntity(
            id = "draft_1",
            title = "Field Engineering Notes",
            intent = "RESEARCH",
            tone = "TECHNICAL",
            content = "Observed voltage drops during battery test cycle. Adjust multimeter calibration.",
            wordCount = 12,
            updatedAt = System.currentTimeMillis()
        )

        val testChat = ChatSessionEntity(
            id = "chat_1",
            title = "Battery Repair Discussion",
            preview = "Q&A on battery voltage",
            lastUpdated = System.currentTimeMillis(),
            messageCount = 2
        )
        val testChatMessages = listOf(
            ChatMessageEntity(
                id = "msg_1",
                sessionId = "chat_1",
                isUser = true,
                text = "What is the recommended voltage for charging?"
            ),
            ChatMessageEntity(
                id = "msg_2",
                sessionId = "chat_1",
                isUser = false,
                text = "Recommended voltage is 12.6V for standard lead-acid batteries."
            )
        )

        val mockDocumentDao = Proxy.newProxyInstance(
            DocumentDao::class.java.classLoader,
            arrayOf(DocumentDao::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getDocument" -> if (args?.get(0) == "doc_1") testDoc else null
                "searchChunksInDocument" -> if (args?.get(0) == "doc_1") listOf(testDocChunk) else emptyList<DocumentChunkEntity>()
                "getChunksForDocument" -> listOf(testDocChunk)
                else -> null
            }
        } as DocumentDao

        val mockPackDao = Proxy.newProxyInstance(
            KnowledgePackDao::class.java.classLoader,
            arrayOf(KnowledgePackDao::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getPackById" -> if (args?.get(0) == "pack_1") testPack else null
                "getArticlesForPack" -> if (args?.get(0) == "pack_1") listOf(testPackArticle) else emptyList<KnowledgePackArticleEntity>()
                else -> null
            }
        } as KnowledgePackDao

        val mockModeSessionDao = Proxy.newProxyInstance(
            ModeSessionDao::class.java.classLoader,
            arrayOf(ModeSessionDao::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getWritingDraft" -> if (args?.get(0) == "draft_1") testDraft else null
                else -> null
            }
        } as ModeSessionDao

        val mockChatDao = Proxy.newProxyInstance(
            ChatDao::class.java.classLoader,
            arrayOf(ChatDao::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getSession" -> if (args?.get(0) == "chat_1") testChat else null
                "getMessages" -> if (args?.get(0) == "chat_1") testChatMessages else emptyList<ChatMessageEntity>()
                else -> null
            }
        } as ChatDao

        val retriever = CrossSourceRetriever(
            documentDao = mockDocumentDao,
            knowledgePackDao = mockPackDao,
            modeSessionDao = mockModeSessionDao,
            chatDao = mockChatDao
        )

        val results = retriever.retrieveEvidence(
            query = "battery voltage charging",
            sourceIds = listOf("doc_1", "pack_1", "draft_1", "chat_1"),
            maxTotalChunks = 8
        )

        assertTrue("Results should not be empty", results.isNotEmpty())
        val sourceTypes = results.map { it.sourceType }.toSet()
        assertTrue("Must include DOCUMENT", sourceTypes.contains(KnowledgeSourceType.DOCUMENT))
        assertTrue("Must include KNOWLEDGE_PACK", sourceTypes.contains(KnowledgeSourceType.KNOWLEDGE_PACK))
        assertTrue("Must include NOTE", sourceTypes.contains(KnowledgeSourceType.NOTE))
        assertTrue("Must include CONVERSATION", sourceTypes.contains(KnowledgeSourceType.CONVERSATION))

        val noteItem = results.find { it.sourceType == KnowledgeSourceType.NOTE }!!
        assertEquals("draft_1", noteItem.sourceId)
        assertEquals("Field Engineering Notes", noteItem.sourceTitle)
        assertTrue(noteItem.text.contains("voltage drops"))

        val chatItem = results.find { it.sourceType == KnowledgeSourceType.CONVERSATION }!!
        assertEquals("chat_1", chatItem.sourceId)
        assertEquals("Battery Repair Discussion", chatItem.sourceTitle)
        assertTrue(chatItem.text.contains("12.6V"))
    }

    @Test
    fun retrieveEvidence_respectsScopedSourceIds() = runBlocking {
        val testDraft = WritingDraftEntity(
            id = "draft_1",
            title = "Solar Panels",
            intent = "NOTE",
            tone = "CASUAL",
            content = "Solar panels output direct current.",
            wordCount = 6,
            updatedAt = System.currentTimeMillis()
        )

        val mockDocDao = Proxy.newProxyInstance(
            DocumentDao::class.java.classLoader,
            arrayOf(DocumentDao::class.java)
        ) { _, _, _ -> null } as DocumentDao

        val mockPackDao = Proxy.newProxyInstance(
            KnowledgePackDao::class.java.classLoader,
            arrayOf(KnowledgePackDao::class.java)
        ) { _, _, _ -> null } as KnowledgePackDao

        val mockModeSessionDao = Proxy.newProxyInstance(
            ModeSessionDao::class.java.classLoader,
            arrayOf(ModeSessionDao::class.java)
        ) { _, method, args ->
            if (method.name == "getWritingDraft" && args?.get(0) == "draft_1") testDraft else null
        } as ModeSessionDao

        val mockChatDao = Proxy.newProxyInstance(
            ChatDao::class.java.classLoader,
            arrayOf(ChatDao::class.java)
        ) { _, _, _ -> null } as ChatDao

        val retriever = CrossSourceRetriever(mockDocDao, mockPackDao, mockModeSessionDao, mockChatDao)
        val results = retriever.retrieveEvidence(
            query = "solar output",
            sourceIds = listOf("draft_1"),
            maxTotalChunks = 4
        )

        assertEquals(1, results.size)
        assertEquals(KnowledgeSourceType.NOTE, results.first().sourceType)
        assertEquals("draft_1", results.first().sourceId)
    }

    @Test
    fun retrieveEvidence_handlesMissingOrDeletedSourcesGracefully() = runBlocking {
        val mockDocDao = Proxy.newProxyInstance(DocumentDao::class.java.classLoader, arrayOf(DocumentDao::class.java)) { _, _, _ -> null } as DocumentDao
        val mockPackDao = Proxy.newProxyInstance(KnowledgePackDao::class.java.classLoader, arrayOf(KnowledgePackDao::class.java)) { _, _, _ -> null } as KnowledgePackDao
        val mockModeSessionDao = Proxy.newProxyInstance(ModeSessionDao::class.java.classLoader, arrayOf(ModeSessionDao::class.java)) { _, _, _ -> null } as ModeSessionDao
        val mockChatDao = Proxy.newProxyInstance(ChatDao::class.java.classLoader, arrayOf(ChatDao::class.java)) { _, _, _ -> null } as ChatDao

        val retriever = CrossSourceRetriever(mockDocDao, mockPackDao, mockModeSessionDao, mockChatDao)
        val results = retriever.retrieveEvidence(
            query = "anything",
            sourceIds = listOf("deleted_doc", "deleted_note", "deleted_chat"),
            maxTotalChunks = 4
        )

        assertTrue(results.isEmpty())
    }
}
