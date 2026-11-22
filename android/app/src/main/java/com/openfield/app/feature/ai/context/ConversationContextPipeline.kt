package com.openfield.app.feature.ai.context

import com.openfield.app.data.local.entity.ChatMessageEntity
import com.openfield.app.feature.ai.mode.LearningLevel
import com.openfield.app.feature.ai.mode.PromptBuilder

/**
 * Recognised user intents across CRUX conversation, home mode switch, and learning engine.
 */
enum class UserIntent {
    DIAGNOSTIC_TROUBLESHOOT,
    WORKFLOW_PROCESS,
    SYSTEM_ARCHITECTURE,
    DIAGRAM_SCHEMATIC,
    CODE_ONLY,
    CONCEPT_COMPARISON,
    SIMPLIFIED_EXPLANATION,
    STRUCTURED_LESSON,
    GENERAL_CHAT
}

data class ResolvedIntent(
    val intent: UserIntent,
    val primarySubject: String,
    val isFollowUp: Boolean,
    val followUpTarget: String?,
    val explicitConstraints: List<String> = emptyList()
)

/**
 * Intelligent conversation-aware context pipeline.
 *
 * Resolves user intent, connects follow-up requests to earlier messages in the same chat session,
 * prioritizes explicit user constraints, and builds context-informed prompts for Gemma 4 E2B IT.
 */
object ConversationContextPipeline {

    /**
     * Resolves the user's intent and active subject from the prompt and recent session history.
     */
    fun resolveIntent(
        userPrompt: String,
        mode: String?,
        history: List<ChatMessageEntity>
    ): ResolvedIntent {
        val trimmed = userPrompt.trim()
        val lower = trimmed.lowercase()

        // 1. Detect if this is a follow-up referring to earlier conversation
        val isFollowUp = isFollowUpQuery(lower, history)
        val priorSubject = if (isFollowUp) extractPriorSubject(history) else null

        // 2. Detect explicit output constraints
        val constraints = mutableListOf<String>()
        val isCodeOnly = lower.contains("only code") ||
                lower.contains("code only") ||
                lower.contains("give me only the code") ||
                lower.contains("just the code") ||
                lower.startsWith("code for ")
        if (isCodeOnly) constraints.add("CODE_ONLY")

        val isDiagramOnly = lower.contains("only diagram") ||
                lower.contains("diagram only") ||
                lower.contains("just the diagram")
        if (isDiagramOnly) constraints.add("DIAGRAM_ONLY")

        val isWorkflowOnly = lower.contains("only workflow") ||
                lower.contains("workflow only") ||
                lower.contains("only steps")
        if (isWorkflowOnly) constraints.add("WORKFLOW_ONLY")

        // 3. Classify intent strictly prioritizing explicit instructions
        val intent = when {
            // Explicit code request
            isCodeOnly || (lower.contains("binary search code") || lower.startsWith("write code") || lower.contains("implementation code")) ->
                UserIntent.CODE_ONLY

            // Diagnostic & Troubleshooting
            mode.equals("SOLVE", ignoreCase = true) ||
            mode.equals("TROUBLESHOOT", ignoreCase = true) ||
            lower.contains("diagnose") ||
            lower.contains("how do i fix") ||
            lower.contains("how to fix") ||
            lower.contains("troubleshoot") ||
            lower.contains("drains very quickly") ||
            lower.contains("draining fast") ||
            lower.contains("won't start") ||
            lower.contains("wont start") ||
            lower.contains("clicking sound") ||
            lower.contains("still broken") ||
            lower.contains("next diagnostic step") ||
            lower.contains("fixed / worked") ||
            (lower.contains("battery") && (lower.contains("drain") || lower.contains("issue") || lower.contains("problem"))) ->
                UserIntent.DIAGNOSTIC_TROUBLESHOOT

            // System Architecture
            lower.contains("architecture") ||
            lower.contains("system design") ||
            lower.contains("components of") ||
            lower.contains("layers of") ||
            lower.contains("compiler architecture") ||
            lower.contains("cnn architecture") ||
            lower.contains("add the database layer") ->
                UserIntent.SYSTEM_ARCHITECTURE

            // Workflow / Step-by-step
            isWorkflowOnly ||
            lower.contains("step-by-step") ||
            lower.contains("step by step") ||
            lower.contains("workflow") ||
            lower.contains("execution sequence") ||
            lower.contains("procedure") ||
            lower.contains("convert that workflow") ->
                UserIntent.WORKFLOW_PROCESS

            // Comparison
            lower.contains(" vs ") ||
            lower.contains("versus") ||
            lower.startsWith("compare ") ||
            lower.contains("comparison") ||
            lower.contains("differences between") ->
                UserIntent.CONCEPT_COMPARISON

            // Simplification
            lower.contains("simpler") ||
            lower.contains("more simply") ||
            lower.contains("in simple terms") ||
            lower.contains("like i'm 5") ||
            lower.contains("for beginner") ->
                UserIntent.SIMPLIFIED_EXPLANATION

            // Diagram / Visual
            isDiagramOnly ||
            lower.contains("diagram") ||
            lower.contains("schematic") ||
            lower.contains("flowchart") ||
            lower.contains("mermaid") ||
            lower.contains("visualize") ||
            lower.contains("visual example") ||
            lower.contains("svg") ->
                UserIntent.DIAGRAM_SCHEMATIC

            // Lesson / Concept Explanation
            mode.equals("EXPLAIN", ignoreCase = true) ||
            mode.equals("LEARN", ignoreCase = true) ||
            lower.startsWith("explain") ||
            lower.startsWith("how does") ||
            lower.startsWith("how do") ||
            lower.startsWith("teach me") ||
            lower.startsWith("what is") ||
            lower.contains("photosynthesis") ||
            lower.contains("derivatives") ||
            lower.contains("recursion") ->
                UserIntent.STRUCTURED_LESSON

            else -> UserIntent.GENERAL_CHAT
        }

        val effectiveSubject = when {
            priorSubject != null && (isFollowUp || lower.contains("its") || lower.contains("that") || lower.contains("previous")) ->
                priorSubject
            else -> cleanSubjectFromPrompt(trimmed)
        }

        return ResolvedIntent(
            intent = intent,
            primarySubject = effectiveSubject,
            isFollowUp = isFollowUp,
            followUpTarget = priorSubject,
            explicitConstraints = constraints
        )
    }

    /**
     * Builds a prompt informed by conversation context, depth settings, and explicit output constraints.
     */
    fun buildContextAwarePrompt(
        userPrompt: String,
        mode: String?,
        history: List<ChatMessageEntity>,
        level: LearningLevel = LearningLevel.BEGINNER,
        responseLength: String? = null,
        language: String? = null,
        customMemory: String? = null
    ): String {
        val resolved = resolveIntent(userPrompt, mode, history)
        val subject = resolved.primarySubject

        val isAdvanced = level == LearningLevel.ADVANCED || responseLength?.contains("detail", ignoreCase = true) == true
        val isConcise = responseLength?.contains("concise", ignoreCase = true) == true
        val effectiveLevel = when {
            isAdvanced -> LearningLevel.ADVANCED
            isConcise -> LearningLevel.BEGINNER
            else -> level
        }

        val depthDirective = when {
            isAdvanced -> """
DEPTH & RIGOR DIRECTIVE (ADVANCED & DETAILED):
- Deliver a comprehensive, deeply technical, and rigorous response.
- Detail the exact underlying mechanics, edge cases, formal terminology, mathematical/system principles, and deep diagnostic or architectural telemetry.
- Provide thorough explanations for "how" and "why" rather than brief high-level summaries.
""".trimIndent()

            isConcise -> """
DEPTH DIRECTIVE (CONCISE & FAST):
- Deliver a brief, direct, and crisp response.
- Focus strictly on the core actionable facts and omit conversational filler.
""".trimIndent()

            else -> """
DEPTH DIRECTIVE (BALANCED):
- Clear, practical, and accessible with relevant analogies and key technical details.
""".trimIndent()
        }

        val memoryBlock = if (!customMemory.isNullOrBlank()) {
            """
[USER MEMORY & PREFERENCES]
$customMemory
---
""".trimIndent() + "\n\n"
        } else ""

        val contextPrefix = if (history.isNotEmpty()) {
            val compactedContext = buildCompactedContextCapsule(history)
            val subjectLine = if (resolved.followUpTarget != null) "Active Subject: \"${resolved.followUpTarget}\"\n" else ""
            """
${memoryBlock}[CONVERSATION CONTEXT]
$subjectLine$compactedContext
---
""".trimIndent() + "\n\n"
        } else memoryBlock

        return when (resolved.intent) {
            UserIntent.CODE_ONLY -> {
                """
${contextPrefix}User Request: "$userPrompt"
Subject: "$subject"

$depthDirective

INSTRUCTION:
Provide ONLY the complete, clean, idiomatic code implementation for this request.
- Format the code in a markdown block with the proper language tag (e.g. ```python, ```kotlin, ```java).
- Do NOT generate full educational lessons, diagrams, quizzes, or unnecessary prose.
- Follow the code with 2-4 bullet points explaining key logic, edge case handling, and time/space complexity.
""".trimIndent()
            }

            UserIntent.DIAGNOSTIC_TROUBLESHOOT -> {
                val priorSteps = extractPriorDiagnosticSteps(history)
                val stepHistoryBlock = if (priorSteps.isNotBlank()) {
                    "Diagnostic History:\n$priorSteps\n"
                } else ""

                """
${contextPrefix}You are an expert diagnostic and troubleshooting assistant in CRUX.
Problem: "$subject"
$stepHistoryBlock
User Input: "$userPrompt"

$depthDirective

Analyze the issue and propose the next safe, decisive diagnostic step.
Follow this output format so CRUX can render the diagnostic step card:

DIAGNOSTIC_STEP: 1
ACTION: Concrete, specific physical or software action to take
RATIONALE: Why this check is the most decisive and logical step
EXPECTED: What specific observation confirms whether it worked or failed
HAZARD: Safety warning (or None if safe)
FEEDBACK: Ask the user to report their observation.
""".trimIndent()
            }

            UserIntent.SYSTEM_ARCHITECTURE -> {
                """
${contextPrefix}User Request: "$userPrompt"
Subject: "$subject"

$depthDirective

Explain the system architecture for "$subject".
Break down the architecture into:
1. High-level architecture summary.
2. An illustrative architectural diagram using a Mermaid flowchart (```mermaid graph TD ... ```) or tagged DIAGRAM lines detailing nodes, layers, and data connections.
3. Key architectural components/modules and their responsibilities.
4. Data flow and interaction sequence between layers.
""".trimIndent()
            }

            UserIntent.WORKFLOW_PROCESS -> {
                """
${contextPrefix}User Request: "$userPrompt"
Subject: "$subject"

$depthDirective

Break down this process or workflow into clear, sequential stages.
Start with TITLE and OVERVIEW, then provide sequential STEP lines:

TITLE: Short title for this workflow
OVERVIEW: 2-3 sentences explaining the workflow goal
STEP: Step 1 Title | Detailed description of action, input, and expected outcome
STEP: Step 2 Title | Detailed description of action, input, and expected outcome
STEP: Step 3 Title | Detailed description of action, input, and expected outcome
(continue with STEP lines for all stages)
KEY: Key takeaway or rule for this workflow
""".trimIndent()
            }

            UserIntent.CONCEPT_COMPARISON -> {
                """
${contextPrefix}User Request: "$userPrompt"
Subject: "$subject"

$depthDirective

Provide an in-depth, structured comparison.
Use comparative VS lines and structured overview:

TITLE: Comparison of $subject
OVERVIEW: Core distinction and when to use each
VS: Aspect / Criterion | Concept A | Concept B
(Provide 4-6 VS lines covering features, performance, tradeoffs, and use cases)
KEY: Decisive rule of thumb for choosing between them
""".trimIndent()
            }

            UserIntent.SIMPLIFIED_EXPLANATION -> {
                PromptBuilder.buildExplainMoreSimplyPrompt(
                    topic = subject,
                    lessonTitle = "$subject Simplified",
                    lessonContext = contextPrefix
                )
            }

            UserIntent.DIAGRAM_SCHEMATIC -> {
                """
${contextPrefix}User Request: "$userPrompt"
Subject: "$subject"

$depthDirective

Provide a visual explanation of "$subject".
Include an illustrative Mermaid diagram (```mermaid ... ```) or tagged DIAGRAM structure detailing inputs, core mechanism, and outputs, followed by concise explanatory breakdown and key takeaways.
""".trimIndent()
            }

            UserIntent.STRUCTURED_LESSON -> {
                PromptBuilder.buildLearningLessonPrompt(
                    topic = subject,
                    level = effectiveLevel
                )
            }

            UserIntent.GENERAL_CHAT -> {
                PromptBuilder.buildAskAiPrompt(
                    userMessage = if (contextPrefix.isNotBlank()) "$contextPrefix$userPrompt" else userPrompt,
                    language = language,
                    responseLength = responseLength,
                    explanationLevel = if (isAdvanced) "advanced" else if (isConcise) "beginner" else null
                )
            }
        }
    }

    private fun isFollowUpQuery(lower: String, history: List<ChatMessageEntity>): Boolean {
        if (history.isEmpty()) return false
        val followUpIndicators = listOf(
            "its", "it", "that", "this", "the previous", "previous", "earlier",
            "add ", "extend ", "only the code", "give me only the code", "code only",
            "make it simpler", "make it simple", "convert that", "now show", "what about",
            "step 2", "step 3", "next step", "still broken", "it worked", "fixed"
        )
        return followUpIndicators.any { lower.contains(it) } || lower.length < 25
    }

    private fun extractPriorSubject(history: List<ChatMessageEntity>): String? {
        val userMessages = history.filter { it.isUser }.map { it.text.trim() }.reversed()
        for (msg in userMessages) {
            val cleaned = cleanSubjectFromPrompt(msg)
            if (cleaned.isNotBlank() && !cleaned.equals("it", true) && !cleaned.equals("that", true)) {
                return cleaned
            }
        }
        return null
    }

    private fun cleanSubjectFromPrompt(prompt: String): String {
        var s = prompt.trim()
        val prefixes = listOf(
            "explain how to", "explain how", "explain what is", "explain",
            "how does a", "how does an", "how does", "how do i", "how do", "how to",
            "teach me about", "teach me", "what is a", "what is an", "what is",
            "show me an architecture of", "show me architecture of", "architecture of",
            "show an architecture of", "generate a cnn architecture diagram of",
            "generate an architecture diagram of", "generate a", "generate",
            "give me only the code for", "give me code for", "code for",
            "compare", "differences between", "my"
        )
        for (p in prefixes) {
            if (s.startsWith(p, ignoreCase = true)) {
                s = s.substring(p.length).trim()
                break
            }
        }
        // Remove trailing punctuation
        s = s.trimEnd('?', '.', '!', ':', ';').trim()
        return if (s.isNotBlank()) s else prompt
    }

    fun buildCompactedContextCapsule(history: List<ChatMessageEntity>): String {
        if (history.size <= 4) return extractRecentContextSummary(history)

        val olderMessages = history.dropLast(4)
        val recentMessages = history.takeLast(4)

        // Compact older turns into distinct key topics
        val topics = olderMessages
            .filter { it.isUser }
            .map { cleanSubjectFromPrompt(it.text) }
            .filter { it.isNotBlank() && it.length > 2 }
            .distinct()
            .take(4)

        val summaryCapsule = if (topics.isNotEmpty()) {
            "Topics previously discussed: " + topics.joinToString(", ") + "\n"
        } else ""

        val recentTranscript = recentMessages.joinToString("\n") { msg ->
            val speaker = if (msg.isUser) "User" else "Assistant"
            val text = msg.text.take(250).replace("\n", " ")
            "$speaker: $text"
        }

        return "$summaryCapsule$recentTranscript"
    }

    private fun extractRecentContextSummary(history: List<ChatMessageEntity>): String {
        return history.takeLast(4).joinToString("\n") { msg ->
            val speaker = if (msg.isUser) "User" else "Assistant"
            val text = msg.text.take(200).replace("\n", " ")
            "$speaker: $text"
        }
    }

    private fun extractPriorDiagnosticSteps(history: List<ChatMessageEntity>): String {
        val steps = mutableListOf<String>()
        history.filter { !it.isUser }.forEachIndexed { idx, msg ->
            if (msg.text.contains("DIAGNOSTIC", ignoreCase = true) || msg.text.contains("Action:", ignoreCase = true) || msg.text.contains("step_action", ignoreCase = true)) {
                steps.add("Prior Step ${idx + 1}: ${msg.text.take(150).replace("\n", " ")}")
            }
        }
        return steps.joinToString("\n")
    }
}
