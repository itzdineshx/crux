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

        val wantsDiagram = lower.contains("diagram") ||
                lower.contains("schematic") ||
                lower.contains("flowchart") ||
                lower.contains("architecture") ||
                lower.contains("visualize") ||
                lower.contains("visual example") ||
                lower.contains("sequence diagram") ||
                lower.contains("mermaid")
        if (wantsDiagram) constraints.add("WANTS_DIAGRAM")

        val wantsCode = isCodeOnly ||
                lower.contains("with code") ||
                lower.contains("give me code") ||
                lower.contains("write code") ||
                lower.contains("implementation")
        if (wantsCode) constraints.add("WANTS_CODE")

        val wantsWorkflow = lower.contains("workflow") ||
                lower.contains("step-by-step") ||
                lower.contains("step by step") ||
                lower.contains("execution sequence") ||
                lower.contains("procedure")
        if (wantsWorkflow) constraints.add("WANTS_WORKFLOW")

        val wantsComparison = lower.contains(" vs ") ||
                lower.contains("versus") ||
                lower.startsWith("compare ") ||
                lower.contains("comparison") ||
                lower.contains("differences between")
        if (wantsComparison) constraints.add("WANTS_COMPARISON")

        val wantsSimple = lower.contains("simpler") ||
                lower.contains("more simply") ||
                lower.contains("in simple terms") ||
                lower.contains("like i'm 5") ||
                lower.contains("for beginner") ||
                lower.contains("simple")
        if (wantsSimple) constraints.add("WANTS_SIMPLE")

        val wantsBrief = lower.contains("briefly") ||
                lower.contains("brief") ||
                lower.contains("concise") ||
                lower.contains("short")
        if (wantsBrief) constraints.add("WANTS_BRIEF")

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

            // Explicit Architecture request
            lower.contains("architecture") || lower.contains("system design") ->
                UserIntent.SYSTEM_ARCHITECTURE

            // Explicit Diagram request
            wantsDiagram ->
                UserIntent.DIAGRAM_SCHEMATIC

            // Workflow / Step-by-step
            wantsWorkflow ->
                UserIntent.WORKFLOW_PROCESS

            // Comparison
            wantsComparison ->
                UserIntent.CONCEPT_COMPARISON

            // Simplification without explicit diagram
            wantsSimple ->
                UserIntent.SIMPLIFIED_EXPLANATION

            // Lesson / Concept Explanation
            mode.equals("LEARN", ignoreCase = true) || mode.equals("EXPLAIN", ignoreCase = true) ->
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

        val directives = mutableListOf<String>()

        val wantsDiagram = resolved.explicitConstraints.contains("WANTS_DIAGRAM") ||
                resolved.intent == UserIntent.DIAGRAM_SCHEMATIC ||
                resolved.intent == UserIntent.SYSTEM_ARCHITECTURE

        val wantsCode = resolved.explicitConstraints.contains("WANTS_CODE") ||
                resolved.intent == UserIntent.CODE_ONLY

        val isCodeOnly = resolved.explicitConstraints.contains("CODE_ONLY") ||
                resolved.intent == UserIntent.CODE_ONLY

        val wantsWorkflow = resolved.explicitConstraints.contains("WANTS_WORKFLOW") ||
                resolved.intent == UserIntent.WORKFLOW_PROCESS

        val wantsComparison = resolved.explicitConstraints.contains("WANTS_COMPARISON") ||
                resolved.intent == UserIntent.CONCEPT_COMPARISON

        val wantsSimple = resolved.explicitConstraints.contains("WANTS_SIMPLE") ||
                resolved.intent == UserIntent.SIMPLIFIED_EXPLANATION

        val wantsBrief = resolved.explicitConstraints.contains("WANTS_BRIEF") || isConcise

        if (isCodeOnly) {
            directives.add("""
OUTPUT CONSTRAINT: CODE ONLY
- Provide ONLY the complete, clean, idiomatic code implementation in a single markdown code block (e.g. ```kotlin, ```python).
- Follow immediately with 2-4 bullet points explaining complexity and key logic.
- Do NOT generate lessons, diagrams, or conversational filler.
""".trimIndent())
        } else {
            if (wantsDiagram) {
                directives.add("""
MANDATORY DIAGRAM REQUIREMENT:
The user explicitly requested a diagram / architecture / flowchart.
You MUST include a clean Mermaid flowchart diagram in a fenced code block using valid Mermaid syntax:
```mermaid
graph TD
  A[First Component or Step] -->|Flow or Action| B[Second Component or Step]
  B -->|Flow or Action| C[Third Component or Step]
```
Ensure all primary nodes, labels, and connections directly represent the real components, states, or steps of "$subject".
""".trimIndent())
            }

            if (wantsWorkflow) {
                directives.add("""
WORKFLOW DIRECTIVE:
Break down the process into clear, sequential stages detailing inputs, actions, and expected outcomes.
""".trimIndent())
            }

            if (wantsComparison) {
                directives.add("""
COMPARISON DIRECTIVE:
Provide a structured comparative analysis contrasting the concepts across key dimensions (mechanics, tradeoffs, use cases) with a decisive rule of thumb.
""".trimIndent())
            }

            if (wantsCode) {
                directives.add("""
CODE DIRECTIVE:
Include a clean, well-commented code snippet illustrating the concept in an appropriate markdown code block.
""".trimIndent())
            }

            if (wantsSimple) {
                directives.add("""
SIMPLICITY DIRECTIVE:
Explain using intuitive, everyday analogies and clear, accessible words (avoid obscure technical jargon).
""".trimIndent())
            }

            if (wantsBrief) {
                directives.add("""
BREVITY DIRECTIVE:
Keep the response focused, crisp, and concise without long conversational introductions.
""".trimIndent())
            } else if (isAdvanced) {
                directives.add("""
DEPTH & RIGOR DIRECTIVE:
Deliver a comprehensive, deeply technical, and rigorous explanation covering exact mechanics, formal principles, and edge cases.
""".trimIndent())
            }
        }

        val combinedDirectives = directives.joinToString("\n\n")

        val taskDirective = when (resolved.intent) {
            UserIntent.CODE_ONLY -> "Provide ONLY the complete code implementation for this request. Do NOT include diagrams or lengthy prose."
            UserIntent.DIAGNOSTIC_TROUBLESHOOT -> {
                val priorSteps = extractPriorDiagnosticSteps(history)
                val stepHistoryBlock = if (priorSteps.isNotBlank()) "Diagnostic History:\n$priorSteps\n" else ""
                "${stepHistoryBlock}Analyze the issue and propose the next safe, decisive diagnostic step. Follow format:\nDIAGNOSTIC_STEP: 1\nACTION: Specific action\nRATIONALE: Why this check\nEXPECTED: What confirms fix/failure\nHAZARD: Safety warning\nFEEDBACK: Ask user for observation."
            }
            UserIntent.DIAGRAM_SCHEMATIC -> "Provide a clear conceptual explanation of \"$subject\", followed immediately by the mandatory Mermaid diagram (```mermaid ... ```), and conclude with 2-3 key takeaways."
            UserIntent.SYSTEM_ARCHITECTURE -> "Explain the system architecture for \"$subject\". Detail the components, provide the required Mermaid architecture diagram showing layers and connections, and explain data flow."
            UserIntent.WORKFLOW_PROCESS -> "Break down the execution process for \"$subject\". Present sequential stages${if (wantsDiagram) " and include the Mermaid flowchart" else ""}, highlighting the key takeaway."
            UserIntent.CONCEPT_COMPARISON -> "Compare the key aspects of \"$subject\". Detail tradeoffs, differences, and a decisive rule of thumb."
            UserIntent.SIMPLIFIED_EXPLANATION -> "Explain \"$subject\" in simple, everyday terms using an intuitive analogy. End with a short 'In short:' bullet list."
            UserIntent.STRUCTURED_LESSON -> "Provide an engaging lesson on \"$subject\" with clear explanations, concrete examples, and key takeaways."
            UserIntent.GENERAL_CHAT -> "Answer the user's request thoroughly, applying all active directives above."
        }

        return """
${contextPrefix}User Request: "$userPrompt"
Subject: "$subject"

$combinedDirectives

INSTRUCTION:
$taskDirective
""".trimIndent()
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
            "explain how to", "explain how a", "explain how an", "explain how", "explain what is", "explain",
            "how does a", "how does an", "how does", "how do i", "how do", "how to",
            "teach me about", "teach me", "what is a", "what is an", "what is",
            "show me an architecture of", "show me architecture of", "architecture of",
            "show an architecture of", "generate a cnn architecture diagram of",
            "generate an architecture diagram of", "generate a diagram of", "generate a", "generate",
            "give me only the code for", "give me code for", "code for",
            "compare", "differences between", "my"
        )
        for (p in prefixes) {
            if (s.startsWith(p, ignoreCase = true)) {
                s = s.substring(p.length).trim()
                break
            }
        }
        val suffixes = listOf(
            "with diagram", "with a diagram", "with diagrams", "with flowchart",
            "in simple terms", "simply", "briefly", "in detail", "with code",
            "for beginner", "for beginners", "like i'm 5", "please"
        )
        var changed = true
        while (changed) {
            changed = false
            for (sfx in suffixes) {
                if (s.endsWith(sfx, ignoreCase = true)) {
                    s = s.substring(0, s.length - sfx.length).trim()
                    changed = true
                }
            }
        }
        s = s.trimEnd('?', '.', '!', ':', ';', ',').trim()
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
