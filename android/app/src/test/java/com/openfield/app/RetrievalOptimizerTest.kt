package com.openfield.app

import com.openfield.app.core.model.KnowledgeEvidence
import com.openfield.app.core.model.KnowledgeSourceType
import com.openfield.app.feature.document.rag.RetrievalOptimizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetrievalOptimizerTest {

    @Test
    fun expandQueryTerms_expandsCommonAcronymsAndTerms() {
        val expanded = RetrievalOptimizer.expandQueryTerms(listOf("ai", "db", "carb"))

        assertTrue(expanded.contains("ai"))
        assertTrue(expanded.contains("artificial intelligence"))
        assertTrue(expanded.contains("db"))
        assertTrue(expanded.contains("database"))
        assertTrue(expanded.contains("carb"))
        assertTrue(expanded.contains("carburetor"))
    }

    @Test
    fun expandQueryTerms_unknownTerm_returnsOnlyOriginalTerm() {
        val expanded = RetrievalOptimizer.expandQueryTerms(listOf("photosynthesis"))
        assertEquals(listOf("photosynthesis"), expanded)
    }

    @Test
    fun scoreChunk_withHeadingContainingTerm_appliesHeadingBoost() {
        val textWithHeading = """
            ## Database Architecture
            SQLite is a relational engine.
        """.trimIndent()

        val textWithoutHeading = "SQLite is a relational engine."

        val scoreHeading = RetrievalOptimizer.scoreChunk(textWithHeading, listOf("database"))
        val scorePlain = RetrievalOptimizer.scoreChunk(textWithoutHeading, listOf("database"))

        assertTrue(scoreHeading > scorePlain)
        assertEquals(0f, scorePlain, 0.001f) // "database" not in textWithoutHeading
    }

    @Test
    fun fairShareInterleave_roundRobinDistributesEvidenceAcrossSources() {
        val doc1Chunks = listOf(
            createEvidence("doc_1", "Doc 1 Chunk 1"),
            createEvidence("doc_1", "Doc 1 Chunk 2"),
            createEvidence("doc_1", "Doc 1 Chunk 3")
        )
        val doc2Chunks = listOf(
            createEvidence("doc_2", "Doc 2 Chunk 1"),
            createEvidence("doc_2", "Doc 2 Chunk 2")
        )
        val packChunks = listOf(
            createEvidence("pack_1", "Pack 1 Overview")
        )

        val map = mapOf(
            "doc_1" to doc1Chunks,
            "doc_2" to doc2Chunks,
            "pack_1" to packChunks
        )

        val interleaved = RetrievalOptimizer.fairShareInterleave(map, maxTotal = 4)

        assertEquals(4, interleaved.size)
        // First 3 items should come from each of the 3 sources
        assertEquals("doc_1", interleaved[0].sourceId)
        assertEquals("doc_2", interleaved[1].sourceId)
        assertEquals("pack_1", interleaved[2].sourceId)
        // 4th item cycles back to doc_1
        assertEquals("doc_1", interleaved[3].sourceId)
    }

    @Test
    fun suppressDuplicates_removesHighlySimilarChunks() {
        val p1 = createEvidence("doc_1", "The quick brown fox jumps over the lazy dog near the river bank.")
        val p2 = createEvidence("doc_1", "The quick brown fox jumps over the lazy dog near the river shore.") // >80% similar
        val p3 = createEvidence("doc_2", "Completely different topic regarding thermal dissipation and copper heatsinks.")

        val list = listOf(p1, p2, p3)
        val deduplicated = RetrievalOptimizer.suppressDuplicates(list, similarityThreshold = 0.70f)

        assertEquals(2, deduplicated.size)
        assertEquals(p1.text, deduplicated[0].text)
        assertEquals(p3.text, deduplicated[1].text)
    }

    @Test
    fun evaluateConfidence_handlesEmptyAndScoredEvidence() {
        val emptyConf = RetrievalOptimizer.evaluateConfidence(emptyList())
        assertEquals(com.openfield.app.feature.document.rag.RetrievalConfidenceLevel.INSUFFICIENT, emptyConf.level)

        val highEvidence = listOf(
            createEvidence("doc_1", "Text 1").copy(relevanceScore = 1.2f),
            createEvidence("doc_2", "Text 2").copy(relevanceScore = 0.8f)
        )
        val highConf = RetrievalOptimizer.evaluateConfidence(highEvidence)
        assertEquals(com.openfield.app.feature.document.rag.RetrievalConfidenceLevel.HIGH, highConf.level)

        val lowEvidence = listOf(
            createEvidence("doc_1", "Text 1").copy(relevanceScore = 0.2f)
        )
        val lowConf = RetrievalOptimizer.evaluateConfidence(lowEvidence)
        assertEquals(com.openfield.app.feature.document.rag.RetrievalConfidenceLevel.LOW, lowConf.level)
    }

    private fun createEvidence(sourceId: String, text: String) = KnowledgeEvidence(
        evidenceId = "ev_${System.nanoTime()}",
        sourceId = sourceId,
        sourceTitle = "Title",
        sourceType = KnowledgeSourceType.DOCUMENT,
        text = text
    )
}
