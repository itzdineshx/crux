package com.openfield.app.feature.document.rag

import com.openfield.app.core.model.KnowledgeEvidence
import com.openfield.app.core.model.KnowledgeSourceType
import com.openfield.app.core.util.PerformanceTracker
import com.openfield.app.data.local.dao.ChatDao
import com.openfield.app.data.local.dao.DocumentDao
import com.openfield.app.data.local.dao.KnowledgePackDao
import com.openfield.app.data.local.dao.ModeSessionDao
import com.openfield.app.feature.ai.context.ContextWindowOptimizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Retrieves, ranks, and budgets evidence across multiple local sources for cross-source AI reasoning.
 * Supports Documents, Knowledge Packs, Notes (Writing Drafts), and Saved Conversations.
 */
class CrossSourceRetriever(
    private val documentDao: DocumentDao,
    private val knowledgePackDao: KnowledgePackDao,
    private val modeSessionDao: ModeSessionDao,
    private val chatDao: ChatDao
) {

    /**
     * Retrieves up to [maxTotalChunks] evidence passages across [sourceIds], ensuring no single source
     * starves others and context remains bounded to ~1,200 tokens.
     */
    suspend fun retrieveEvidence(
        query: String,
        sourceIds: List<String>,
        maxTotalChunks: Int = 6
    ): List<KnowledgeEvidence> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        if (sourceIds.isEmpty() || query.isBlank()) return@withContext emptyList()

        val cleanTerms = sanitizeQuery(query)
        val expandedTerms = RetrievalOptimizer.expandQueryTerms(cleanTerms)
        val ftsQuery = if (expandedTerms.isNotEmpty()) {
            expandedTerms.joinToString(" OR ") { "$it*" }
        } else query.trim()

        val evidenceBySource = mutableMapOf<String, MutableList<KnowledgeEvidence>>()
        val maxPerSource = (maxTotalChunks / sourceIds.size).coerceAtLeast(2)

        // 1. Retrieve from Documents
        val documents = sourceIds.mapNotNull { documentDao.getDocument(it) }
        for (doc in documents) {
            val chunks = try {
                documentDao.searchChunksInDocument(doc.id, ftsQuery, limit = maxPerSource)
            } catch (e: Exception) {
                emptyList()
            }

            val candidateChunks = if (chunks.isNotEmpty()) {
                chunks
            } else {
                documentDao.getChunksForDocument(doc.id).take(1)
            }

            val docEvidence = candidateChunks.take(maxPerSource).map { chunk ->
                val score = RetrievalOptimizer.scoreChunk(chunk.text, cleanTerms).coerceAtLeast(0.5f)
                KnowledgeEvidence(
                    evidenceId = "doc_${chunk.documentId}_${chunk.pageNumber}_${chunk.chunkIndex}",
                    sourceId = chunk.documentId,
                    sourceTitle = doc.name,
                    sourceType = KnowledgeSourceType.DOCUMENT,
                    pageNumber = chunk.pageNumber,
                    text = chunk.text,
                    relevanceScore = score
                )
            }.sortedByDescending { it.relevanceScore }

            if (docEvidence.isNotEmpty()) {
                evidenceBySource[doc.id] = docEvidence.toMutableList()
            }
        }

        // 2. Retrieve from Knowledge Packs (Real Curated Domain Articles & Passages)
        val packs = sourceIds.mapNotNull { knowledgePackDao.getPackById(it) }.filter { it.isInstalled }
        for (pack in packs) {
            val articles = knowledgePackDao.getArticlesForPack(pack.id)
            val scoredArticles = articles.map { article ->
                val score = RetrievalOptimizer.scoreChunk(article.title + " " + article.content, cleanTerms)
                article to score
            }.sortedByDescending { it.second }

            val packEvidence = mutableListOf<KnowledgeEvidence>()
            val topArticles = if (scoredArticles.any { it.second > 0f }) {
                scoredArticles.filter { it.second > 0f }.take(maxPerSource)
            } else {
                scoredArticles.take(1)
            }

            for ((article, score) in topArticles) {
                // Extract bounded excerpt around matching terms or beginning of article
                val cleanContent = article.content.replace(Regex("#+\\s*"), "").trim()
                val excerpt = if (cleanContent.length > 500) cleanContent.take(500) + "…" else cleanContent

                packEvidence.add(
                    KnowledgeEvidence(
                        evidenceId = "pack_${pack.id}_${article.id}",
                        sourceId = pack.id,
                        sourceTitle = pack.title,
                        sourceType = KnowledgeSourceType.KNOWLEDGE_PACK,
                        section = "${article.section} • ${article.title}",
                        text = "### ${article.title} (${article.section})\n$excerpt",
                        relevanceScore = score.coerceAtLeast(0.6f)
                    )
                )
            }

            if (packEvidence.isEmpty()) {
                val packText = "${pack.title}: ${pack.description}\nKey Topics: ${pack.topicsJson}"
                packEvidence.add(
                    KnowledgeEvidence(
                        evidenceId = "pack_${pack.id}",
                        sourceId = pack.id,
                        sourceTitle = pack.title,
                        sourceType = KnowledgeSourceType.KNOWLEDGE_PACK,
                        section = pack.category,
                        text = packText,
                        relevanceScore = 0.5f
                    )
                )
            }
            evidenceBySource[pack.id] = packEvidence
        }

        // 3. Retrieve from Notes / Writing Drafts
        val drafts = sourceIds.mapNotNull { modeSessionDao.getWritingDraft(it) }
        for (draft in drafts) {
            if (draft.content.isBlank() && draft.title.isBlank()) continue

            // Split draft content by paragraphs
            val paragraphs = draft.content.split(Regex("\n\\s*\n"))
                .map { it.trim() }
                .filter { it.isNotBlank() }

            val candidateChunks = if (paragraphs.isNotEmpty()) {
                paragraphs
            } else listOf(draft.title)

            val scoredChunks = candidateChunks.mapIndexed { idx, chunkText ->
                val score = RetrievalOptimizer.scoreChunk(chunkText, cleanTerms)
                idx to (chunkText to score)
            }.sortedByDescending { it.second.second }

            val topChunks = if (scoredChunks.any { it.second.second > 0f }) {
                scoredChunks.filter { it.second.second > 0f }.take(maxPerSource)
            } else {
                scoredChunks.take(1)
            }

            val noteEvidence = mutableListOf<KnowledgeEvidence>()
            for ((idx, pair) in topChunks) {
                val (chunkText, score) = pair
                val cleanExcerpt = if (chunkText.length > 500) chunkText.take(500) + "…" else chunkText
                val sectionTitle = if (draft.intent.isNotBlank()) "${draft.intent.lowercase().replaceFirstChar { it.uppercase() }} Draft" else "Personal Note"

                noteEvidence.add(
                    KnowledgeEvidence(
                        evidenceId = "note_${draft.id}_$idx",
                        sourceId = draft.id,
                        sourceTitle = draft.title.ifBlank { "Personal Note" },
                        sourceType = KnowledgeSourceType.NOTE,
                        section = sectionTitle,
                        text = "### ${draft.title.ifBlank { "Personal Note" }}\n$cleanExcerpt",
                        relevanceScore = score.coerceAtLeast(0.6f)
                    )
                )
            }

            if (noteEvidence.isNotEmpty()) {
                evidenceBySource[draft.id] = noteEvidence
            }
        }

        // 4. Retrieve from Saved Conversations / Chat History
        val sessions = sourceIds.mapNotNull { chatDao.getSession(it) }
        for (session in sessions) {
            val messages = try {
                chatDao.getMessages(session.id)
            } catch (e: Exception) {
                emptyList()
            }
            if (messages.isEmpty()) continue

            // Group messages into dialogue exchanges (User + Crux)
            val exchanges = mutableListOf<String>()
            var currentExchange = StringBuilder()

            for (msg in messages) {
                val speaker = if (msg.isUser) "User" else "Crux"
                val cleanText = msg.text.trim()
                if (cleanText.isNotBlank()) {
                    if (msg.isUser && currentExchange.isNotEmpty()) {
                        exchanges.add(currentExchange.toString().trim())
                        currentExchange = StringBuilder()
                    }
                    currentExchange.append("$speaker: $cleanText\n\n")
                }
            }
            if (currentExchange.isNotEmpty()) {
                exchanges.add(currentExchange.toString().trim())
            }

            val scoredExchanges = exchanges.mapIndexed { idx, exchangeText ->
                val score = RetrievalOptimizer.scoreChunk(exchangeText, cleanTerms)
                idx to (exchangeText to score)
            }.sortedByDescending { it.second.second }

            val topExchanges = if (scoredExchanges.any { it.second.second > 0f }) {
                scoredExchanges.filter { it.second.second > 0f }.take(maxPerSource)
            } else {
                scoredExchanges.take(1)
            }

            val chatEvidence = mutableListOf<KnowledgeEvidence>()
            for ((idx, pair) in topExchanges) {
                val (exchangeText, score) = pair
                val cleanExcerpt = if (exchangeText.length > 500) exchangeText.take(500) + "…" else exchangeText

                chatEvidence.add(
                    KnowledgeEvidence(
                        evidenceId = "chat_${session.id}_$idx",
                        sourceId = session.id,
                        sourceTitle = session.title.ifBlank { "Conversation" },
                        sourceType = KnowledgeSourceType.CONVERSATION,
                        section = "Chat Turn ${idx + 1}",
                        text = "### ${session.title.ifBlank { "Conversation" }}\n$cleanExcerpt",
                        relevanceScore = score.coerceAtLeast(0.6f)
                    )
                )
            }

            if (chatEvidence.isNotEmpty()) {
                evidenceBySource[session.id] = chatEvidence
            }
        }

        val elapsed = System.currentTimeMillis() - startTime
        PerformanceTracker.recordRetrievalLatency(elapsed)

        // Fair-share interleave across disparate sources to preserve diversity within context budget
        val interleaved = RetrievalOptimizer.fairShareInterleave(evidenceBySource, maxTotalChunks)
        // Suppress near-duplicates across overlapping chunks or duplicate references
        val deduplicated = RetrievalOptimizer.suppressDuplicates(interleaved)
        // Strictly cap evidence to 1,200 tokens (Phase 3 PRD KNOW-004) with semantic boundary preservation
        ContextWindowOptimizer.packCrossSourceEvidence(deduplicated, ContextWindowOptimizer.CROSS_SOURCE_EVIDENCE_BUDGET_TOKENS)
    }

    private fun sanitizeQuery(raw: String): List<String> {
        return raw.lowercase()
            .replace(Regex("[^a-zA-Z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 2 && it !in STOP_WORDS }
    }

    companion object {
        private val STOP_WORDS = setOf(
            "the", "and", "is", "in", "it", "of", "to", "a", "an", "for", "with",
            "on", "at", "from", "by", "about", "what", "how", "when", "where", "who", "which"
        )
    }
}
