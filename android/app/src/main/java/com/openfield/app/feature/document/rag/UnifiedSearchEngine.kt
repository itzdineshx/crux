package com.openfield.app.feature.document.rag

import com.openfield.app.core.model.KnowledgeSourceType
import com.openfield.app.core.model.UnifiedSearchResult
import com.openfield.app.core.util.PerformanceTracker
import com.openfield.app.data.local.dao.ChatDao
import com.openfield.app.data.local.dao.DocumentDao
import com.openfield.app.data.local.dao.KnowledgePackDao
import com.openfield.app.data.local.dao.ModeSessionDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Executes sub-80ms lexical search across documents, chats, drafts, and knowledge packs without LLM invocation.
 */
class UnifiedSearchEngine(
    private val documentDao: DocumentDao,
    private val chatDao: ChatDao,
    private val modeSessionDao: ModeSessionDao,
    private val knowledgePackDao: KnowledgePackDao
) {

    suspend fun search(
        query: String,
        scopeSourceIds: List<String>? = null,
        filterType: KnowledgeSourceType? = null,
        limit: Int = 15
    ): List<UnifiedSearchResult> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val terms = sanitizeQuery(query)
        if (terms.isEmpty()) return@withContext emptyList()
        val expandedTerms = RetrievalOptimizer.expandQueryTerms(terms)

        val results = coroutineScope {
            val docDeferred = if (filterType == null || filterType == KnowledgeSourceType.DOCUMENT) {
                async { searchDocuments(expandedTerms, query, scopeSourceIds, limit) }
            } else null

            val chatDeferred = if (filterType == null || filterType == KnowledgeSourceType.CONVERSATION) {
                async { searchChats(query, scopeSourceIds, limit) }
            } else null

            val packDeferred = if (filterType == null || filterType == KnowledgeSourceType.KNOWLEDGE_PACK) {
                async { searchPacks(expandedTerms, query, scopeSourceIds, limit) }
            } else null

            val draftDeferred = if (filterType == null || filterType == KnowledgeSourceType.NOTE) {
                async { searchDrafts(expandedTerms, scopeSourceIds, limit) }
            } else null

            val docResults = docDeferred?.await() ?: emptyList()
            val chatResults = chatDeferred?.await() ?: emptyList()
            val packResults = packDeferred?.await() ?: emptyList()
            val draftResults = draftDeferred?.await() ?: emptyList()

            (docResults + chatResults + packResults + draftResults)
                .sortedByDescending { it.score }
                .take(limit)
        }

        val elapsed = System.currentTimeMillis() - startTime
        PerformanceTracker.recordRetrievalLatency(elapsed)
        results
    }

    private suspend fun searchDocuments(
        terms: List<String>,
        rawQuery: String,
        scopeSourceIds: List<String>?,
        limit: Int
    ): List<UnifiedSearchResult> {
        val ftsQuery = terms.joinToString(" OR ") { "$it*" }
        val chunks = try {
            if (!scopeSourceIds.isNullOrEmpty()) {
                documentDao.searchChunksInDocuments(scopeSourceIds, ftsQuery, limit)
            } else {
                documentDao.searchChunksGlobal(ftsQuery, limit)
            }
        } catch (e: Exception) {
            emptyList()
        }

        if (chunks.isEmpty()) return emptyList()

        // Fetch document names
        val docIds = chunks.map { it.documentId }.distinct()
        val docMap = mutableMapOf<String, String>()
        for (id in docIds) {
            documentDao.getDocument(id)?.let { docMap[id] = it.name }
        }

        return chunks.mapNotNull { chunk ->
            val docName = docMap[chunk.documentId] ?: return@mapNotNull null
            val snippet = generateSnippet(chunk.text, terms)
            val score = calculateScore(chunk.text, terms)
            UnifiedSearchResult(
                sourceId = chunk.documentId,
                sourceType = KnowledgeSourceType.DOCUMENT,
                sourceTitle = docName,
                snippet = snippet,
                pageNumber = chunk.pageNumber,
                score = score
            )
        }
    }

    private suspend fun searchChats(
        query: String,
        scopeSourceIds: List<String>?,
        limit: Int
    ): List<UnifiedSearchResult> {
        val sessions = try {
            chatDao.searchSessionsWithMessages(query)
        } catch (e: Exception) {
            emptyList()
        }

        val filtered = if (!scopeSourceIds.isNullOrEmpty()) {
            sessions.filter { it.id in scopeSourceIds }
        } else sessions

        val terms = sanitizeQuery(query)
        return filtered.take(limit).map { sess ->
            val msgs = try { chatDao.getMessages(sess.id) } catch (e: Exception) { emptyList() }
            val matchingMsg = msgs.firstOrNull { msg ->
                terms.any { msg.text.contains(it, ignoreCase = true) }
            }
            val snippet = if (matchingMsg != null) {
                generateSnippet(matchingMsg.text, terms)
            } else {
                sess.preview.ifBlank { "Saved chat with ${sess.messageCount} messages" }
            }
            UnifiedSearchResult(
                sourceId = sess.id,
                sourceType = KnowledgeSourceType.CONVERSATION,
                sourceTitle = sess.title,
                snippet = snippet,
                score = 0.85f
            )
        }
    }

    private suspend fun searchPacks(
        terms: List<String>,
        rawQuery: String,
        scopeSourceIds: List<String>?,
        limit: Int
    ): List<UnifiedSearchResult> {
        val packs = try {
            knowledgePackDao.getKnowledgePacks().filter { it.isInstalled }
        } catch (e: Exception) {
            emptyList()
        }
        val filtered = if (!scopeSourceIds.isNullOrEmpty()) {
            packs.filter { it.id in scopeSourceIds }
        } else packs

        val matches = mutableListOf<UnifiedSearchResult>()
        val qLower = rawQuery.lowercase()

        for (pack in filtered) {
            // 1. Search inside pack's curated articles (deep body search)
            val articles = try {
                knowledgePackDao.getArticlesForPack(pack.id)
            } catch (e: Exception) {
                emptyList()
            }

            var hasArticleMatch = false
            for (article in articles) {
                val artTitleMatches = terms.any { article.title.lowercase().contains(it) }
                val artContentMatches = terms.any { article.content.lowercase().contains(it) }
                if (artTitleMatches || artContentMatches) {
                    hasArticleMatch = true
                    val snippet = generateSnippet(article.content, terms)
                    val score = calculateScore(article.content, terms) + if (artTitleMatches) 0.35f else 0.1f
                    matches.add(
                        UnifiedSearchResult(
                            sourceId = pack.id,
                            sourceType = KnowledgeSourceType.KNOWLEDGE_PACK,
                            sourceTitle = "${pack.title} • ${article.title}",
                            snippet = snippet,
                            score = score.coerceAtLeast(0.95f)
                        )
                    )
                }
            }

            // 2. Search pack header metadata (fallback or when broad topic matches)
            val titleMatches = terms.any { pack.title.lowercase().contains(it) }
            val descMatches = terms.any { pack.description.lowercase().contains(it) }
            val topicMatches = pack.topicsJson.lowercase().contains(qLower)

            if ((titleMatches || descMatches || topicMatches) && !hasArticleMatch) {
                matches.add(
                    UnifiedSearchResult(
                        sourceId = pack.id,
                        sourceType = KnowledgeSourceType.KNOWLEDGE_PACK,
                        sourceTitle = pack.title,
                        snippet = pack.description,
                        score = if (titleMatches) 1.2f else 0.9f
                    )
                )
            }
        }
        return matches.sortedByDescending { it.score }.take(limit)
    }

    private suspend fun searchDrafts(
        terms: List<String>,
        scopeSourceIds: List<String>?,
        limit: Int
    ): List<UnifiedSearchResult> {
        val drafts = try {
            modeSessionDao.getWritingDraftsList()
        } catch (e: Exception) {
            emptyList()
        }
        val filtered = if (!scopeSourceIds.isNullOrEmpty()) {
            drafts.filter { it.id in scopeSourceIds }
        } else drafts

        val matches = mutableListOf<UnifiedSearchResult>()
        for (draft in filtered) {
            val titleMatches = terms.any { draft.title.lowercase().contains(it) }
            val contentMatches = terms.any { draft.content.lowercase().contains(it) }
            if (titleMatches || contentMatches) {
                matches.add(
                    UnifiedSearchResult(
                        sourceId = draft.id,
                        sourceType = KnowledgeSourceType.NOTE,
                        sourceTitle = draft.title.ifBlank { "Writing Draft" },
                        snippet = generateSnippet(draft.content.ifBlank { draft.intent }, terms),
                        score = if (titleMatches) 1.1f else 0.8f
                    )
                )
            }
        }
        return matches.take(limit)
    }

    fun sanitizeQuery(raw: String): List<String> {
        return raw.lowercase()
            .replace(Regex("[^\\p{L}\\p{M}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 1 && it !in STOP_WORDS }
    }

    fun generateSnippet(text: String, terms: List<String>, maxChars: Int = 120): String {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.length <= maxChars) return clean

        // Find first occurrence of any term
        val lower = clean.lowercase()
        var bestIndex = -1
        for (term in terms) {
            val idx = lower.indexOf(term)
            if (idx != -1 && (bestIndex == -1 || idx < bestIndex)) {
                bestIndex = idx
            }
        }

        if (bestIndex == -1) return clean.take(maxChars) + "…"

        val start = (bestIndex - 30).coerceAtLeast(0)
        val end = (start + maxChars).coerceAtMost(clean.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < clean.length) "…" else ""
        return prefix + clean.substring(start, end).trim() + suffix
    }

    private fun calculateScore(text: String, terms: List<String>): Float {
        val lower = text.lowercase()
        var matchCount = 0
        for (term in terms) {
            if (lower.contains(term)) matchCount++
        }
        return (matchCount.toFloat() / terms.size.toFloat()) + 0.5f
    }

    companion object {
        val STOP_WORDS = setOf(
            "the", "and", "is", "in", "it", "of", "to", "a", "an", "for", "with",
            "on", "at", "from", "by", "about", "what", "how", "when", "where", "who", "which"
        )
    }
}
