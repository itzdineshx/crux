package com.openfield.app.feature.ai.mode

import com.openfield.app.core.text.Markdown

/**
 * Parser for the line-tagged lesson format requested by [PromptBuilder.buildLearningLessonPrompt].
 *
 * The format is designed for a small on-device model and for streaming: each block starts with a
 * `TAG:` line, so the lesson can be re-parsed from the partial buffer after every few tokens and each
 * completed block rendered immediately. The parser is tolerant of the common ways small models drift
 * (bold tags, bullets before tags, list items on separate lines, numbered answers).
 *
 * Interactive content is only emitted once it is complete: a quiz is included only when it has at least
 * two options and a resolvable answer that arrived on a finished line.
 */
object LessonMarkupParser {

    enum class Block(val writingLabel: String) {
        TITLE("Writing the title"),
        OVERVIEW("Writing the overview"),
        DIAGRAM("Drawing visual concept diagram"),
        KEY("Writing the key ideas"),
        FLOW("Drawing how it works"),
        PART("Mapping the main parts"),
        SECTION("Explaining the concepts"),
        EXAMPLE("Finding an everyday example"),
        TERM("Defining key terms"),
        QUIZ("Writing a knowledge check"),
        STEP("Writing detailed workflow"),
        CODE("Writing code example"),
        VS("Writing comparison"),
        TIMELINE("Mapping timeline milestones"),
        EQUATION("Formulating mathematical model"),
        TRACE("Visualizing algorithm execution"),
        WARNING("Highlighting key caution")
    }

    data class Result(
        val lesson: StructuredLesson,
        /** Block the model is currently writing (null once the stream is final). */
        val activeBlock: Block?,
        /** True when at least one recognised lesson tag was found. */
        val hasMarkup: Boolean,
        /** Number of quiz blocks started, including ones not yet complete. */
        val quizzesStarted: Int
    )

    private enum class QuizField { QUESTION, WHY, HINT }

    private val tagLine = Regex("""^[\s>*#_\-•]*([A-Za-z][A-Za-z _]{0,18}?)\s*\d{0,2}\s*[*_]*\s*:\s*[*_]*\s*(.*)$""")
    private val partialTag = Regex("""^[\s>*#_\-•]*[A-Z]{1,14}$""")
    private val optionLine = Regex("""^[\s*\-•]*\(?([A-Ha-h])\s*[).:]\s*(.+)$""")
    private val listMarker = Regex("""^\s*(?:[-*+•]|\d+[.)])\s+""")
    private val flowSeparator = Regex("""\s*(?:->|→|=>|⟶|\|)\s*|\s+>\s+""")

    private val tagAliases: Map<String, String> = mapOf(
        "TITLE" to "TITLE", "LESSONTITLE" to "TITLE",
        "OVERVIEW" to "OVERVIEW", "INTRO" to "OVERVIEW", "INTRODUCTION" to "OVERVIEW", "SUMMARY" to "OVERVIEW",
        "KEY" to "KEY", "KEYPOINT" to "KEY", "KEYIDEA" to "KEY", "KEYFACT" to "KEY", "POINT" to "KEY", "INSHORT" to "KEY",
        "FLOW" to "FLOW", "PROCESS" to "FLOW", "HOWITWORKS" to "FLOW",
        "PART" to "PART", "COMPONENT" to "PART", "PARTS" to "PART",
        "DIAGRAM" to "DIAGRAM", "SCHEMATIC" to "DIAGRAM", "VISUAL" to "DIAGRAM", "CONCEPTDIAGRAM" to "DIAGRAM",
        "DIAGRAMTYPE" to "DIAGRAMTYPE", "DTYPE" to "DIAGRAMTYPE",
        "DIAGRAMLEFT" to "DIAGRAMLEFT", "DLEFT" to "DIAGRAMLEFT", "LEFTLABEL" to "DIAGRAMLEFT",
        "DIAGRAMCENTER" to "DIAGRAMCENTER", "DCENTER" to "DIAGRAMCENTER", "SEGMENT" to "DIAGRAMCENTER",
        "DIAGRAMRIGHT" to "DIAGRAMRIGHT", "DRIGHT" to "DIAGRAMRIGHT", "RIGHTLABEL" to "DIAGRAMRIGHT",
        "SVG" to "SVG", "VECTOR" to "SVG",
        "MERMAID" to "MERMAID", "CHART" to "MERMAID",
        "SECTION" to "SECTION", "CONCEPT" to "SECTION",
        "EXAMPLE" to "EXAMPLE", "ANALOGY" to "EXAMPLE", "EVERYDAYEXAMPLE" to "EXAMPLE",
        "TERM" to "TERM", "GLOSSARY" to "TERM", "KEYTERM" to "TERM",
        "QUIZ" to "QUIZ", "QUESTION" to "QUIZ",
        "ANSWER" to "ANSWER", "CORRECT" to "ANSWER", "CORRECTANSWER" to "ANSWER",
        "WHY" to "WHY", "EXPLANATION" to "WHY", "REASON" to "WHY",
        "HINT" to "HINT", "CLUE" to "HINT",
        "STEP" to "STEP", "WORKFLOWSTEP" to "STEP", "DETAILEDSTEP" to "STEP", "STAGE" to "STEP",
        "CODE" to "CODE", "CODEEXAMPLE" to "CODE", "SNIPPET" to "CODE", "CODEBLOCK" to "CODE",
        "VS" to "VS", "COMPARE" to "VS", "COMPARISON" to "VS", "VERSUS" to "VS",
        "TIMELINE" to "TIMELINE", "MILESTONE" to "TIMELINE", "EVENT" to "TIMELINE", "HISTORY" to "TIMELINE",
        "EQUATION" to "EQUATION", "FORMULA" to "EQUATION", "MATH" to "EQUATION",
        "TRACE" to "TRACE", "ARRAY" to "TRACE", "ALGORITHM" to "TRACE",
        "WARNING" to "WARNING", "MISCONCEPTION" to "WARNING", "CAUTION" to "WARNING", "PITFALL" to "WARNING"
    )

    private class DiagramDraft(var title: String = "") {
        var type: String = "schematic"
        val leftLabels = mutableListOf<Pair<String, String?>>()
        val centerSegments = mutableListOf<DiagramSegment>()
        val rightLabels = mutableListOf<Pair<String, String?>>()
        val rawSvg = StringBuilder()
        val rawMermaid = StringBuilder()
    }

    private class QuizDraft {
        val question = StringBuilder()
        val options = mutableListOf<String>()
        var answerRaw: String? = null
        val why = StringBuilder()
        val hint = StringBuilder()
        var field = QuizField.QUESTION
    }

    private class SectionDraft(var heading: String) {
        val body = StringBuilder()
    }

    private class StepDraft(var title: String) {
        val description = StringBuilder()
    }

    private class CodeDraft(val language: String) {
        val codeLines = mutableListOf<String>()
    }

    /**
     * @param isFinal true once generation has finished. While streaming, the last (unterminated) line
     * is treated as partial: it can grow text on screen but cannot complete an interactive quiz.
     */
    fun parse(raw: String, topic: String, level: LearningLevel, isFinal: Boolean): Result {
        val lines = raw.replace("\r", "").split('\n')
        val lastIndex = lines.lastIndex
        val endsWithNewline = raw.endsWith("\n")

        var title = ""
        val overview = StringBuilder()
        val preamble = StringBuilder()
        val keyPoints = mutableListOf<String>()
        val flowSteps = mutableListOf<String>()
        val parts = mutableListOf<Pair<String, String>>()
        val sections = mutableListOf<SectionDraft>()
        val example = StringBuilder()
        val terms = mutableListOf<Pair<String, String>>()
        val quizzes = mutableListOf<QuizDraft>()
        val workflowStepDrafts = mutableListOf<StepDraft>()
        val codeDrafts = mutableListOf<CodeDraft>()
        val vsRows = mutableListOf<Triple<String, String, String>>()
        var vsHeaders: Pair<String, String>? = null
        var diagramDraft: DiagramDraft? = null
        val timelineEvents = mutableListOf<LessonTimelineEvent>()
        var equation: LessonEquation? = null
        var algorithmTrace: LessonAlgorithmTrace? = null
        var warning: String? = null
        val blockOrder = mutableListOf<String>()

        fun trackBlock(name: String) {
            if (!blockOrder.contains(name)) blockOrder.add(name)
        }

        var current: Block? = null
        var hasMarkup = false

        fun appendText(sb: StringBuilder, text: String) {
            if (text.isBlank()) return
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(text.trim())
        }

        fun addFlow(value: String) {
            value.split(flowSeparator)
                .map { cleanItem(it) }
                .filter { it.isNotBlank() }
                .forEach { flowSteps.add(it) }
        }

        for ((index, rawLine) in lines.withIndex()) {
            val line = rawLine.trimEnd()
            val trimmed = line.trim()
            val isPartialLine = !isFinal && index == lastIndex && !endsWithNewline
            if (trimmed.startsWith("```")) continue
            if (trimmed.isEmpty()) continue
            // A tag that is still being typed ("QUI") must not leak into the previous block.
            if (isPartialLine && partialTag.matches(trimmed)) continue

            // Options belong to the open quiz and are checked before generic tags ("A: ..." looks like a tag).
            val openQuiz = quizzes.lastOrNull()
            if (current == Block.QUIZ && openQuiz != null && openQuiz.answerRaw == null) {
                val opt = optionLine.find(trimmed)
                if (opt != null) {
                    if (!isPartialLine) openQuiz.options.add(Markdown.stripInline(opt.groupValues[2]).trim())
                    continue
                }
            }

            val tagMatch = tagLine.find(trimmed)
            val tag = tagMatch?.let { tagAliases[it.groupValues[1].uppercase().replace(" ", "").replace("_", "")] }
            if (tagMatch != null && tag != null) {
                val value = tagMatch.groupValues[2].trim().trim('*', '_').trim()
                when (tag) {
                    "TITLE" -> { current = Block.TITLE; title = Markdown.stripInline(value) }
                    "OVERVIEW" -> { current = Block.OVERVIEW; trackBlock("OVERVIEW"); appendText(overview, value) }
                    "KEY" -> { current = Block.KEY; trackBlock("KEY"); cleanItem(value).takeIf { it.isNotBlank() }?.let(keyPoints::add) }
                    "FLOW" -> { current = Block.FLOW; trackBlock("FLOW"); addFlow(value) }
                    "PART" -> { current = Block.PART; trackBlock("PART"); splitPair(value)?.let(parts::add) }
                    "SECTION" -> { current = Block.SECTION; trackBlock("SECTION"); sections.add(SectionDraft(Markdown.stripInline(value))) }
                    "EXAMPLE" -> { current = Block.EXAMPLE; trackBlock("EXAMPLE"); appendText(example, value) }
                    "TERM" -> { current = Block.TERM; trackBlock("TERM"); splitPair(value)?.let(terms::add) }
                    "QUIZ" -> {
                        current = Block.QUIZ
                        trackBlock("QUIZ")
                        quizzes.add(QuizDraft().also { appendText(it.question, value) })
                    }
                    "ANSWER", "WHY", "HINT" -> {
                        val quiz = quizzes.lastOrNull()
                        if (quiz == null) {
                            appendContinuation(current, trimmed, overview, preamble, keyPoints, sections, example)
                            continue
                        }
                        current = Block.QUIZ
                        when (tag) {
                            "ANSWER" -> if (!isPartialLine && value.isNotBlank()) quiz.answerRaw = value
                            "WHY" -> { quiz.field = QuizField.WHY; appendText(quiz.why, value) }
                            "HINT" -> { quiz.field = QuizField.HINT; appendText(quiz.hint, value) }
                        }
                    }
                    "STEP" -> {
                        current = Block.STEP
                        trackBlock("STEP")
                        val pipeIdx = value.indexOf('|')
                        val stepTitle = Markdown.stripInline(if (pipeIdx >= 0) value.substring(0, pipeIdx) else value).trim()
                        val stepDesc = if (pipeIdx >= 0) value.substring(pipeIdx + 1).trim() else ""
                        if (stepTitle.isNotBlank()) {
                            val draft = StepDraft(stepTitle)
                            if (stepDesc.isNotBlank()) draft.description.append(stepDesc)
                            workflowStepDrafts.add(draft)
                        }
                    }
                    "CODE" -> {
                        current = Block.CODE
                        trackBlock("CODE")
                        val lang = value.trim().lowercase().ifBlank { "code" }
                        codeDrafts.add(CodeDraft(lang))
                    }
                    "VS" -> {
                        current = Block.VS
                        trackBlock("VS")
                        parseVsLine(value, vsRows) { h -> if (vsHeaders == null) vsHeaders = h }
                    }
                    "TIMELINE" -> {
                        current = Block.TIMELINE
                        trackBlock("TIMELINE")
                        if (!isPartialLine) parseTimelineLine(value)?.let { timelineEvents.add(it) }
                    }
                    "EQUATION" -> {
                        current = Block.EQUATION
                        trackBlock("EQUATION")
                        if (!isPartialLine) parseEquationLine(value)?.let { equation = it }
                    }
                    "TRACE" -> {
                        current = Block.TRACE
                        trackBlock("TRACE")
                        if (!isPartialLine) parseTraceLine(value)?.let { algorithmTrace = it }
                    }
                    "WARNING" -> {
                        current = Block.WARNING
                        trackBlock("WARNING")
                        if (!isPartialLine) warning = value
                    }
                    "DIAGRAM" -> {
                        current = Block.DIAGRAM
                        trackBlock("DIAGRAM")
                        val draft = diagramDraft ?: DiagramDraft(value.ifBlank { "Visual Concept Diagram" }).also { diagramDraft = it }
                        if (value.isNotBlank()) draft.title = value
                    }
                    "DIAGRAMTYPE" -> {
                        current = Block.DIAGRAM
                        trackBlock("DIAGRAM")
                        diagramDraft?.type = value.lowercase().trim()
                    }
                    "DIAGRAMLEFT" -> {
                        current = Block.DIAGRAM
                        trackBlock("DIAGRAM")
                        val draft = diagramDraft ?: DiagramDraft("Visual Concept Diagram").also { diagramDraft = it }
                        parseDiagramLabel(value)?.let { draft.leftLabels.add(it) }
                    }
                    "DIAGRAMCENTER" -> {
                        current = Block.DIAGRAM
                        trackBlock("DIAGRAM")
                        val draft = diagramDraft ?: DiagramDraft("Visual Concept Diagram").also { diagramDraft = it }
                        parseDiagramSegment(value)?.let { draft.centerSegments.add(it) }
                    }
                    "DIAGRAMRIGHT" -> {
                        current = Block.DIAGRAM
                        trackBlock("DIAGRAM")
                        val draft = diagramDraft ?: DiagramDraft("Visual Concept Diagram").also { diagramDraft = it }
                        parseDiagramLabel(value)?.let { draft.rightLabels.add(it) }
                    }
                    "SVG" -> {
                        current = Block.DIAGRAM
                        trackBlock("DIAGRAM")
                        val draft = diagramDraft ?: DiagramDraft("Vector Graphic").also { diagramDraft = it }
                        if (value.isNotBlank()) draft.rawSvg.append(value).append('\n')
                    }
                    "MERMAID" -> {
                        current = Block.DIAGRAM
                        trackBlock("DIAGRAM")
                        val draft = diagramDraft ?: DiagramDraft("Flowchart Diagram").also { diagramDraft = it }
                        if (value.isNotBlank()) draft.rawMermaid.append(value).append('\n')
                    }
                }
                if (tag != "ANSWER" && tag != "WHY" && tag != "HINT") hasMarkup = true
                continue
            }

            // Continuation line for the current block.
            when (current) {
                Block.KEY -> cleanItem(trimmed).takeIf { it.isNotBlank() }?.let(keyPoints::add)
                Block.FLOW -> addFlow(trimmed)
                Block.PART -> splitPair(trimmed.replace(listMarker, ""))?.let(parts::add)
                Block.TERM -> splitPair(trimmed.replace(listMarker, ""))?.let(terms::add)
                Block.TIMELINE -> parseTimelineLine(trimmed)?.let { timelineEvents.add(it) }
                Block.EQUATION -> if (equation == null) parseEquationLine(trimmed)?.let { equation = it }
                Block.TRACE -> if (algorithmTrace == null) parseTraceLine(trimmed)?.let { algorithmTrace = it }
                Block.WARNING -> if (warning == null) warning = trimmed else warning += " " + trimmed
                Block.QUIZ -> {
                    val quiz = quizzes.lastOrNull() ?: continue
                    when (quiz.field) {
                        QuizField.QUESTION -> when {
                            // Unlettered bullet options ("- Option") once the question is written.
                            quiz.answerRaw == null && quiz.question.isNotBlank() && listMarker.containsMatchIn(trimmed) ->
                                if (!isPartialLine) quiz.options.add(Markdown.stripInline(cleanItem(trimmed)))
                            quiz.options.isEmpty() -> appendText(quiz.question, trimmed)
                        }
                        QuizField.WHY -> appendText(quiz.why, trimmed)
                        QuizField.HINT -> appendText(quiz.hint, trimmed)
                    }
                }
                Block.STEP -> {
                    val draft = workflowStepDrafts.lastOrNull() ?: continue
                    if (trimmed.isNotBlank()) {
                        if (draft.description.isNotEmpty()) draft.description.append('\n')
                        draft.description.append(trimmed)
                    }
                }
                Block.CODE -> {
                    // CODE continuation: preserve raw indentation for code
                    val draft = codeDrafts.lastOrNull() ?: continue
                    if (!isPartialLine || trimmed.isNotBlank()) draft.codeLines.add(rawLine)
                }
                Block.VS -> {
                    parseVsLine(trimmed, vsRows) { h -> if (vsHeaders == null) vsHeaders = h }
                }
                Block.DIAGRAM -> {
                    val draft = diagramDraft ?: continue
                    when {
                        trimmed.startsWith("<svg", ignoreCase = true) || draft.rawSvg.isNotEmpty() -> {
                            draft.rawSvg.append(rawLine).append('\n')
                        }
                        trimmed.startsWith("graph ", ignoreCase = true) || trimmed.startsWith("flowchart ", ignoreCase = true) ||
                        trimmed.startsWith("sequenceDiagram", ignoreCase = true) || draft.rawMermaid.isNotEmpty() -> {
                            draft.rawMermaid.append(rawLine).append('\n')
                        }
                        trimmed.startsWith("LEFT:", ignoreCase = true) || trimmed.startsWith("L:", ignoreCase = true) -> {
                            val v = trimmed.substringAfter(':').trim()
                            parseDiagramLabel(v)?.let { draft.leftLabels.add(it) }
                        }
                        trimmed.startsWith("CENTER:", ignoreCase = true) || trimmed.startsWith("C:", ignoreCase = true) -> {
                            val v = trimmed.substringAfter(':').trim()
                            parseDiagramSegment(v)?.let { draft.centerSegments.add(it) }
                        }
                        trimmed.startsWith("RIGHT:", ignoreCase = true) || trimmed.startsWith("R:", ignoreCase = true) -> {
                            val v = trimmed.substringAfter(':').trim()
                            parseDiagramLabel(v)?.let { draft.rightLabels.add(it) }
                        }
                        else -> Unit
                    }
                }
                else -> appendContinuation(current, line, overview, preamble, keyPoints, sections, example)
            }
        }

        val builtSections = sections.mapNotNull { draft ->
            val body = draft.body.toString().trim()
            when {
                body.isNotBlank() -> LessonSection(draft.heading.ifBlank { "Key idea" }, body)
                // A heading-only section whose "heading" is really a paragraph.
                draft.heading.length > 80 -> LessonSection("Key idea", draft.heading)
                else -> null
            }
        }

        val builtQuizzes = quizzes.mapNotNull { it.toQuiz() }
        // Text before the first tag is usually chatter ("Sure! Here is your lesson"); only use it without markup.
        val overviewText = overview.toString().trim().ifBlank { if (hasMarkup) "" else preamble.toString().trim() }

        val builtWorkflowSteps = workflowStepDrafts
            .filter { it.title.isNotBlank() }
            .take(8)
            .map { LessonWorkflowStep(it.title, it.description.toString().trim()) }

        val builtCodeExamples = codeDrafts
            .filter { it.codeLines.isNotEmpty() }
            .take(3)
            .map { draft ->
                val rawCode = draft.codeLines.joinToString("\n")
                // Detect and strip common fenced-code-block lines the model may emit
                val stripped = rawCode.lines()
                    .filterNot { it.trim().startsWith("```") }
                    .joinToString("\n")
                LessonCodeExample(draft.language, stripped.trimIndent().trim())
            }
            .filter { it.code.isNotBlank() }

        val builtCompareRows = vsRows
            .filter { it.first.isNotBlank() && (it.second.isNotBlank() || it.third.isNotBlank()) }
            .distinctBy { it.first.lowercase() }
            .take(8)
            .map { LessonCompareRow(it.first, it.second, it.third) }

        val builtDiagram: LessonDiagram? = when {
            diagramDraft != null && (diagramDraft.leftLabels.isNotEmpty() || diagramDraft.centerSegments.isNotEmpty() || diagramDraft.rightLabels.isNotEmpty()) -> {
                val detectedType = detectDiagramType(topic, diagramDraft.title, diagramDraft.type)
                LessonDiagram(
                    title = diagramDraft.title.ifBlank { "$topic Structure" },
                    type = detectedType,
                    leftLabels = diagramDraft.leftLabels,
                    centerSegments = diagramDraft.centerSegments,
                    rightLabels = diagramDraft.rightLabels,
                    rawSvg = diagramDraft.rawSvg.toString().trim().ifBlank { null },
                    rawMermaid = diagramDraft.rawMermaid.toString().trim().ifBlank { null }
                )
            }
            diagramDraft != null && diagramDraft.rawSvg.isNotBlank() -> {
                LessonDiagram(
                    title = diagramDraft.title.ifBlank { "Vector Graphic" },
                    type = "svg",
                    rawSvg = diagramDraft.rawSvg.toString().trim()
                )
            }
            diagramDraft != null && diagramDraft.rawMermaid.isNotBlank() -> {
                LessonDiagram(
                    title = diagramDraft.title.ifBlank { "Flowchart Diagram" },
                    type = "mermaid",
                    rawMermaid = diagramDraft.rawMermaid.toString().trim()
                )
            }
            parts.size >= 2 -> {
                deriveDiagramFromParts(topic, parts)
            }
            else -> null
        }

        val dynamicSections = mutableListOf<DynamicLessonSection>()
        val addedTags = mutableSetOf<String>()

        for (b in blockOrder) {
            when (b) {
                "OVERVIEW" -> if (overviewText.isNotBlank() && addedTags.add("OVERVIEW")) {
                    dynamicSections.add(DynamicLessonSection.Overview(overviewText))
                }
                "DIAGRAM" -> if (builtDiagram != null && addedTags.add("DIAGRAM")) {
                    dynamicSections.add(DynamicLessonSection.Diagram(builtDiagram))
                }
                "KEY" -> if (keyPoints.isNotEmpty() && addedTags.add("KEY")) {
                    dynamicSections.add(DynamicLessonSection.KeyPoints(points = keyPoints.distinctBy { it.lowercase() }))
                }
                "STEP" -> if (builtWorkflowSteps.isNotEmpty() && addedTags.add("STEP")) {
                    dynamicSections.add(DynamicLessonSection.WorkflowSteps(steps = builtWorkflowSteps))
                }
                "FLOW" -> if (flowSteps.isNotEmpty() && builtWorkflowSteps.isEmpty() && addedTags.add("FLOW")) {
                    dynamicSections.add(DynamicLessonSection.Flow(steps = flowSteps.take(8)))
                }
                "PART" -> if (parts.isNotEmpty() && builtDiagram == null && addedTags.add("PART")) {
                    dynamicSections.add(DynamicLessonSection.Parts(parts = parts.distinctBy { it.first.lowercase() }.take(8).map { LessonPart(it.first, it.second) }))
                }
                "SECTION" -> if (builtSections.isNotEmpty() && addedTags.add("SECTION")) {
                    builtSections.forEachIndexed { i, s ->
                        dynamicSections.add(DynamicLessonSection.ConceptCard(i, s.heading, s.content, s.callout))
                    }
                }
                "EXAMPLE" -> if (example.isNotBlank() && addedTags.add("EXAMPLE")) {
                    dynamicSections.add(DynamicLessonSection.Example(text = example.toString().trim()))
                }
                "TIMELINE" -> if (timelineEvents.isNotEmpty() && addedTags.add("TIMELINE")) {
                    dynamicSections.add(DynamicLessonSection.Timeline(events = timelineEvents))
                }
                "EQUATION" -> if (equation != null && addedTags.add("EQUATION")) {
                    dynamicSections.add(DynamicLessonSection.Equation(equation = equation))
                }
                "TRACE" -> if (algorithmTrace != null && addedTags.add("TRACE")) {
                    dynamicSections.add(DynamicLessonSection.AlgorithmTrace(trace = algorithmTrace))
                }
                "WARNING" -> if (!warning.isNullOrBlank() && addedTags.add("WARNING")) {
                    dynamicSections.add(DynamicLessonSection.Warning(text = warning))
                }
                "CODE" -> if (builtCodeExamples.isNotEmpty() && addedTags.add("CODE")) {
                    builtCodeExamples.forEach { dynamicSections.add(DynamicLessonSection.Code(it)) }
                }
                "TERM" -> if (terms.isNotEmpty() && addedTags.add("TERM")) {
                    dynamicSections.add(DynamicLessonSection.Terms(terms = terms.distinctBy { it.first.lowercase() }.take(8).map { LessonTerm(it.first, it.second) }))
                }
                "VS" -> if (builtCompareRows.isNotEmpty() && addedTags.add("VS")) {
                    dynamicSections.add(DynamicLessonSection.Compare(headers = vsHeaders, rows = builtCompareRows))
                }
                "QUIZ" -> if (builtQuizzes.isNotEmpty() && addedTags.add("QUIZ")) {
                    dynamicSections.add(DynamicLessonSection.Quiz(quizzes = builtQuizzes))
                }
            }
        }

        // Safety fallback: ensure diagram is rendered if derived or parsed but not explicitly sequenced
        if (builtDiagram != null && addedTags.add("DIAGRAM")) {
            val insertIdx = if (dynamicSections.firstOrNull() is DynamicLessonSection.Overview) 1 else 0
            dynamicSections.add(insertIdx.coerceAtMost(dynamicSections.size), DynamicLessonSection.Diagram(builtDiagram))
        }

        val lesson = StructuredLesson(
            topic = topic,
            level = level,
            title = title.ifBlank { if (isFinal) topic else "" },
            overview = overviewText,
            sections = builtSections,
            practicalExample = example.toString().trim(),
            quizzes = builtQuizzes,
            keyPoints = keyPoints.distinctBy { it.lowercase() },
            flowSteps = flowSteps.take(8),
            parts = parts.distinctBy { it.first.lowercase() }.take(8).map { LessonPart(it.first, it.second) },
            terms = terms.distinctBy { it.first.lowercase() }.take(8).map { LessonTerm(it.first, it.second) },
            workflowSteps = builtWorkflowSteps,
            codeExamples = builtCodeExamples,
            compareRows = builtCompareRows,
            compareHeaders = if (builtCompareRows.isNotEmpty()) vsHeaders else null,
            diagram = builtDiagram,
            timelineEvents = timelineEvents,
            equation = equation,
            algorithmTrace = algorithmTrace,
            warning = warning,
            dynamicSections = dynamicSections
        )

        return Result(
            lesson = lesson,
            activeBlock = if (isFinal) null else current,
            hasMarkup = hasMarkup,
            quizzesStarted = quizzes.size
        )
    }

    private fun parseTimelineLine(raw: String): LessonTimelineEvent? {
        val clean = raw.trim().trim('*', '_').trim()
        if (clean.isBlank()) return null
        val parts = clean.split("|").map { it.trim() }
        return when {
            parts.size >= 3 -> LessonTimelineEvent(parts[0], parts[1], parts.drop(2).joinToString(" | "))
            parts.size == 2 -> LessonTimelineEvent(parts[0], parts[1], "")
            parts.size == 1 && parts[0].isNotBlank() -> LessonTimelineEvent("", parts[0], "")
            else -> null
        }
    }

    private fun parseEquationLine(raw: String): LessonEquation? {
        val clean = raw.trim().trim('*', '_').trim()
        if (clean.isBlank()) return null
        val parts = clean.split("|").map { it.trim() }
        val formula = parts.getOrNull(0) ?: ""
        val explanation = parts.getOrNull(1) ?: ""
        return if (formula.isNotBlank()) LessonEquation(formula = formula, explanation = explanation) else null
    }

    private fun parseTraceLine(raw: String): LessonAlgorithmTrace? {
        val clean = raw.trim().trim('*', '_').trim()
        if (clean.isBlank()) return null
        val parts = clean.split("|").map { it.trim() }
        val elementsStr = parts.getOrNull(0) ?: ""
        val pointersStr = parts.getOrNull(1) ?: ""
        val desc = parts.getOrNull(2) ?: ""
        val elements = elementsStr.split(Regex("[, ]+")).map { it.trim().trim('[', ']', ',') }.filter { it.isNotBlank() }
        if (elements.isEmpty()) return null
        val pointers = mutableMapOf<String, Int>()
        Regex("""([A-Za-z_]+)\s*[:=]\s*(\d+)""").findAll(pointersStr).forEach { match ->
            val name = match.groupValues[1]
            val idx = match.groupValues[2].toIntOrNull()
            if (idx != null) pointers[name] = idx
        }
        return LessonAlgorithmTrace(
            title = "Algorithm Execution Trace",
            elements = elements,
            pointers = pointers,
            stepDescription = desc
        )
    }

    private fun appendContinuation(
        current: Block?,
        line: String,
        overview: StringBuilder,
        preamble: StringBuilder,
        keyPoints: MutableList<String>,
        sections: MutableList<SectionDraft>,
        example: StringBuilder
    ) {
        val target = when (current) {
            null -> preamble
            Block.OVERVIEW, Block.TITLE -> overview
            Block.SECTION -> sections.lastOrNull()?.body ?: overview
            Block.EXAMPLE -> example
            Block.KEY -> { cleanItem(line).takeIf { it.isNotBlank() }?.let(keyPoints::add); return }
            else -> return
        }
        if (target.isNotEmpty()) target.append('\n')
        target.append(line.trimEnd())
    }

    private fun cleanItem(text: String): String =
        text.replace(listMarker, "").trim().trim('*', '_').trim()

    /** Splits "name = meaning" (also accepts – — - and ":" separators). */
    private fun splitPair(text: String): Pair<String, String>? {
        val clean = text.trim()
        if (clean.isBlank()) return null
        val separators = listOf(" = ", "=", " – ", " — ", " - ", ": ")
        for (sep in separators) {
            val i = clean.indexOf(sep)
            if (i > 0) {
                val name = Markdown.stripInline(clean.substring(0, i)).trim()
                val meaning = clean.substring(i + sep.length).trim()
                if (name.isNotBlank() && name.length <= 60) return name to meaning
            }
        }
        return Markdown.stripInline(clean) to ""
    }

    private fun QuizDraft.toQuiz(): LessonQuiz? {
        val q = question.toString().trim()
        // Not de-duplicated: removing an option would shift the letter the answer refers to.
        val opts = options.filter { it.isNotBlank() }
        if (q.isBlank() || opts.size < 2) return null
        val index = resolveAnswer(answerRaw ?: return null, opts) ?: return null
        return LessonQuiz(
            question = q,
            options = opts,
            correctOptionIndex = index,
            explanation = why.toString().trim(),
            hint = hint.toString().trim().ifBlank { null }
        )
    }

    /** Parses one VS line into rows or headers. */
    private fun parseVsLine(
        value: String,
        rows: MutableList<Triple<String, String, String>>,
        onHeader: (Pair<String, String>) -> Unit
    ) {
        val parts = value.split("|").map { it.trim() }
        when {
            parts.size >= 3 -> {
                val label = parts[0]
                val left = parts[1]
                val right = parts.drop(2).joinToString(" | ")
                if (label.isBlank()) {
                    if (left.isNotBlank() || right.isNotBlank()) onHeader(left to right)
                } else {
                    rows.add(Triple(label, left, right))
                }
            }
            parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank() -> {
                // "Left | Right" with no label → treat as column headers
                onHeader(parts[0] to parts[1])
            }
        }
    }

    /** Resolves "B", "B) text", "(b)", "Option B", "2" (1-based) or the option text itself. Null if unresolvable. */
    internal fun resolveAnswer(raw: String, options: List<String>): Int? {
        val t = Markdown.stripInline(raw).trim().trim('.', ' ')
            .replace(Regex("""^(?:option|answer)\s+""", RegexOption.IGNORE_CASE), "")
        if (t.isEmpty()) return null

        options.indexOfFirst { it.equals(t, ignoreCase = true) }.takeIf { it >= 0 }?.let { return it }

        Regex("""^\(?([A-Ha-h])\)?(?:[).:]|$)""").find(t)?.let { m ->
            val idx = m.groupValues[1].uppercase()[0] - 'A'
            return idx.takeIf { it in options.indices }
        }
        // "B Some option text" — trust the letter only when the text agrees with that option.
        Regex("""^([A-Ha-h])\s+(.+)$""").find(t)?.let { m ->
            val idx = m.groupValues[1].uppercase()[0] - 'A'
            val rest = m.groupValues[2]
            if (idx in options.indices && options[idx].contains(rest, ignoreCase = true)) return idx
        }
        t.toIntOrNull()?.let { n -> return (n - 1).takeIf { it in options.indices } }

        val contained = options.indices.filter { t.contains(options[it], ignoreCase = true) }
        return contained.singleOrNull()
    }

    private fun parseDiagramLabel(raw: String): Pair<String, String?>? {
        val clean = raw.trim().trim('*', '_').trim()
        if (clean.isBlank()) return null
        val pipeIdx = clean.indexOf('|')
        return if (pipeIdx >= 0) {
            val label = clean.substring(0, pipeIdx).trim()
            val desc = clean.substring(pipeIdx + 1).trim().ifBlank { null }
            if (label.isNotBlank()) label to desc else null
        } else {
            clean to null
        }
    }

    private fun parseDiagramSegment(raw: String): DiagramSegment? {
        val clean = raw.trim().trim('*', '_').trim()
        if (clean.isBlank()) return null
        val parts = clean.split('|').map { it.trim() }
        val label = parts.getOrNull(0)?.ifBlank { null } ?: return null
        val color = parts.getOrNull(1)?.ifBlank { "orange" } ?: "orange"
        val desc = parts.getOrNull(2) ?: ""
        return DiagramSegment(label, color, desc)
    }

    internal fun detectDiagramType(topic: String, title: String = "", explicitType: String? = null): String {
        val cleanExplicit = explicitType?.lowercase()?.trim()
        val combined = "$topic $title".lowercase()

        // If the topic or title is definitively mechanical/aerospace/engine, prefer "engine"
        if (combined.contains("jet") || combined.contains("engine") || combined.contains("rocket") ||
            combined.contains("turbine") || combined.contains("propulsion") || combined.contains("motor") ||
            combined.contains("exhaust") || combined.contains("thrust")) {
            return "engine"
        }

        // If the topic is definitively electrical/battery, prefer "battery"
        if (combined.contains("battery") || combined.contains("cell") || combined.contains("capacitor") ||
            combined.contains("galvanic") || combined.contains("accumulator")) {
            return "battery"
        }

        // If the topic is definitively microprocessor/cpu, prefer "cpu"
        if (combined.contains("cpu") || combined.contains("processor") || combined.contains("chip") ||
            combined.contains("alu") || combined.contains("microcontroller") || combined.contains("hardware") ||
            combined.contains("motherboard") || combined.contains("ram")) {
            return "cpu"
        }

        // If the topic is definitively network, prefer "network"
        if (combined.contains("network") || combined.contains("tcp") || combined.contains("ip") ||
            combined.contains("protocol") || combined.contains("packet") || combined.contains("router") ||
            combined.contains("internet") || combined.contains("gps") || combined.contains("satellite") ||
            combined.contains("http") || combined.contains("dns")) {
            return "network"
        }

        if (!cleanExplicit.isNullOrBlank() && cleanExplicit != "schematic" && cleanExplicit != "general" && cleanExplicit != "cylinder") {
            return cleanExplicit
        }

        return when {
            combined.contains("photosynthesis") || combined.contains("cycle") || combined.contains("metabolism") ||
                combined.contains("reactor") || combined.contains("respiration") || combined.contains("chloroplast") ||
                combined.contains("plant") || combined.contains("carbon") -> "cycle"
            combined.contains(" vs ") || combined.contains("versus") || combined.contains("difference") -> "comparison"
            combined.contains("layer") || combined.contains("osi") || combined.contains("stack") || combined.contains("strata") -> "layers"
            else -> "schematic"
        }
    }

    private fun deriveDiagramFromParts(topic: String, parts: List<Pair<String, String>>): LessonDiagram? {
        if (parts.size < 2) return null
        val detectedType = detectDiagramType(topic, "", null)
        val leftLabels = mutableListOf<Pair<String, String?>>()
        val centerSegments = mutableListOf<DiagramSegment>()
        val rightLabels = mutableListOf<Pair<String, String?>>()

        when (detectedType) {
            "battery" -> {
                val topKeywords = listOf("positive", "(+)", "+", "anode", "top", "input", "source", "surface", "start")
                val bottomKeywords = listOf("negative", "(-)", "-", "cathode", "bottom", "ground", "deep", "core", "output", "end")

                val explicitTop = parts.firstOrNull { p -> p.first.contains("positive", true) || p.first.contains("(+)") || p.first.contains("anode", true) }
                val explicitBottom = parts.firstOrNull { p -> p.first.contains("negative", true) || p.first.contains("(-)") || p.first.contains("cathode", true) }

                val topPart = explicitTop ?: parts.firstOrNull { p -> topKeywords.any { p.first.contains(it, ignoreCase = true) } }
                val bottomPart = explicitBottom ?: parts.firstOrNull { p -> bottomKeywords.any { p.first.contains(it, ignoreCase = true) } && p != topPart }

                if (topPart != null) {
                    val detail = if (topPart.second.isNotBlank() && topPart.second.length <= 35) topPart.second else null
                    leftLabels.add(topPart.first to detail)
                }
                if (bottomPart != null) {
                    val detail = if (bottomPart.second.isNotBlank() && bottomPart.second.length <= 35) bottomPart.second else null
                    leftLabels.add(bottomPart.first to detail)
                }

                val middleParts = parts.filter { it != topPart && it != bottomPart }
                val segmentsSource = if (middleParts.isNotEmpty()) middleParts else parts

                segmentsSource.take(4).forEachIndexed { idx, part ->
                    val color = if (idx == 0) "orange" else "blue"
                    centerSegments.add(DiagramSegment(label = part.first, color = color, description = part.second))
                    rightLabels.add(part.first to part.second.ifBlank { null })
                }

                if (leftLabels.isEmpty()) {
                    leftLabels.add("Positive (+)" to "Terminal")
                    leftLabels.add("Negative (-)" to "Terminal")
                }
            }
            "engine" -> {
                for ((name, role) in parts) {
                    val lower = name.lowercase()
                    when {
                        lower.contains("intake") || lower.contains("inlet") || lower.contains("fan") -> {
                            leftLabels.add(name to role.ifBlank { null })
                            centerSegments.add(DiagramSegment(name, "cyan", role))
                        }
                        lower.contains("compress") || lower.contains("spool") || lower.contains("blade") -> {
                            leftLabels.add(name to role.ifBlank { null })
                            centerSegments.add(DiagramSegment(name, "blue", role))
                        }
                        lower.contains("combust") || lower.contains("burner") || lower.contains("ignit") || lower.contains("fuel") -> {
                            centerSegments.add(DiagramSegment(name, "red", role))
                            rightLabels.add(name to role.ifBlank { null })
                        }
                        lower.contains("turbin") || lower.contains("nozzle") || lower.contains("exhaust") || lower.contains("thrust") -> {
                            rightLabels.add(name to role.ifBlank { null })
                            centerSegments.add(DiagramSegment(name, "purple", role))
                        }
                        else -> {
                            if (leftLabels.size <= rightLabels.size) leftLabels.add(name to role.ifBlank { null })
                            else rightLabels.add(name to role.ifBlank { null })
                            centerSegments.add(DiagramSegment(name, "teal", role))
                        }
                    }
                }
                if (leftLabels.isEmpty()) leftLabels.add("Air Intake" to "Atmospheric air inlet")
                if (rightLabels.isEmpty()) rightLabels.add("Thrust" to "High-velocity exhaust output")
            }
            "cpu" -> {
                for ((name, role) in parts) {
                    val lower = name.lowercase()
                    when {
                        lower.contains("control") || lower.contains("decode") || lower.contains("fetch") -> {
                            leftLabels.add(name to role.ifBlank { null })
                            centerSegments.add(DiagramSegment(name, "blue", role))
                        }
                        lower.contains("alu") || lower.contains("arithmetic") || lower.contains("logic") -> {
                            leftLabels.add(name to role.ifBlank { null })
                            centerSegments.add(DiagramSegment(name, "green", role))
                        }
                        lower.contains("register") || lower.contains("cache") || lower.contains("memory") -> {
                            rightLabels.add(name to role.ifBlank { null })
                            centerSegments.add(DiagramSegment(name, "purple", role))
                        }
                        else -> {
                            rightLabels.add(name to role.ifBlank { null })
                            centerSegments.add(DiagramSegment(name, "amber", role))
                        }
                    }
                }
                if (leftLabels.isEmpty()) leftLabels.add("Control Unit" to "Instruction manager")
                if (rightLabels.isEmpty()) rightLabels.add("ALU & Registers" to "Compute execution")
            }
            "network" -> {
                for ((name, role) in parts) {
                    val lower = name.lowercase()
                    when {
                        lower.contains("client") || lower.contains("sender") || lower.contains("user") || lower.contains("device") -> {
                            leftLabels.add(name to role.ifBlank { null })
                        }
                        lower.contains("packet") || lower.contains("router") || lower.contains("ip") || lower.contains("tcp") -> {
                            centerSegments.add(DiagramSegment(name, "indigo", role))
                        }
                        else -> {
                            rightLabels.add(name to role.ifBlank { null })
                        }
                    }
                }
                if (leftLabels.isEmpty()) leftLabels.add("Client" to "Transmission origin")
                if (rightLabels.isEmpty()) rightLabels.add("Server" to "Transmission destination")
                if (centerSegments.isEmpty()) centerSegments.add(DiagramSegment("Packet Routing", "indigo", "Data packets"))
            }
            "cycle" -> {
                for ((name, role) in parts) {
                    val lower = name.lowercase()
                    when {
                        lower.contains("sun") || lower.contains("light") || lower.contains("water") || lower.contains("co2") -> {
                            leftLabels.add(name to role.ifBlank { null })
                        }
                        lower.contains("chloroplast") || lower.contains("cell") || lower.contains("matrix") -> {
                            centerSegments.add(DiagramSegment(name, "green", role))
                        }
                        else -> {
                            rightLabels.add(name to role.ifBlank { null })
                        }
                    }
                }
                if (leftLabels.isEmpty()) leftLabels.add("Inputs" to "Energy & raw materials")
                if (rightLabels.isEmpty()) rightLabels.add("Outputs" to "Synthesized energy & products")
                if (centerSegments.isEmpty()) centerSegments.add(DiagramSegment("Catalytic Core", "green", "Transformation"))
            }
            else -> {
                val half = (parts.size + 1) / 2
                parts.take(half).forEach { leftLabels.add(it.first to it.second.ifBlank { null }) }
                parts.drop(half).forEach { rightLabels.add(it.first to it.second.ifBlank { null }) }
                val defaultColors = listOf("orange", "blue", "teal", "purple", "amber")
                parts.take(4).forEachIndexed { i, p ->
                    centerSegments.add(DiagramSegment(p.first, defaultColors[i % defaultColors.size], p.second))
                }
            }
        }

        return LessonDiagram(
            title = "$topic Anatomy & Mechanism",
            type = detectedType,
            leftLabels = leftLabels,
            centerSegments = centerSegments,
            rightLabels = rightLabels
        )
    }
}
