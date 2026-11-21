package com.openfield.app

import com.openfield.app.feature.ai.mode.DiagnosticAssessment
import com.openfield.app.feature.ai.mode.DiagnosticOption
import com.openfield.app.feature.ai.mode.PromptBuilder
import com.openfield.app.feature.ai.mode.StructuredOutputParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualConversationAndDiagnosticInspectionTest {

    @Test
    fun buildStepPhotoInspectionPrompt_formatsOptionsAndCheck() {
        val assessment = DiagnosticAssessment(
            category = "Electronics",
            question = "Is the electrolytic capacitor on the primary board bulging or leaking?",
            explanation = "Failed capacitors often vent electrolyte or have a domed aluminum top.",
            options = listOf(
                DiagnosticOption("A", "Top vent is domed / bulging upward"),
                DiagnosticOption("B", "Brown crust or leakage around the base"),
                DiagnosticOption("C", "Capacitor looks completely flat and clean")
            )
        )

        val prompt = PromptBuilder.buildStepPhotoInspectionPrompt(assessment)

        assertTrue(prompt.contains("Is the electrolytic capacitor on the primary board bulging or leaking?"))
        assertTrue(prompt.contains("Context: Failed capacitors often vent electrolyte"))
        assertTrue(prompt.contains("Option A: Top vent is domed / bulging upward"))
        assertTrue(prompt.contains("Option B: Brown crust or leakage around the base"))
        assertTrue(prompt.contains("Option C: Capacitor looks completely flat and clean"))
        assertTrue(prompt.contains("RECOMMENDED_OPTION:"))
        assertTrue(prompt.contains("OBSERVATION:"))
    }

    @Test
    fun parseStepImageInspection_withDirectTagFormat() {
        val rawOutput = """
            RECOMMENDED_OPTION: B
            OBSERVATION: There is dark amber electrolyte crust visible around the base pins of the main 450V capacitor.
            CAUTION: Discharge the capacitor before touching leads.
        """.trimIndent()

        val inspection = StructuredOutputParser.parseStepImageInspection(rawOutput, listOf("A", "B", "C"))

        assertEquals("B", inspection.recommendedOptionId)
        assertEquals("There is dark amber electrolyte crust visible around the base pins of the main 450V capacitor.", inspection.observation)
        assertEquals("Discharge the capacitor before touching leads.", inspection.caution)
    }

    @Test
    fun parseStepImageInspection_withProseFallback() {
        val rawOutput = """
            Looking at the relay circuit board, there are severe burn marks visible on the copper traces.
            Therefore, I recommend Option A as the most accurate observation.
        """.trimIndent()

        val inspection = StructuredOutputParser.parseStepImageInspection(rawOutput, listOf("A", "B", "C"))

        assertEquals("A", inspection.recommendedOptionId)
        assertTrue(inspection.observation.contains("burn marks visible"))
        assertNull(inspection.caution)
    }

    @Test
    fun parseStepImageInspection_handlesNoneCaution() {
        val rawOutput = """
            RECOMMENDED_OPTION: C
            OBSERVATION: Component looks clean with no visible thermal damage or cracks.
            CAUTION: None
        """.trimIndent()

        val inspection = StructuredOutputParser.parseStepImageInspection(rawOutput, listOf("A", "B", "C"))

        assertEquals("C", inspection.recommendedOptionId)
        assertNull(inspection.caution)
    }

    @Test
    fun multiTurnVisualDialogue_accumulatesHistoryCorrectly() {
        val turn1Q = "What kind of valve is this?"
        val turn1A = "This is a brass quarter-turn ball valve used for water shut-off."
        val turn2Q = "Is it currently open or closed?"
        val turn2A = "The handle is perpendicular to the pipe, which indicates it is in the closed position."

        val history = listOf(
            true to turn1Q,
            false to turn1A,
            true to turn2Q,
            false to turn2A
        )

        val prompt = PromptBuilder.buildImageFollowUpPrompt(
            userQuestion = "How do I turn it on?",
            priorSummary = "Subject: Plumbing Ball Valve",
            conversationHistory = history
        )

        assertTrue(prompt.contains("Subject: Plumbing Ball Valve"))
        assertTrue(prompt.contains("User: $turn1Q"))
        assertTrue(prompt.contains("Assistant: $turn1A"))
        assertTrue(prompt.contains("User: $turn2Q"))
        assertTrue(prompt.contains("Assistant: $turn2A"))
        assertTrue(prompt.contains("How do I turn it on?"))
        assertTrue(prompt.contains("Maintain persistent visual grounding"))
    }
}
