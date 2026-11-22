package com.openfield.app

import com.openfield.app.core.model.KnowledgeSourceType
import com.openfield.app.data.local.entity.ChatMessageEntity
import com.openfield.app.data.local.entity.ChatSessionEntity
import com.openfield.app.data.local.entity.DocumentChunkEntity
import com.openfield.app.data.local.entity.DocumentEntity
import com.openfield.app.data.local.entity.KnowledgePackEntity
import com.openfield.app.data.local.entity.WritingDraftEntity
import com.openfield.app.feature.document.rag.UnifiedSearchEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class UnifiedSearchEngineTest {

    private val engine = createTestEngine()

    @Test
    fun sanitizeQuery_removesStopWordsAndPunctuation() {
        val query = "What is the battery replacement procedure for the scanner?"
        val terms = engine.sanitizeQuery(query)

        assertFalse(terms.contains("what"))
        assertFalse(terms.contains("is"))
        assertFalse(terms.contains("the"))
        assertFalse(terms.contains("for"))
        assertTrue(terms.contains("battery"))
        assertTrue(terms.contains("replacement"))
        assertTrue(terms.contains("procedure"))
        assertTrue(terms.contains("scanner"))
    }

    @Test
    fun sanitizeQuery_preservesUnicodeHindiAndTamilAndAccentedLetters() {
        val hindiQuery = "प्राथमिक चिकित्सा" // First aid in Hindi
        val hindiTerms = engine.sanitizeQuery(hindiQuery)
        assertTrue("Must preserve Hindi Devanagari terms", hindiTerms.contains("प्राथमिक"))
        assertTrue("Must preserve Hindi Devanagari terms", hindiTerms.contains("चिकित्सा"))

        val tamilQuery = "மருத்துவம் உதவி" // Medical help in Tamil
        val tamilTerms = engine.sanitizeQuery(tamilQuery)
        assertTrue("Must preserve Tamil script terms", tamilTerms.contains("மருத்துவம்"))
        assertTrue("Must preserve Tamil script terms", tamilTerms.contains("உதவி"))

        val accentedQuery = "résumé déjà vu"
        val accentedTerms = engine.sanitizeQuery(accentedQuery)
        assertTrue("Must preserve accented Latin terms", accentedTerms.contains("résumé"))
    }

    @Test
    fun generateSnippet_centersAroundMatchedTerms() {
        val fullText = "Preliminary safety inspection. Ensure that the device is unplugged. The battery replacement procedure requires unscrewing the back panel with a Phillips screwdriver. Once opened, disconnect the lithium cell."
        val terms = listOf("battery", "replacement")

        val snippet = engine.generateSnippet(fullText, terms, maxChars = 80)

        assertTrue(snippet.contains("battery replacement"))
        assertTrue(snippet.length <= 85) // Including ellipsis
    }

    @Test
    fun generateSnippet_handlesShortTextGracefully() {
        val shortText = "Battery status OK."
        val terms = listOf("battery")

        val snippet = engine.generateSnippet(shortText, terms, maxChars = 100)

        assertEquals("Battery status OK.", snippet)
    }

    @Test
    fun search_returnsAllFourSourcesWhenNoFilterSpecified() = runBlocking {
        val results = engine.search("battery")

        assertTrue(results.isNotEmpty())
        val sourceTypes = results.map { it.sourceType }.toSet()

        assertTrue("Should include documents", sourceTypes.contains(KnowledgeSourceType.DOCUMENT))
        assertTrue("Should include chats", sourceTypes.contains(KnowledgeSourceType.CONVERSATION))
        assertTrue("Should include notes", sourceTypes.contains(KnowledgeSourceType.NOTE))
        assertTrue("Should include knowledge packs", sourceTypes.contains(KnowledgeSourceType.KNOWLEDGE_PACK))
    }

    @Test
    fun search_filtersBySourceType() = runBlocking {
        val docOnly = engine.search("battery", filterType = KnowledgeSourceType.DOCUMENT)
        assertTrue(docOnly.isNotEmpty())
        assertTrue(docOnly.all { it.sourceType == KnowledgeSourceType.DOCUMENT })

        val chatOnly = engine.search("battery", filterType = KnowledgeSourceType.CONVERSATION)
        assertTrue(chatOnly.isNotEmpty())
        assertTrue(chatOnly.all { it.sourceType == KnowledgeSourceType.CONVERSATION })

        val noteOnly = engine.search("battery", filterType = KnowledgeSourceType.NOTE)
        assertTrue(noteOnly.isNotEmpty())
        assertTrue(noteOnly.all { it.sourceType == KnowledgeSourceType.NOTE })

        val packOnly = engine.search("battery", filterType = KnowledgeSourceType.KNOWLEDGE_PACK)
        assertTrue(packOnly.isNotEmpty())
        assertTrue(packOnly.all { it.sourceType == KnowledgeSourceType.KNOWLEDGE_PACK })
    }

    @Test
    fun search_respectsScopeSourceIds() = runBlocking {
        val scoped = engine.search("battery", scopeSourceIds = listOf("doc_1", "note_1"))

        assertTrue(scoped.isNotEmpty())
        assertTrue(scoped.all { it.sourceId in setOf("doc_1", "note_1") })
    }

    @Test
    fun search_extractsMatchingChatMessageSnippet() = runBlocking {
        val chatResults = engine.search("calibration", filterType = KnowledgeSourceType.CONVERSATION)

        assertTrue(chatResults.isNotEmpty())
        val match = chatResults.first { it.sourceId == "chat_1" }
        assertTrue(match.snippet.contains("calibration", ignoreCase = true))
    }

    @Test
    fun search_searchesArticleBodyInKnowledgePacks() = runBlocking {
        // "degradation" exists only inside the article content, not in pack title or description
        val packResults = engine.search("degradation", filterType = KnowledgeSourceType.KNOWLEDGE_PACK)

        assertTrue("Should return article body match", packResults.isNotEmpty())
        val match = packResults.first { it.sourceId == "pack_1" }
        assertTrue(match.sourceTitle.contains("Lithium Cell Storage Guidelines"))
        assertTrue(match.snippet.contains("degradation", ignoreCase = true))
    }

    @Test
    fun search_excludesDeletedDocumentsEvenIfChunksExist() = runBlocking {
        // If a document was deleted, getDocument returns null
        val docResults = engine.search("battery", scopeSourceIds = listOf("doc_deleted"))

        assertTrue("Deleted document chunks must be excluded", docResults.none { it.sourceId == "doc_deleted" })
    }

    private companion object {
        fun createTestEngine(): UnifiedSearchEngine {
            val docDao = Proxy.newProxyInstance(
                com.openfield.app.data.local.dao.DocumentDao::class.java.classLoader,
                arrayOf(com.openfield.app.data.local.dao.DocumentDao::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "searchChunksGlobal" -> listOf(
                        DocumentChunkEntity(documentId = "doc_1", pageNumber = 4, chunkIndex = 0, text = "The battery replacement procedure is described in section 4.")
                    )
                    "searchChunksInDocuments" -> {
                        val ids = args[0] as List<*>
                        if ("doc_1" in ids) {
                            listOf(DocumentChunkEntity(documentId = "doc_1", pageNumber = 4, chunkIndex = 0, text = "The battery replacement procedure is described in section 4."))
                        } else emptyList<DocumentChunkEntity>()
                    }
                    "getDocument" -> DocumentEntity(
                        id = "doc_1",
                        name = "Hardware Service Manual",
                        uriString = "content://docs/hardware.pdf",
                        sizeBytes = 1024L,
                        formattedSize = "1 MB",
                        pageCount = 10,
                        summary = "Manual",
                        isScanned = false,
                        createdAt = 1000L
                    )
                    else -> null
                }
            } as com.openfield.app.data.local.dao.DocumentDao

            val chatDao = Proxy.newProxyInstance(
                com.openfield.app.data.local.dao.ChatDao::class.java.classLoader,
                arrayOf(com.openfield.app.data.local.dao.ChatDao::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "searchSessionsWithMessages" -> listOf(
                        ChatSessionEntity(
                            id = "chat_1",
                            title = "Battery Troubleshooting",
                            preview = "Discussion regarding battery drain and calibration.",
                            lastUpdated = 1000L,
                            messageCount = 2
                        )
                    )
                    "getMessages" -> listOf(
                        ChatMessageEntity(
                            id = "msg_1",
                            sessionId = "chat_1",
                            isUser = false,
                            text = "To fix the drift, complete full battery sensor calibration overnight.",
                            timestamp = 1000L
                        )
                    )
                    else -> null
                }
            } as com.openfield.app.data.local.dao.ChatDao

            val modeDao = Proxy.newProxyInstance(
                com.openfield.app.data.local.dao.ModeSessionDao::class.java.classLoader,
                arrayOf(com.openfield.app.data.local.dao.ModeSessionDao::class.java)
            ) { _, method, _ ->
                when (method.name) {
                    "getWritingDraftsList" -> listOf(
                        WritingDraftEntity(
                            id = "note_1",
                            title = "Field Notes on Battery",
                            intent = "NOTE",
                            tone = "INFORMAL",
                            content = "Checked the battery terminals; no visible corrosion.",
                            wordCount = 7
                        )
                    )
                    else -> null
                }
            } as com.openfield.app.data.local.dao.ModeSessionDao

            val packDao = Proxy.newProxyInstance(
                com.openfield.app.data.local.dao.KnowledgePackDao::class.java.classLoader,
                arrayOf(com.openfield.app.data.local.dao.KnowledgePackDao::class.java)
            ) { _, method, _ ->
                when (method.name) {
                    "getKnowledgePacks" -> listOf(
                        KnowledgePackEntity(
                            id = "pack_1",
                            title = "Solar & Battery Guide",
                            description = "Guide on lithium battery maintenance and storage.",
                            size = "15 MB",
                            isInstalled = true,
                            category = "Hardware",
                            iconColorHex = 0xFF1E88E5L,
                            topicsJson = "[\"battery\", \"storage\"]"
                        )
                    )
                    "getArticlesForPack" -> listOf(
                        com.openfield.app.data.local.entity.KnowledgePackArticleEntity(
                            id = "art_1",
                            packId = "pack_1",
                            title = "Lithium Cell Storage Guidelines",
                            section = "Storage & Safety",
                            content = "Store lithium cells at 50% state of charge in a cool, dry place to prevent degradation.",
                            tagsJson = "[\"battery\", \"storage\"]",
                            orderIndex = 1
                        )
                    )
                    else -> null
                }
            } as com.openfield.app.data.local.dao.KnowledgePackDao

            return UnifiedSearchEngine(docDao, chatDao, modeDao, packDao)
        }
    }
}
