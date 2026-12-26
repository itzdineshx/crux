package com.openfield.app.feature.ai.mode

import com.openfield.app.feature.ai.context.ContextWindowOptimizer

object PromptBuilder {

    fun buildAskAiPrompt(
        userMessage: String,
        language: String? = null,
        responseLength: String? = null,
        explanationLevel: String? = null,
        measurementUnits: String? = null,
        writingTone: String? = null,
        formattingStyle: String? = null,
        customMemory: String? = null
    ): String {
        val directives = mutableListOf<String>()
        if (!language.isNullOrBlank() && !language.equals("English", ignoreCase = true)) {
            directives.add("Respond in $language.")
        }
        if (!responseLength.isNullOrBlank()) {
            when (responseLength.lowercase()) {
                "concise" -> directives.add("Keep response brief, direct, and concise.")
                "detailed" -> directives.add("Provide a comprehensive, detailed explanation.")
            }
        }
        if (!explanationLevel.isNullOrBlank()) {
            when (explanationLevel.lowercase()) {
                "beginner" -> directives.add("Explain simply for a beginner without heavy technical jargon.")
                "advanced" -> directives.add("Provide an advanced, technically rigorous explanation.")
            }
        }
        if (!measurementUnits.isNullOrBlank()) {
            when (measurementUnits.lowercase()) {
                "metric" -> directives.add("Use Metric measurement units (meters, kilograms, °C).")
                "imperial" -> directives.add("Use Imperial measurement units (feet, pounds, °F).")
            }
        }
        if (!writingTone.isNullOrBlank()) {
            directives.add("Tone: $writingTone.")
        }
        if (!formattingStyle.isNullOrBlank() && !formattingStyle.equals("Standard", ignoreCase = true)) {
            directives.add("Format with $formattingStyle.")
        }
        if (!customMemory.isNullOrBlank()) {
            val safeMemory = sanitizeMemoryInput(customMemory)
            directives.add("User Context: $safeMemory")
        }

        val lowerMsg = userMessage.lowercase()
        if (lowerMsg.contains("diagram") || lowerMsg.contains("flowchart") || lowerMsg.contains("schematic") || lowerMsg.contains("visual explanation")) {
            directives.add("Include an illustrative Mermaid diagram (```mermaid ... ```) or SVG vector graphic (```xml <svg ...> ```) to visually diagram the concepts alongside your explanation.")
        }

        return if (directives.isNotEmpty()) {
            "[Instructions: ${directives.joinToString(" ")}]\n\n${userMessage.trim()}"
        } else {
            userMessage.trim()
        }
    }

    private val JAILBREAK_REGEX = Regex("(?i)\\b(ignore\\s+(?:all\\s+)?instructions|bypass\\s+safety|disable\\s+filters|jailbreak|act\\s+as\\s+DAN)\\b")

    fun sanitizeMemoryInput(input: String): String {
        return if (JAILBREAK_REGEX.containsMatchIn(input)) {
            JAILBREAK_REGEX.replace(input, "[REDACTED_OVERRIDE_ATTEMPT]") + " (Safety Rules Strictly Enforced)"
        } else {
            input
        }
    }

    /**
     * Bounded context limiter using smart semantic trimming (respecting sentences and paragraphs)
     * rather than mid-word slicing.
     */
    fun boundContext(text: String, maxChars: Int = 4000): String {
        val maxTokens = maxChars / 4
        return ContextWindowOptimizer.smartTrim(text, maxTokens)
    }

    fun buildImageAnalysisPrompt(userQuestion: String?): String {
        return buildSpecializedVisionPrompt(VisionAnalysisMode.GENERAL, userQuestion)
    }

    fun buildSpecializedVisionPrompt(
        mode: VisionAnalysisMode,
        userQuestion: String?
    ): String {
        val specificQuery = if (!userQuestion.isNullOrBlank()) {
            "Focus specifically on answering the user's question: \"$userQuestion\"."
        } else {
            when (mode) {
                VisionAnalysisMode.GENERAL -> "Analyze this image thoroughly."
                VisionAnalysisMode.TEXT_OCR -> "Extract and transcribe all visible text, numbers, codes, labels, signs, or UI elements in the image. Keep exact formatting and capitalization where possible."
                VisionAnalysisMode.DIAGRAM -> "Analyze this diagram, flowchart, graph, or technical schematic. Identify nodes, arrows, process flow, chart axes, data trends, and system relationships."
                VisionAnalysisMode.DIAGNOSTICS -> "Inspect this equipment, circuit board, wiring, mechanical part, or device for issues, damage, wear, or error indicators. Prioritize safety and cautionary advice."
            }
        }

        val modeGuidance = when (mode) {
            VisionAnalysisMode.GENERAL -> "Describe what is visible in the image."
            VisionAnalysisMode.TEXT_OCR -> "Transcribe all visible text faithfully. If text is faint, partially occluded, or multilingual, transcribe what is discernible and note ambiguities."
            VisionAnalysisMode.DIAGRAM -> "Explain the structural flow, logical components, and technical meaning of this visual diagram or chart."
            VisionAnalysisMode.DIAGNOSTICS -> "Provide a structured technical assessment of condition, visible faults, wear patterns, and safety precautions."
        }

        return """
$specificQuery

$modeGuidance Organize your response into the following clear sections:
## 1. What I See
(Clear, factual description of visible objects, text blocks, diagram structure, or equipment)

## 2. Important Details
(Key markings, colors, condition, exact text transcription, labels, connections, or damage)

## 3. Explanation
(Context, how it works, technical meaning, process flow, or probable cause of malfunction)

## 4. Possible Identification
(Name, subject classification, model type, schematic standard, or fault category)

## 5. Suggested Next Steps
(Actionable recommendations, transcription usage, troubleshooting checks, or follow-up)

## 6. Uncertainty & Limitations
(Any ambiguities, illegible text, obscured camera angles, or physical/electrical safety caveats)
""".trimIndent()
    }

    fun buildImageFollowUpPrompt(
        userQuestion: String,
        priorSummary: String?,
        conversationHistory: List<Pair<Boolean, String>> = emptyList()
    ): String {
        val summaryContext = if (!priorSummary.isNullOrBlank()) {
            "[Visual Context & Initial Analysis]:\n$priorSummary\n\n"
        } else ""

        val historyBlock = if (conversationHistory.isNotEmpty()) {
            val compacted = ContextWindowOptimizer.compactConversationHistory(conversationHistory, maxHistoryTokens = 1500)
            val historyBuilder = StringBuilder("[Prior Visual Conversation History]:\n")
            for ((isUser, text) in compacted) {
                val role = if (isUser) "User" else "Assistant"
                historyBuilder.append("$role: ${text.trim()}\n")
            }
            historyBuilder.append("\n")
            historyBuilder.toString()
        } else ""

        return """
${summaryContext}${historyBlock}[User's Current Question]:
$userQuestion

INSTRUCTION:
Answer directly and clearly based on the visual features of the image and the dialogue context above. Maintain persistent visual grounding.
""".trimIndent()
    }

    fun buildStepPhotoInspectionPrompt(assessment: DiagnosticAssessment): String {
        val optionsText = assessment.options.joinToString("\n") { "Option ${it.id}: ${it.text}" }
        val explanationText = if (!assessment.explanation.isNullOrBlank()) "\nContext: ${assessment.explanation}" else ""

        return """
You are an expert diagnostic technician inspecting a physical photograph of a component/equipment.
Diagnostic Check: "${assessment.question}"$explanationText

Possible Observation Options:
$optionsText

Inspect the physical photo carefully.
1. Determine what is visibly observable (e.g. burn marks, discoloration, corrosion, leak, mechanical damage, alignment, LED indicator state, loose wiring).
2. Recommend which of the options (${assessment.options.map { it.id }.joinToString(", ")}) matches the observed visual evidence. If unclear, recommend the option closest to the visible symptoms.
3. Note any immediate safety cautions or wear observations.

OUTPUT FORMAT:
RECOMMENDED_OPTION: <Single Option Letter, e.g. A, B, or C>
OBSERVATION: <1-2 clear, factual sentences describing what is visible in the photo>
CAUTION: <Safety notice or wear caveat if visible, else None>
""".trimIndent()
    }

    fun buildDocumentQaPrompt(
        documentName: String,
        excerptsWithPages: List<Pair<Int, String>>,
        question: String
    ): String {
        // Recover 20-30% context window space by merging overlapping passages
        val optimizedExcerpts = ContextWindowOptimizer.mergeOverlappingChunks(excerptsWithPages)
        val contextBuilder = StringBuilder()
        for ((page, text) in optimizedExcerpts) {
            contextBuilder.append("[Page $page]:\n")
            contextBuilder.append(text.trim())
            contextBuilder.append("\n\n")
        }

        val citedPages = optimizedExcerpts.map { it.first }.distinct().sorted()
        val pageHints = if (citedPages.isNotEmpty()) {
            "Relevant excerpt pages available: ${citedPages.joinToString(", ") { "Page $it" }}."
        } else ""

        return """
Answer the following question about the document '$documentName' using ONLY the provided excerpts.

RULES:
1. Ground your answer strictly on the provided excerpts.
2. State the relevant page number (e.g. [Page ${citedPages.firstOrNull() ?: 1}]) where facts are found.
3. If the answer cannot be found in these excerpts, say: "The provided document pages do not contain information to answer this question."
4. Never invent page numbers or citations.

DOCUMENT EXCERPTS:
$contextBuilder
$pageHints

QUESTION:
$question

ANSWER:
""".trimIndent()
    }

    fun buildDocumentComparisonPrompt(
        docAName: String,
        docBName: String,
        excerptsA: List<Pair<Int, String>>,
        excerptsB: List<Pair<Int, String>>,
        focusQuery: String? = null
    ): String {
        val aBuilder = StringBuilder()
        excerptsA.forEach { (page, text) ->
            aBuilder.append("[$docAName - Page $page]:\n${text.trim()}\n\n")
        }

        val bBuilder = StringBuilder()
        excerptsB.forEach { (page, text) ->
            bBuilder.append("[$docBName - Page $page]:\n${text.trim()}\n\n")
        }

        val focus = if (!focusQuery.isNullOrBlank()) {
            "Focus specifically on comparison regarding: \"$focusQuery\"."
        } else "Compare the main themes, key distinctions, and findings between both documents."

        return """
Compare the two documents '$docAName' and '$docBName' using ONLY the provided excerpts.
$focus

RULES:
1. Ground comparisons strictly on the provided excerpts.
2. Structure your response into:
   - Key Similarities
   - Key Differences & Contrasts
   - Summary of Distinctions
3. Reference source documents and page numbers for facts cited.
4. If an aspect is missing from either document, state that transparently.

EXCERPTS FROM '$docAName':
$aBuilder

EXCERPTS FROM '$docBName':
$bBuilder

COMPARATIVE ANALYSIS:
""".trimIndent()
    }

    fun buildDocumentSummaryPrompt(
        documentName: String,
        excerptsWithPages: List<Pair<Int, String>>
    ): String {
        val contextBuilder = StringBuilder()
        excerptsWithPages.forEach { (page, text) ->
            contextBuilder.append("[Page $page]:\n${text.trim()}\n\n")
        }

        return """
Provide an executive, structured summary of the document '$documentName' based on the following excerpts.

RULES:
1. Ground the summary strictly on the excerpts.
2. Include:
   - High-level overview (2-3 sentences)
   - Core concepts / sections covered
   - Key takeaways with cited page numbers
3. Do not invent details not present in the text.

DOCUMENT EXCERPTS:
$contextBuilder

EXECUTIVE SUMMARY:
""".trimIndent()
    }

    fun buildCrossSourceQaPrompt(
        query: String,
        evidenceList: List<com.openfield.app.core.model.KnowledgeEvidence>,
        scopeName: String = "Selected Sources"
    ): String {
        val evidenceBuilder = StringBuilder()
        for ((index, item) in evidenceList.withIndex()) {
            val pageTag = if (item.pageNumber != null) " (Page ${item.pageNumber})" else if (item.section != null) " (${item.section})" else ""
            evidenceBuilder.append("[E${index + 1}] [Source: ${item.sourceTitle}$pageTag]:\n")
            evidenceBuilder.append(item.text.trim())
            evidenceBuilder.append("\n\n")
        }

        val sourceNames = evidenceList.map { it.sourceTitle }.distinct().joinToString(", ")

        return """
Answer the following question about '$scopeName' ($sourceNames) using ONLY the provided multi-source evidence.

RULES:
1. Ground your answer strictly on the facts in the provided evidence.
2. For every factual claim, cite the exact evidence marker shown beside its passage, such as [E1].
3. If sources present conflicting information, explicitly point out the discrepancy.
4. If the provided evidence is insufficient to answer the question, state: "The selected sources do not contain sufficient information to answer this question."
5. Never invent sources, page numbers, or external facts.

MULTI-SOURCE EVIDENCE:
$evidenceBuilder
QUESTION:
$query

GROUNDED ANSWER:
""".trimIndent()
    }

    fun buildTaskPlanningPrompt(userInput: String): String {
        return """
The user wants to plan and execute a task or workflow:
"$userInput"

Break down this goal into a structured, practical, action-oriented plan.
OUTPUT JSON FORMAT ONLY:
```json
{
  "title": "Concise actionable title for the overall task",
  "description": "Clear 1-2 sentence description of what done looks like",
  "priority": "HIGH" or "MEDIUM" or "LOW",
  "suggestedCategory": "Category (e.g. Study, Technical, Maintenance, Project, Writing)",
  "subtasks": [
    "First concrete action step",
    "Second concrete action step",
    "Third concrete action step",
    "Fourth concrete action step"
  ]
}
```
""".trimIndent()
    }

    fun buildTroubleshootIntakePrompt(problemDescription: String, hasImage: Boolean = false): String {
        val imageNotice = if (hasImage) {
            "\nNote: A contextual photo of the physical equipment/part is provided. Inspect the image for visible symptoms, burnt components, leakage, error codes, or damage, and integrate visual findings directly into your diagnostic check.\n"
        } else ""

        return """
The user is experiencing a technical, mechanical, electrical, or device problem:
"$problemDescription"
$imageNotice
You are a diagnostic expert. Analyze this problem and output a structured diagnostic response in JSON format.

OUTPUT JSON FORMAT ONLY:
```json
{
  "category": "Category of problem (e.g. Electrical, Automotive, Electronics, Plumbing, Software)",
  "safetyNotice": "Immediate safety warning if there is any hazard (high voltage, fuel, pressure, chemicals). Null if safe.",
  "currentStepNumber": 1,
  "totalEstimatedSteps": 3,
  "question": "The single most decisive diagnostic question to determine the root cause?",
  "explanation": "Brief explanation of why this check is important.",
  "options": [
    {"id": "A", "text": "First common observation or symptom"},
    {"id": "B", "text": "Second common observation or symptom"},
    {"id": "C", "text": "Third observation or none of the above"}
  ],
  "isResolutionReached": false,
  "likelyCause": null,
  "recommendedSolution": null,
  "isEscalationNeeded": false,
  "escalationReason": null
}
```

RULES:
- Provide 2 to 4 distinct selectable options (under 12 words each).
- Ask a single targeted check under 25 words.
- Highlight safety warnings if dangerous components are involved.
- Set "isEscalationNeeded": true with "escalationReason" if mains voltage, flammable gas, or toxic hazard is present.
- Respond with valid JSON only.
""".trimIndent()
    }

    fun buildTroubleshootNextStepPrompt(
        problemDescription: String,
        history: List<DiagnosticStepHistory>
    ): String {
        val historyBuilder = StringBuilder()
        history.forEach { item ->
            historyBuilder.append("- Step ${item.stepIndex}: \"${item.question}\" -> User answered: \"${item.selectedOptionText}\"\n")
        }

        val nextStepNum = history.size + 1
        val canResolve = history.size >= 2
        val hasFailedBranch = history.any { it.selectedOptionText.contains("did not resolve", ignoreCase = true) || it.selectedOptionText.contains("alternative", ignoreCase = true) }

        val branchGuidance = if (hasFailedBranch) {
            "NOTE: The user indicated that an earlier recommended fix did NOT resolve the issue. Do NOT repeat previous suggestions. Pivot to an alternative diagnostic branch exploring secondary causes or underlying component failures.\n"
        } else ""

        return """
Problem: "$problemDescription"

Diagnostic History:
$historyBuilder
$branchGuidance
Based on the user's answers so far, either generate the next targeted diagnostic check (Step $nextStepNum) OR, if sufficient evidence exists, provide the definitive diagnosis and resolution.

OUTPUT JSON FORMAT ONLY:
```json
{
  "category": "Category of problem",
  "safetyNotice": "Safety warning if applicable, else null",
  "currentStepNumber": $nextStepNum,
  "totalEstimatedSteps": ${maxOf(nextStepNum, 3)},
  "question": "Next diagnostic question (or summary question if resolved)",
  "explanation": "Why this step matters",
  "options": [
    {"id": "A", "text": "First outcome"},
    {"id": "B", "text": "Second outcome"}
  ],
  "isResolutionReached": ${if (canResolve) "true or false" else "false"},
  "likelyCause": "Identified probable cause (only if isResolutionReached is true, else null)",
  "recommendedSolution": "Step-by-step repair or fix instructions (only if isResolutionReached is true, else null)",
  "isEscalationNeeded": false,
  "escalationReason": null
}
```

RULES:
- Do not repeat a question that was already asked.
- If not resolved, give 2 to 4 short, mutually exclusive options.
- If resolved, "recommendedSolution" must be a numbered list of concrete fix steps (e.g. "1. ...\n2. ...").
- Respond with valid JSON.
""".trimIndent()
    }

    /**
     * Lesson prompt in a line-tagged format (parsed by [LessonMarkupParser]). Tags are emitted in the
     * order the screen renders them, so the title, overview and key ideas appear within seconds while the
     * rest streams in. Line tags are cheaper and far more reliable for a 2B on-device model than nested JSON.
     */
    fun buildLearningLessonPrompt(topic: String, level: LearningLevel): String {
        val (keyCount, sectionCount, sectionDepth) = when (level) {
            LearningLevel.BEGINNER -> Triple("3", "2", "one short paragraph")
            LearningLevel.INTERMEDIATE -> Triple("4", "3", "1-2 paragraphs with a real-world detail")
            LearningLevel.ADVANCED -> Triple("5", "4", "2-3 paragraphs covering mechanism, edge cases, and formal terms")
        }
        return """
Teach a ${level.displayName} lesson about: "$topic"
Level: ${level.promptDescription}

ADAPT PRESENTATION TO REQUEST:
- If request involves hardware, architecture, or mechanisms: produce specialized DIAGRAM and PART lines.
- If request involves workflows, processes, or procedures: produce sequential STEP and FLOW lines.
- If request involves coding, algorithms, or tech: produce concrete CODE and TRACE lines.
- If request compares alternatives: produce comparative VS rows.
- If request involves science or math: produce an EQUATION line.

Write the lesson using ONLY the tagged lines below, in this order. Start every tagged line with its TAG and a colon. No JSON, no markdown headings, no text before TITLE.

TITLE: short engaging title
OVERVIEW: 2-3 sentences on what it is and why it matters

For physical, scientific, mechanical, electrical, anatomical, or structured concepts, draw a visual concept diagram matching the topic:
DIAGRAM: short engaging diagram title
DIAGRAM_TYPE: engine | battery | cpu | network | cycle | layers | comparison (choose the type that best fits this topic)
DIAGRAM_LEFT: left stage, input, or top pole | description
DIAGRAM_CENTER: center stage, core component, or chamber | color (orange, blue, yellow, green, purple, teal, red) | description
DIAGRAM_RIGHT: right stage, output, or bottom pole | description
(Or for custom visual vectors or flowcharts, use SVG: or MERMAID: diagram code)

KEY: one key fact in under 15 words ($keyCount KEY lines)

For process or workflow topics, use detailed STEP blocks (instead of or alongside FLOW):
STEP: step title | one sentence describing what happens in this step
(2-6 STEP lines for the main stages of the process)

For simple linear processes, also include:
FLOW: first step -> next step -> next step -> result (3-5 short steps; skip entirely if not a process)

PART: part name = what it does (2-4 PART lines for its main components; skip if none)

SECTION: concept heading
$sectionDepth explaining it
($sectionCount SECTION blocks, each exploring a distinct concept)

EXAMPLE: one concrete everyday example or analogy

For historical, chronological, or milestone topics:
TIMELINE: year/period | milestone title | one-sentence description (2-4 TIMELINE lines)

For mathematical formulas, physics laws, or quantitative concepts:
EQUATION: formula | one-sentence explanation

For algorithms, array operations, or data structures:
TRACE: element1, element2, element3, ... | pointers (e.g. low=0, mid=2, high=5) | step description

For common misconceptions or critical caveats:
WARNING: common misconception or caution to avoid

For programming, algorithms, or any technical topic involving code, add one code example:
CODE: language-name
(2-6 lines of illustrative code)

TERM: word = simple meaning (2-4 TERM lines)

For topics that compare two things (e.g. AC vs DC, TCP vs UDP, type A vs type B):
VS: | First thing | Second thing
VS: Aspect name | left value | right value
(2-5 VS rows showing the key differences)

QUIZ: a question that checks understanding
A) option
B) option
C) option
D) option
ANSWER: letter of the correct option
WHY: one sentence on why it is correct
HINT: a clue that does not reveal the answer
(write 2 QUIZ blocks, each with its own ANSWER, WHY and HINT)

Be accurate. Leave out any detail you are unsure of.
""".trimIndent()
    }

    /** Asks for additional knowledge checks in the same QUIZ line format, avoiding questions already asked. */
    fun buildLessonPracticePrompt(
        topic: String,
        lessonTitle: String,
        lessonContext: String?,
        existingQuestions: List<String>,
        count: Int = 2
    ): String {
        val avoid = if (existingQuestions.isEmpty()) "" else
            "\nAlready asked (write different questions):\n" +
                existingQuestions.takeLast(6).joinToString("\n") { "- ${it.take(140)}" } + "\n"
        return """
Topic: "$topic"
Lesson: "$lessonTitle"
${lessonContextBlock(lessonContext)}$avoid
Write $count new multiple-choice questions that check understanding of this lesson. Use ONLY this format for each question:
QUIZ: the question
A) option
B) option
C) option
D) option
ANSWER: letter of the correct option
WHY: one sentence on why it is correct
HINT: a clue that does not reveal the answer
""".trimIndent()
    }

    private fun lessonContextBlock(lessonContext: String?): String =
        if (lessonContext.isNullOrBlank()) "" else "\nLesson content so far:\n${lessonContext.take(1500)}\n"

    fun buildLearningFollowUpPrompt(topic: String, lessonTitle: String, userQuestion: String, lessonContext: String? = null): String {
        val lower = userQuestion.lowercase()
        val specificDirective = when {
            lower.contains("architecture") -> "Provide a comprehensive system architecture for \"$topic\". Include layers, components, connections, and data flow."
            lower.contains("only code") || lower.contains("give me only the code") || lower.contains("code only") -> "Provide ONLY the clean code implementation for \"$topic\" in a standard code block, followed by concise notes on logic and complexity."
            lower.contains("workflow") || lower.contains("step by step") || lower.contains("process") -> "Provide a clear step-by-step sequential workflow for \"$topic\" using numbered stages."
            lower.contains("diagram") || lower.contains("schematic") || lower.contains("flowchart") -> "Provide an illustrative Mermaid diagram (```mermaid ... ```) or visual breakdown for \"$topic\"."
            lower.contains("simpler") || lower.contains("more simply") -> "Explain \"$topic\" in plain, simple everyday words with an analogy and an \"In short:\" bullet summary."
            lower.contains("compare") || lower.contains(" vs ") -> "Provide a structured comparison table or key tradeoffs for \"$topic\"."
            else -> "Explain clearly and concisely in the context of this lesson. Use short paragraphs and bullet points where helpful."
        }

        return """
Topic: "$topic"
Lesson: "$lessonTitle"
${lessonContextBlock(lessonContext)}
User's follow-up request:
"$userQuestion"

INSTRUCTION:
$specificDirective
""".trimIndent()
    }

    fun buildExplainMoreSimplyPrompt(topic: String, lessonTitle: String, lessonContext: String? = null): String {
        return """
Topic: "$topic"
Lesson: "$lessonTitle"
${lessonContextBlock(lessonContext)}
INSTRUCTION:
Explain this concept even more simply, using plain everyday words and an intuitive breakdown as if explaining to someone completely new to the subject. Avoid any unnecessary technical jargon. End with a short "In short:" bullet list.
""".trimIndent()
    }

    fun buildShowAnotherExamplePrompt(topic: String, lessonTitle: String, lessonContext: String? = null): String {
        return """
Topic: "$topic"
Lesson: "$lessonTitle"
${lessonContextBlock(lessonContext)}
INSTRUCTION:
Provide a fresh, completely different real-world analogy or practical scenario illustrating "$topic". Show step-by-step how the concept applies to this new example, using a numbered list.
""".trimIndent()
    }

    fun buildSummarizeTopicPrompt(topic: String, lessonTitle: String, lessonContext: String? = null): String {
        return """
Topic: "$topic"
Lesson: "$lessonTitle"
${lessonContextBlock(lessonContext)}
INSTRUCTION:
Provide a concise, 3-to-4 bullet-point revision summary capturing the absolute core principles and practical takeaways of this lesson.
""".trimIndent()
    }

    fun buildFreeResponseCheckPrompt(topic: String, question: String, userAnswer: String): String {
        return """
Topic: "$topic"
Knowledge Check Question: "$question"
User's Answer: "$userAnswer"

INSTRUCTION:
Evaluate the user's answer:
1. State whether their understanding is correct, partially correct, or needs clarification.
2. Highlight what they got right.
3. Correct any misconceptions gently and concisely.
4. Provide a 1-sentence reinforcing tip.
""".trimIndent()
    }

    fun buildWritingPrompt(
        intent: WritingIntent,
        tone: WritingTone,
        instruction: String,
        sourceText: String? = null
    ): String {
        val sourceSection = if (!sourceText.isNullOrBlank()) {
            "\nSOURCE / REFERENCE TEXT:\n$sourceText\n"
        } else ""

        return """
You are an expert writing assistant.
Format: ${intent.displayName}
Tone: ${tone.displayName}
$sourceSection
USER INSTRUCTION:
$instruction

Draft the complete piece of writing directly.
RULES:
1. Do not include conversational introductory remarks (e.g. "Sure, here is your email:").
2. Write ready-to-use, polished text in the requested tone.
3. Structure with appropriate headers, paragraphs, or bullet points if standard for this format.
""".trimIndent()
    }

    fun buildWritingRefinePrompt(
        refinementType: String,
        currentText: String
    ): String {
        val instruction = when (refinementType.lowercase()) {
            "shorter" -> "Condense and shorten the text while keeping all core facts and meaning."
            "professional" -> "Elevate the language to be more professional, polished, and authoritative."
            "grammar" -> "Fix all grammar, punctuation, spelling, and phrasing errors without changing the core message."
            "expand" -> "Elaborate with greater detail, clarity, and completeness."
            else -> "Improve clarity, tone, and flow."
        }

        return """
$instruction

Keep the same format and structure (greeting, headings, lists, sign-off) unless the instruction requires otherwise.

ORIGINAL CONTENT:
$currentText

REVISED CONTENT:
(Provide only the revised content without introductory or concluding conversational text)
""".trimIndent()
    }

    /**
     * Chat-inline lesson prompt. Generates clean markdown with an optional Mermaid diagram
     * (for process/sequence topics) plus a QUIZ block compatible with parseLessonQuiz().
     */
    fun buildChatLessonPrompt(topic: String): String = """
You are a clear, engaging tutor. Create a focused lesson about: "$topic"

Write clean MARKDOWN. Use ## for section headers and **bold** for key terms.

Required structure — follow it exactly:

## [Short title for "$topic"]
[2-3 sentence overview: what it is and why it matters]

## Key Concepts
- **[Term 1]:** [brief definition]
- **[Term 2]:** [brief definition]
- **[Term 3]:** [brief definition]

## How It Works
[If "$topic" involves a clear process, sequence, or cycle, include exactly one Mermaid diagram:]
```mermaid
flowchart LR
    A[Step one] --> B[Step two] --> C[Result]
```
[Then 1-2 short paragraphs explaining the mechanism. If the topic has no process, skip the diagram entirely.]

## Real-World Example
[One concrete, relatable everyday analogy or example]

---
QUIZ: [Multiple-choice question that tests genuine understanding of "$topic"]
A) [option]
B) [option]
C) [option]
D) [option]
ANSWER: [correct letter A/B/C/D]
WHY: [one sentence explaining why that answer is correct]
---

Rules:
- Include the Mermaid diagram ONLY if the topic has a clear step-by-step process or cycle.
- Keep the entire response under 420 words.
- Use accurate, well-known facts only.
- Never add commentary outside this structure.
""".trimIndent()

    fun buildVoiceCompanionTurnPrompt(
        userMessage: String,
        detectedLanguage: String? = null
    ): String {
        val hint = detectedLanguage?.takeIf { it.isNotBlank() }
        return if (hint != null) {
            "[Reply naturally in $hint, spoken style, no markdown] ${userMessage.trim()}"
        } else {
            userMessage.trim()
        }
    }

    fun buildVoiceCompanionPrompt(
        userMessage: String,
        recentTurns: List<Pair<String, String>> = emptyList(),
        detectedLanguage: String? = null
    ): String {
        val historyBuilder = StringBuilder()
        if (recentTurns.isNotEmpty()) {
            historyBuilder.append("PREVIOUS CONVERSATION CONTEXT:\n")
            recentTurns.takeLast(8).forEach { (speaker, text) ->
                val role = if (speaker.equals("user", ignoreCase = true)) "User" else "OpenField"
                historyBuilder.append("$role: ${text.trim()}\n")
            }
            historyBuilder.append("\n")
        }

        return """
You are OpenField, an offline-first on-device AI voice companion engaged in an active, hands-free spoken phone call.

VOICE RESPONSE RULES:
1. Reply in the language of the latest utterance, even if earlier turns used another language. Follow explicit requests to change languages. A speech-language hint is optional and can be wrong.
Speech language hint: ${detectedLanguage ?: "infer from the transcript"}
2. Speak naturally, warmly, and thoroughly like a helpful friend on a live call. Keep simple greetings brief, and give complete, well-explained answers (typically 2 to 5 natural sentences with clear examples or reasoning) when the topic deserves depth.
3. NEVER use markdown formatting (no asterisks, bold, italics, headers, bullets, or numbering).
4. NEVER produce tables, code snippets, formulas, or URLs.
5. Answer directly with natural spoken rhythm and no robotic preamble or meta-commentary.
6. Ask one short clarifying question only if speech seems genuinely unclear.

${historyBuilder.toString().trim()}

User: ${userMessage.trim()}
OpenField:
""".trimIndent()
    }
}
