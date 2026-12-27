package com.openfield.app

import com.openfield.app.data.local.entity.ChatMessageEntity
import com.openfield.app.feature.ai.context.ConversationContextPipeline
import com.openfield.app.feature.ai.context.UserIntent
import com.openfield.app.feature.ai.engine.AiGenerationConfig
import com.openfield.app.feature.ai.mode.ChatModeRouter
import com.openfield.app.feature.ai.mode.LearningLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatModeRouterTest {

    @Test
    fun buildChatModeConfig_solveModeDoesNotEmitJsonOnlyPrompt() {
        val base = AiGenerationConfig(systemPrompt = "base")
        val cfg = ChatModeRouter.buildChatModeConfig("SOLVE", "standard", LearningLevel.BEGINNER, base)
        assertFalse("Chat SOLVE mode must never instruct raw JSON output", cfg.systemPrompt.orEmpty().contains("single valid JSON object", ignoreCase = true))
        assertTrue(cfg.systemPrompt.orEmpty().contains("never raw JSON", ignoreCase = true))
    }

    @Test
    fun resolveTranslationLanguage_prefersPromptOverDefaultSettings() {
        assertEquals("Hindi", ChatModeRouter.resolveTranslationLanguage("Translate 'good morning' to Hindi", "English"))
        assertEquals("French", ChatModeRouter.resolveTranslationLanguage("Put this in French please", "Spanish"))
        assertEquals("Tamil", ChatModeRouter.resolveTranslationLanguage("Translate this", "Tamil"))
        assertEquals("Spanish", ChatModeRouter.resolveTranslationLanguage("Translate this", "English"))
    }

    @Test
    fun isLessonFollowUp_distinguishesFreshTopicFromFollowUp() {
        assertFalse(ChatModeRouter.isLessonFollowUp("How does a battery work?", hasPriorHistory = false))
        assertFalse(ChatModeRouter.isLessonFollowUp("How does a CPU work?", hasPriorHistory = true))
        assertTrue(ChatModeRouter.isLessonFollowUp("Explain it more simply please", hasPriorHistory = true))
        assertTrue(ChatModeRouter.isLessonFollowUp("Give me another example", hasPriorHistory = true))
    }

    @Test
    fun isStickyMode_keepsMultiTurnModesAndClearsOneShotModes() {
        assertTrue(ChatModeRouter.isStickyMode("SOLVE"))
        assertTrue(ChatModeRouter.isStickyMode("EXPLAIN"))
        assertTrue(ChatModeRouter.isStickyMode("WRITE"))
        assertTrue(ChatModeRouter.isStickyMode("DOCUMENT"))
        assertFalse(ChatModeRouter.isStickyMode("TRANSLATE"))
        assertFalse(ChatModeRouter.isStickyMode("SUMMARIZE"))
        assertFalse(ChatModeRouter.isStickyMode("IMAGE"))
    }

    @Test
    fun buildModePrompt_includesHistoryMemoryAndPreferences() {
        val history = listOf(
            ChatMessageEntity(id = "1", sessionId = "s1", isUser = true, text = "Draft a sick leave note", timestamp = 1L, isComplete = true),
            ChatMessageEntity(id = "2", sessionId = "s1", isUser = false, text = "Dear Manager, ...", timestamp = 2L, isComplete = true)
        )
        val prompt = ChatModeRouter.buildModePrompt(
            mode = "WRITE",
            userPrompt = "Make it shorter",
            history = history,
            language = "English",
            responseLength = "Concise",
            customMemory = "User is a software engineer"
        )
        assertTrue(prompt.contains("concise", ignoreCase = true))
        assertTrue(prompt.contains("software engineer"))
        assertTrue(prompt.contains("Conversation History"))
        assertTrue(prompt.contains("Dear Manager"))
        assertTrue(prompt.contains("Make it shorter"))
    }

    @Test
    fun conversationContextPipeline_simpleScriptNotMisclassifiedAsSimplifiedExplanation() {
        val resolved = ConversationContextPipeline.resolveIntent(
            userPrompt = "Write a simple Python script to sort numbers",
            mode = null,
            history = emptyList()
        )
        assertFalse(
            "Simple Python script should not be misclassified as SIMPLIFIED_EXPLANATION",
            resolved.intent == UserIntent.SIMPLIFIED_EXPLANATION
        )
    }
}
