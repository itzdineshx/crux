package com.openfield.app.feature.ai.mode

import com.openfield.app.data.local.entity.ChatMessageEntity
import com.openfield.app.feature.ai.context.ContextWindowOptimizer
import com.openfield.app.feature.ai.engine.AiGenerationConfig

/**
 * Pure-Kotlin router for inline Home/Chat modes.
 * Keeps every Chat mode conversational, history-aware, and faithful to the user's prompt
 * and preferences without leaking structured-screen JSON system prompts into plain chat.
 */
object ChatModeRouter {

    private val STICKY_MODES = setOf("SOLVE", "TROUBLESHOOT", "EXPLAIN", "LEARN", "WRITE", "DOCUMENT")

    private val KNOWN_LANGUAGES = listOf(
        "Hindi", "Tamil", "Telugu", "Kannada", "Malayalam", "Bengali", "Marathi", "Gujarati", "Punjabi", "Urdu",
        "Spanish", "French", "German", "Italian", "Portuguese", "Dutch", "Russian", "Polish", "Turkish", "Greek",
        "Arabic", "Hebrew", "Persian", "Chinese", "Mandarin", "Japanese", "Korean", "Vietnamese", "Thai",
        "Indonesian", "Malay", "Swahili", "English"
    )

    private val TARGET_LANG_REGEX = Regex(
        pattern = "(?i)\\b(?:to|into|in)\\s+(${KNOWN_LANGUAGES.joinToString("|")})\\b"
    )

    private val FOLLOW_UP_PHRASES = listOf(
        "more simply", "simpler", "another example", "give an example", "more detail",
        "elaborate", "clarify", "explain that", "explain this", "what about",
        "how about", "why does that", "why is that", "can you summarize", "in short",
        "next step", "continue", "go deeper", "step by step", "quiz me", "practice"
    )

    fun isStickyMode(mode: String?): Boolean {
        val normalized = mode?.trim()?.uppercase() ?: return false
        return normalized in STICKY_MODES
    }

    fun extractTargetLanguageFromPrompt(prompt: String): String? {
        val match = TARGET_LANG_REGEX.find(prompt) ?: return null
        val matched = match.groupValues[1].lowercase()
        return KNOWN_LANGUAGES.firstOrNull { it.equals(matched, ignoreCase = true) }
    }

    fun resolveTranslationLanguage(prompt: String, settingsLanguage: String?): String {
        extractTargetLanguageFromPrompt(prompt)?.let { return it }
        if (!settingsLanguage.isNullOrBlank() && !settingsLanguage.equals("English", ignoreCase = true)) {
            return settingsLanguage.trim()
        }
        return "Spanish"
    }

    fun isLessonFollowUp(prompt: String, hasPriorHistory: Boolean): Boolean {
        if (!hasPriorHistory) return false
        val lower = prompt.trim().lowercase().trimEnd('?', '.', '!')
        if (lower in setOf("why", "how", "how so", "why not", "more", "examples")) {
            return true
        }
        return FOLLOW_UP_PHRASES.any { lower.contains(it) }
    }

    /**
     * Resolves a safe conversational [AiGenerationConfig] for inline Chat modes.
     * Critically, SOLVE in Chat must NOT inherit the JSON-only system prompt used by ProblemSolverScreen.
     */
    fun buildChatModeConfig(
        mode: String?,
        responseLength: String?,
        level: LearningLevel,
        baseConfig: AiGenerationConfig
    ): AiGenerationConfig {
        val normalized = mode?.trim()?.uppercase()
        val systemPrompt = when (normalized) {
            "SOLVE", "TROUBLESHOOT" ->
                "You are CRUX, a helpful offline diagnostic assistant in chat. " +
                    "Respond naturally in plain Markdown (never raw JSON). " +
                    "Give safe, clear, step-by-step checks ordered from easiest to most involved, " +
                    "highlight any safety precautions, and ask one focused clarifying question at the end if needed."
            "EXPLAIN", "LEARN" ->
                "You are CRUX, a friendly and clear offline tutor in chat. " +
                    "Teach using short paragraphs, everyday analogies, and concrete examples. " +
                    "Build naturally on earlier messages in this conversation."
            "WRITE" ->
                "You are CRUX, a skilled offline writing assistant in chat. " +
                    "Produce polished, ready-to-use text matching the user's request, tone, and length. " +
                    "Avoid unnecessary filler before or after the draft."
            "SUMMARIZE" ->
                "You are CRUX, a concise offline summarization assistant. " +
                    "Capture the essential facts, caveats, and key takeaways in clear bullet points without inventing details."
            "TRANSLATE" ->
                "You are CRUX, an accurate offline translator. " +
                    "Preserve meaning, names, numbers, units, and formatting. " +
                    "Output the translation clearly without unnecessary preamble."
            "IMAGE" ->
                "You are CRUX, an offline visual analysis assistant. " +
                    "If no photo is attached, clearly state that you cannot see an image yet, invite the user to attach one, " +
                    "and still provide the best text-based guidance you can."
            else -> baseConfig.systemPrompt
        }

        val temperature = when (normalized) {
            "TRANSLATE", "SUMMARIZE" -> 0.25
            "SOLVE", "TROUBLESHOOT" -> 0.35
            "EXPLAIN", "LEARN" -> 0.45
            "WRITE" -> 0.65
            else -> baseConfig.temperature
        }

        val maxTokens = when {
            responseLength?.contains("concise", ignoreCase = true) == true -> 450
            level == LearningLevel.ADVANCED || responseLength?.contains("detail", ignoreCase = true) == true -> 2048
            level == LearningLevel.INTERMEDIATE -> 1200
            else -> baseConfig.maxTokens
        }

        return baseConfig.copy(
            temperature = temperature,
            maxTokens = maxTokens,
            systemPrompt = systemPrompt
        )
    }

    /**
     * Formats recent conversation turns plus user preferences and the current prompt
     * for inline Chat modes so none of them drop context or user settings.
     */
    fun buildModePrompt(
        mode: String?,
        userPrompt: String,
        history: List<ChatMessageEntity>,
        language: String? = null,
        responseLength: String? = null,
        explanationLevel: String? = null,
        measurementUnits: String? = null,
        customMemory: String? = null
    ): String {
        val directives = mutableListOf<String>()
        val normalized = mode?.trim()?.uppercase()

        if (normalized == "TRANSLATE") {
            val targetLang = resolveTranslationLanguage(userPrompt, language)
            directives.add("Translate faithfully into $targetLang.")
        } else if (!language.isNullOrBlank() && !language.equals("English", ignoreCase = true)) {
            directives.add("Respond in $language.")
        }

        when {
            responseLength?.contains("concise", ignoreCase = true) == true ->
                directives.add("Keep the answer concise and direct.")
            responseLength?.contains("detail", ignoreCase = true) == true ->
                directives.add("Provide a thorough, detailed answer.")
        }

        when {
            explanationLevel?.contains("begin", ignoreCase = true) == true ->
                directives.add("Use simple beginner-friendly language.")
            explanationLevel?.contains("adv", ignoreCase = true) == true ->
                directives.add("Use advanced technical rigor.")
        }

        when {
            measurementUnits?.contains("metric", ignoreCase = true) == true ->
                directives.add("Use Metric units.")
            measurementUnits?.contains("imperial", ignoreCase = true) == true ->
                directives.add("Use Imperial units.")
        }

        if (!customMemory.isNullOrBlank()) {
            directives.add("User Context: ${PromptBuilder.sanitizeMemoryInput(customMemory)}")
        }

        if (normalized == "IMAGE") {
            directives.add("Note: No image file is attached to this message. Mention briefly that attaching a photo enables visual inspection, then answer the text query helpfully.")
        }

        val historyBlock = if (history.isNotEmpty()) {
            val compacted = ContextWindowOptimizer.compactConversationHistory(
                history.map { it.isUser to it.text },
                maxHistoryTokens = 1400
            )
            if (compacted.isNotEmpty()) {
                buildString {
                    appendLine("[Conversation History]:")
                    compacted.forEach { (isUser, text) ->
                        val role = if (isUser) "User" else "Assistant"
                        appendLine("$role: ${text.trim()}")
                    }
                    appendLine()
                }
            } else ""
        } else ""

        val instructionBlock = if (directives.isNotEmpty()) {
            "[Instructions: ${directives.joinToString(" ")}]\n\n"
        } else ""

        return "${instructionBlock}${historyBlock}${userPrompt.trim()}"
    }
}
