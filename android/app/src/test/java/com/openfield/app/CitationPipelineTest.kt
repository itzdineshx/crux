package com.openfield.app

import com.openfield.app.core.model.KnowledgeEvidence
import com.openfield.app.core.model.KnowledgeSourceType
import com.openfield.app.feature.document.rag.Citation
import com.openfield.app.feature.document.rag.CitationValidationResult
import com.openfield.app.feature.document.rag.CitationValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CitationPipelineTest {

    @Test
    fun testJsonSerializationRoundTrip() {
        val citations = listOf(
            Citation(
                rawText = "[Source: User Manual, Page 3]",
                sourceTitle = "User Manual",
                pageNumber = 3,
                isValid = true,
                reason = null
            ),
            Citation(
                rawText = "[Source: Secret Doc, Page 99]",
                sourceTitle = "Secret Doc",
                pageNumber = 99,
                isValid = false,
                reason = "Unknown source: 'Secret Doc'"
            )
        )
        val original = CitationValidationResult(
            citations = citations,
            validCount = 1,
            invalidCount = 1,
            hasHallucinations = true
        )

        val jsonStr = original.toJson()
        val parsed = CitationValidationResult.fromJson(jsonStr)

        assertEquals(original.validCount, parsed.validCount)
        assertEquals(original.invalidCount, parsed.invalidCount)
        assertEquals(original.hasHallucinations, parsed.hasHallucinations)
        assertEquals(2, parsed.citations.size)

        assertEquals("User Manual", parsed.citations[0].sourceTitle)
        assertEquals(3, parsed.citations[0].pageNumber)
        assertTrue(parsed.citations[0].isValid)
        assertNull(parsed.citations[0].reason)

        assertEquals("Secret Doc", parsed.citations[1].sourceTitle)
        assertEquals(99, parsed.citations[1].pageNumber)
        assertFalse(parsed.citations[1].isValid)
        assertEquals("Unknown source: 'Secret Doc'", parsed.citations[1].reason)
    }

    @Test
    fun testEncodeAndDecodeFromSourcePage() {
        val original = CitationValidationResult(
            citations = listOf(
                Citation("[Source: Guide (Page 5)]", "Guide", 5, true)
            ),
            validCount = 1,
            invalidCount = 0,
            hasHallucinations = false
        )

        val displayLabel = "Guide • p. 5"
        val encoded = original.encodeToSourcePage(displayLabel)

        assertTrue(encoded.startsWith("Guide • p. 5|CV:"))

        val (decodedLabel, decodedResult) = CitationValidationResult.decodeFromSourcePage(encoded)
        assertEquals("Guide • p. 5", decodedLabel)
        assertNotNull(decodedResult)
        assertEquals(1, decodedResult!!.validCount)
        assertEquals(0, decodedResult.invalidCount)
        assertFalse(decodedResult.hasHallucinations)
        assertEquals(1, decodedResult.citations.size)
        assertEquals("Guide", decodedResult.citations[0].sourceTitle)
    }

    @Test
    fun testLegacySourcePageDecodingBackwardCompatibility() {
        val legacy = "Page 12, 14"
        val (decodedLabel, decodedResult) = CitationValidationResult.decodeFromSourcePage(legacy)

        assertEquals("Page 12, 14", decodedLabel)
        assertNull(decodedResult)

        val (nullLabel, nullResult) = CitationValidationResult.decodeFromSourcePage(null)
        assertNull(nullLabel)
        assertNull(nullResult)
    }

    @Test
    fun testCitationValidationWithGroundTruthEvidence() {
        val evidence = listOf(
            KnowledgeEvidence(
                evidenceId = "e1",
                sourceId = "doc-1",
                sourceTitle = "Battery Maintenance Manual",
                sourceType = KnowledgeSourceType.DOCUMENT,
                pageNumber = 4,
                text = "Keep the operating temperature below 45 degrees Celsius."
            ),
            KnowledgeEvidence(
                evidenceId = "e2",
                sourceId = "doc-1",
                sourceTitle = "Battery Maintenance Manual",
                sourceType = KnowledgeSourceType.DOCUMENT,
                pageNumber = 7,
                text = "Charge voltage should not exceed 14.4 volts."
            ),
            KnowledgeEvidence(
                evidenceId = "e3",
                sourceId = "pack-1",
                sourceTitle = "Solar Inverter FAQ",
                sourceType = KnowledgeSourceType.KNOWLEDGE_PACK,
                pageNumber = 1,
                text = "Inverter error code E02 indicates overvoltage."
            )
        )

        // Model response containing:
        // 1. Valid citation: [Source: Battery Maintenance Manual, Page 4]
        // 2. Valid citation: [Source: Solar Inverter FAQ]
        // 3. Hallucinated page: [Source: Battery Maintenance Manual, Page 99]
        // 4. Hallucinated source: [Source: Nuclear Power Guide, Page 1]
        val responseText = """
            According to [Source: Battery Maintenance Manual, Page 4], maximum temperature is 45C.
            Overvoltage triggers code E02 [Source: Solar Inverter FAQ].
            Do not discharge past safety thresholds [Source: Battery Maintenance Manual, Page 99].
            Finally, consult [Source: Nuclear Power Guide, Page 1] for reactor guidelines.
        """.trimIndent()

        val result = CitationValidator.validate(responseText, evidence)

        assertEquals(4, result.citations.size)
        assertEquals(2, result.validCount)
        assertEquals(2, result.invalidCount)
        assertTrue(result.hasHallucinations)

        // Citation 1
        assertTrue(result.citations[0].isValid)
        assertEquals("Battery Maintenance Manual", result.citations[0].sourceTitle)
        assertEquals(4, result.citations[0].pageNumber)

        // Citation 2
        assertTrue(result.citations[1].isValid)
        assertEquals("Solar Inverter FAQ", result.citations[1].sourceTitle)

        // Citation 3: Page 99 not in pages {4, 7}
        assertFalse(result.citations[2].isValid)
        assertTrue(result.citations[2].reason!!.contains("Page 99 was not in retrieved evidence"))

        // Citation 4: Unknown source
        assertFalse(result.citations[3].isValid)
        assertTrue(result.citations[3].reason!!.contains("Unknown source"))
    }

    @Test
    fun testPageOnlyCitations() {
        val evidence = listOf(
            KnowledgeEvidence(
                evidenceId = "e4",
                sourceId = "doc-1",
                sourceTitle = "Overview",
                sourceType = KnowledgeSourceType.DOCUMENT,
                pageNumber = 2,
                text = "Some text on page 2"
            )
        )

        val responseWithValidPage = "Check the specs on (Page 2)."
        val res1 = CitationValidator.validate(responseWithValidPage, evidence)
        assertEquals(1, res1.validCount)
        assertEquals(0, res1.invalidCount)

        val responseWithBracketPage = "Check the specs on [Page 2]."
        val res2 = CitationValidator.validate(responseWithBracketPage, evidence)
        assertEquals(1, res2.validCount)
        assertEquals(0, res2.invalidCount)

        val responseWithInvalidPage = "Check the specs on (Page 15)."
        val res3 = CitationValidator.validate(responseWithInvalidPage, evidence)
        assertEquals(0, res3.validCount)
        assertEquals(1, res3.invalidCount)
        assertTrue(res3.hasHallucinations)
    }
}
