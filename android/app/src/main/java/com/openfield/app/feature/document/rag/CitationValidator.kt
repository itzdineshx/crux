package com.openfield.app.feature.document.rag

import com.openfield.app.core.model.KnowledgeEvidence
import org.json.JSONArray
import org.json.JSONObject

data class Citation(
    val rawText: String,
    val sourceTitle: String?,
    val pageNumber: Int?,
    val isValid: Boolean,
    val reason: String? = null,
    val evidenceId: String? = null
)

data class CitationValidationResult(
    val citations: List<Citation>,
    val validCount: Int,
    val invalidCount: Int,
    val hasHallucinations: Boolean
) {
    fun toJson(): String {
        val root = JSONObject()
        root.put("validCount", validCount)
        root.put("invalidCount", invalidCount)
        root.put("hasHallucinations", hasHallucinations)
        val arr = JSONArray()
        for (c in citations) {
            val item = JSONObject()
            item.put("raw", c.rawText)
            c.sourceTitle?.let { item.put("title", it) }
            c.pageNumber?.let { item.put("page", it) }
            item.put("valid", c.isValid)
            c.reason?.let { item.put("reason", it) }
            c.evidenceId?.let { item.put("evidenceId", it) }
            arr.put(item)
        }
        root.put("citations", arr)
        return root.toString()
    }

    fun encodeToSourcePage(displayLabel: String): String {
        return "$displayLabel$SOURCE_PAGE_DELIMITER${toJson()}"
    }

    companion object {
        const val SOURCE_PAGE_DELIMITER = "|CV:"

        fun fromJson(jsonStr: String): CitationValidationResult {
            val root = JSONObject(jsonStr)
            val validCount = root.optInt("validCount", 0)
            val invalidCount = root.optInt("invalidCount", 0)
            val hasHallucinations = root.optBoolean("hasHallucinations", false)
            val arr = root.optJSONArray("citations") ?: JSONArray()
            val list = mutableListOf<Citation>()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val raw = item.getString("raw")
                val title = if (item.has("title") && !item.isNull("title")) item.getString("title") else null
                val page = if (item.has("page") && !item.isNull("page")) item.getInt("page") else null
                val valid = item.getBoolean("valid")
                val reason = if (item.has("reason") && !item.isNull("reason")) item.getString("reason") else null
                list.add(Citation(raw, title, page, valid, reason, item.optString("evidenceId").ifBlank { null }))
            }
            return CitationValidationResult(list, validCount, invalidCount, hasHallucinations)
        }

        fun decodeFromSourcePage(raw: String?): Pair<String?, CitationValidationResult?> {
            if (raw == null) return Pair(null, null)
            return if (raw.contains(SOURCE_PAGE_DELIMITER)) {
                val idx = raw.indexOf(SOURCE_PAGE_DELIMITER)
                val display = raw.substring(0, idx).trim().ifBlank { null }
                val json = raw.substring(idx + SOURCE_PAGE_DELIMITER.length)
                val validation = try { fromJson(json) } catch (e: Exception) { null }
                Pair(display, validation)
            } else {
                Pair(raw, null)
            }
        }
    }
}

/**
 * Validates post-generation citations against actual evidence passages to prevent fabricated claims.
 */
object CitationValidator {

    private val evidenceMarker = Regex("""\[E([0-9]+)]""")

    /** Resolve prompt-local evidence numbers to the exact passages provided to the model. */
    fun validateEvidenceMarkers(
        responseText: String,
        evidence: List<KnowledgeEvidence>
    ): CitationValidationResult {
        val citations = evidenceMarker.findAll(responseText).map { match ->
            val number = match.groupValues[1].toIntOrNull()
            val passage = number?.takeIf { it in 1..evidence.size }?.let { evidence[it - 1] }
            Citation(
                match.value,
                passage?.sourceTitle,
                passage?.pageNumber,
                passage != null,
                if (passage == null) "Reference was not in the retrieved evidence" else null,
                passage?.evidenceId
            )
        }.toList()
        val valid = citations.count { it.isValid }
        val invalid = citations.size - valid
        return CitationValidationResult(citations, valid, invalid, invalid > 0 || citations.isEmpty())
    }


    private val CITATION_REGEX = Regex("\\[(?:Source:\\s*)?([^\\]\\,]+?)(?:,\\s*Page\\s*(\\d+)|\\s*\\(Page\\s*(\\d+)\\))?\\]|\\(Page\\s*(\\d+)\\)", RegexOption.IGNORE_CASE)

    fun validate(
        responseText: String,
        evidenceList: List<KnowledgeEvidence>
    ): CitationValidationResult {
        val citations = mutableListOf<Citation>()
        val matches = CITATION_REGEX.findAll(responseText)

        val knownSources = evidenceList.map { it.sourceTitle.lowercase() }.toSet()
        val knownPagesBySource = evidenceList.groupBy { it.sourceTitle.lowercase() }
            .mapValues { (_, list) -> list.mapNotNull { it.pageNumber }.toSet() }
        val allKnownPages = evidenceList.mapNotNull { it.pageNumber }.toSet()

        for (match in matches) {
            val raw = match.value
            var sourceName = match.groups[1]?.value?.trim()
            val pageStr = match.groups[2]?.value ?: match.groups[3]?.value ?: match.groups[4]?.value
            var pageNum = pageStr?.toIntOrNull()

            if (sourceName != null && pageNum == null) {
                val lower = sourceName.lowercase()
                if (lower.startsWith("page ") || lower.startsWith("p. ") || lower.startsWith("p ")) {
                    val candidateNum = lower.substringAfter(" ").trim().toIntOrNull()
                    if (candidateNum != null) {
                        pageNum = candidateNum
                        sourceName = null
                    }
                }
            }

            if (sourceName != null && pageNum != null) {
                // Source and page both specified
                val sourceMatch = knownSources.any { it.contains(sourceName.lowercase()) || sourceName.lowercase().contains(it) }
                if (!sourceMatch) {
                    citations.add(Citation(raw, sourceName, pageNum, false, "Unknown source: '$sourceName'"))
                } else {
                    val matchingSourceKey = knownSources.firstOrNull { it.contains(sourceName.lowercase()) || sourceName.lowercase().contains(it) }
                    val validPages = knownPagesBySource[matchingSourceKey] ?: emptySet()
                    if (validPages.isNotEmpty() && pageNum !in validPages) {
                        citations.add(Citation(raw, sourceName, pageNum, false, "Page $pageNum was not in retrieved evidence for '$sourceName'"))
                    } else {
                        citations.add(Citation(raw, sourceName, pageNum, true))
                    }
                }
            } else if (sourceName != null) {
                // Only source specified
                val sourceMatch = knownSources.any { it.contains(sourceName.lowercase()) || sourceName.lowercase().contains(it) }
                if (sourceMatch) {
                    citations.add(Citation(raw, sourceName, null, true))
                } else {
                    citations.add(Citation(raw, sourceName, null, false, "Unknown source: '$sourceName'"))
                }
            } else if (pageNum != null) {
                // Only page specified e.g. (Page 1)
                if (pageNum in allKnownPages) {
                    citations.add(Citation(raw, null, pageNum, true))
                } else {
                    citations.add(Citation(raw, null, pageNum, false, "Page $pageNum was not in retrieved evidence"))
                }
            }
        }

        val validCount = citations.count { it.isValid }
        val invalidCount = citations.count { !it.isValid }

        return CitationValidationResult(
            citations = citations,
            validCount = validCount,
            invalidCount = invalidCount,
            hasHallucinations = invalidCount > 0
        )
    }
}
