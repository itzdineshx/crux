package com.openfield.app

import com.openfield.app.feature.ai.mode.LearningLevel
import com.openfield.app.feature.ai.mode.LessonMarkupParser
import com.openfield.app.feature.ai.mode.OutputValidator
import com.openfield.app.feature.ai.mode.PromptBuilder
import com.openfield.app.feature.ai.mode.QuizProgress
import com.openfield.app.feature.ai.mode.StructuredOutputParser
import com.openfield.app.feature.ai.mode.ValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonMarkupParserTest {

    private val photosynthesis = """
TITLE: How Plants Make Food
OVERVIEW: Photosynthesis is how plants turn light into chemical energy. It feeds almost all life on Earth.
KEY: Plants capture sunlight with chlorophyll.
KEY: Water and carbon dioxide are the raw materials.
KEY: Glucose and oxygen are the products.
FLOW: Light is absorbed -> Water is split -> CO2 is fixed -> Glucose is made
PART: Chloroplast = where photosynthesis happens
PART: Stomata = pores that let CO2 in
SECTION: Capturing light
Chlorophyll absorbs red and blue light and reflects green.
SECTION: Making sugar
The Calvin cycle uses energy to build glucose from CO2.
EXAMPLE: A solar panel charging a battery is like a leaf storing sunlight as sugar.
TERM: Chlorophyll = green pigment that absorbs light
TERM: Glucose = a simple sugar plants use for energy
QUIZ: What gas do plants release during photosynthesis?
A) Carbon dioxide
B) Oxygen
C) Nitrogen
D) Methane
ANSWER: B
WHY: Water is split and oxygen is released as a by-product.
HINT: It is the gas we breathe in.
QUIZ: Where does photosynthesis happen?
A) Mitochondria
B) Nucleus
C) Chloroplast
ANSWER: C
WHY: Chloroplasts contain chlorophyll.
HINT: Look at the main parts above.
""".trimIndent() + "\n"

    @Test
    fun wellFormedLesson_parsesEveryBlock() {
        val result = LessonMarkupParser.parse(photosynthesis, "Photosynthesis", LearningLevel.BEGINNER, isFinal = true)
        val lesson = result.lesson

        assertTrue(result.hasMarkup)
        assertNull(result.activeBlock)
        assertEquals("How Plants Make Food", lesson.title)
        assertTrue(lesson.overview.startsWith("Photosynthesis is how"))
        assertEquals(3, lesson.keyPoints.size)
        assertEquals(listOf("Light is absorbed", "Water is split", "CO2 is fixed", "Glucose is made"), lesson.flowSteps)
        assertEquals("Chloroplast", lesson.parts[0].name)
        assertEquals("pores that let CO2 in", lesson.parts[1].role)
        assertEquals(2, lesson.sections.size)
        assertEquals("Making sugar", lesson.sections[1].heading)
        assertTrue(lesson.practicalExample.contains("solar panel"))
        assertEquals("Glucose", lesson.terms[1].term)

        assertEquals(2, lesson.quizzes.size)
        assertEquals(1, lesson.quizzes[0].correctOptionIndex)
        assertEquals("It is the gas we breathe in.", lesson.quizzes[0].hint)
        assertEquals(3, lesson.quizzes[1].options.size)
        assertEquals(2, lesson.quizzes[1].correctOptionIndex)

        assertTrue(OutputValidator.validateStructuredLesson(lesson) is ValidationResult.Success)
    }

    @Test
    fun streaming_blocksAppearProgressivelyAndQuizOnlyWhenComplete() {
        // Cut right after the overview line: title + overview visible, model is writing.
        val afterOverview = photosynthesis.substring(0, photosynthesis.indexOf("KEY:"))
        val early = LessonMarkupParser.parse(afterOverview, "Photosynthesis", LearningLevel.BEGINNER, isFinal = false)
        assertEquals("How Plants Make Food", early.lesson.title)
        assertTrue(early.lesson.overview.isNotBlank())
        assertTrue(early.lesson.keyPoints.isEmpty())
        assertEquals(LessonMarkupParser.Block.OVERVIEW, early.activeBlock)

        // Cut in the middle of the first quiz's options: the quiz must not be interactive yet.
        val midQuiz = photosynthesis.substring(0, photosynthesis.indexOf("C) Nitrogen"))
        val mid = LessonMarkupParser.parse(midQuiz, "Photosynthesis", LearningLevel.BEGINNER, isFinal = false)
        assertTrue(mid.lesson.quizzes.isEmpty())
        assertEquals(1, mid.quizzesStarted)
        assertEquals(LessonMarkupParser.Block.QUIZ, mid.activeBlock)
        assertEquals(4, mid.lesson.flowSteps.size)

        // ANSWER line still being typed (no newline yet) → still not interactive.
        val answerTyping = photosynthesis.substring(0, photosynthesis.indexOf("ANSWER: B") + "ANSWER: B".length)
        assertTrue(LessonMarkupParser.parse(answerTyping, "P", LearningLevel.BEGINNER, isFinal = false).lesson.quizzes.isEmpty())

        // Once the ANSWER line is finished the first quiz becomes available.
        val answered = photosynthesis.substring(0, photosynthesis.indexOf("WHY: Water"))
        assertEquals(1, LessonMarkupParser.parse(answered, "P", LearningLevel.BEGINNER, isFinal = false).lesson.quizzes.size)
    }

    @Test
    fun streaming_partialTagDoesNotLeakIntoPreviousBlock() {
        val raw = "TITLE: Batteries\nOVERVIEW: Batteries store chemical energy.\nKE"
        val lesson = LessonMarkupParser.parse(raw, "Batteries", LearningLevel.BEGINNER, isFinal = false).lesson
        assertEquals("Batteries store chemical energy.", lesson.overview)
    }

    @Test
    fun smallModelDrift_isTolerated() {
        val raw = """
Sure! Here is your lesson.
**TITLE:** Batteries Explained
**OVERVIEW:** A battery turns stored chemical energy into electricity.
KEY:
- It has a positive and a negative end
- A reaction pushes electrons through the circuit
FLOW:
1. Chemicals react
2. Electrons flow out of the negative end
3. Current powers the device
PART: Anode - the negative end that releases electrons
PART: Electrolyte: lets ions move inside
QUIZ 1: What moves through the wire?
a) Protons
b) Electrons
c) Neutrons
ANSWER: (b)
WHY: Electrons carry the current.
""".trimIndent()
        val lesson = LessonMarkupParser.parse(raw, "Batteries", LearningLevel.BEGINNER, isFinal = true).lesson

        assertEquals("Batteries Explained", lesson.title)
        assertFalse("preamble chatter must be dropped", lesson.overview.contains("Sure!"))
        assertEquals(2, lesson.keyPoints.size)
        assertEquals(3, lesson.flowSteps.size)
        assertEquals("Electrons flow out of the negative end", lesson.flowSteps[1])
        assertEquals("Anode", lesson.parts[0].name)
        assertEquals("Electrolyte", lesson.parts[1].name)
        assertEquals(1, lesson.quizzes.single().correctOptionIndex)
    }

    @Test
    fun unletteredBulletOptions_areAccepted() {
        val raw = "TITLE: T\nOVERVIEW: O\nQUIZ: Pick one?\n- Red\n- Green\n- Blue\nANSWER: Green\n"
        val quiz = LessonMarkupParser.parse(raw, "T", LearningLevel.BEGINNER, isFinal = true).lesson.quizzes.single()
        assertEquals(listOf("Red", "Green", "Blue"), quiz.options)
        assertEquals(1, quiz.correctOptionIndex)
    }

    @Test
    fun quizWithUnresolvableAnswer_isDroppedNotGuessed() {
        val raw = "TITLE: T\nOVERVIEW: O\nKEY: k\nQUIZ: Q?\nA) one\nB) two\nANSWER: D\nQUIZ: Q2?\nA) x\nB) y\n"
        val lesson = LessonMarkupParser.parse(raw, "T", LearningLevel.BEGINNER, isFinal = true).lesson
        assertTrue(lesson.quizzes.isEmpty())
    }

    @Test
    fun resolveAnswer_handlesCommonForms() {
        val options = listOf("A chemical reaction", "Magnetism", "Gravity")
        assertEquals(0, LessonMarkupParser.resolveAnswer("A chemical reaction", options))
        assertEquals(1, LessonMarkupParser.resolveAnswer("B", options))
        assertEquals(1, LessonMarkupParser.resolveAnswer("B) Magnetism", options))
        assertEquals(2, LessonMarkupParser.resolveAnswer("Option C", options))
        assertEquals(2, LessonMarkupParser.resolveAnswer("3", options))
        assertEquals(1, LessonMarkupParser.resolveAnswer("**b.**", options))
        assertNull(LessonMarkupParser.resolveAnswer("E", options))
        assertNull(LessonMarkupParser.resolveAnswer("7", options))
        // "A" followed by text that is not option A must not be read as the letter A.
        assertNull(LessonMarkupParser.resolveAnswer("A force we cannot see", options))
    }

    @Test
    fun structuredParser_prefersMarkupAndRoundTripsWithProgress() {
        val lesson = StructuredOutputParser.parseStructuredLesson(photosynthesis, "Photosynthesis", LearningLevel.INTERMEDIATE)!!
        assertEquals(2, lesson.quizzes.size)

        val progress = mapOf(0 to QuizProgress(selectedIndex = 1, submitted = true, attempts = 2))
        val json = StructuredOutputParser.serializeLesson(lesson, progress)
        val restored = StructuredOutputParser.deserializeLesson(json, "Photosynthesis", LearningLevel.INTERMEDIATE)

        assertEquals(lesson, restored)
        assertEquals(progress, StructuredOutputParser.deserializeLessonProgress(json))
    }

    @Test
    fun legacySavedLesson_withSingleQuiz_stillLoads() {
        val legacy = """{"topic":"Gravity","title":"Gravity","overview":"Pull","sections":[{"heading":"Mass","content":"More mass"}],
            "practicalExample":"Apple","quiz":{"question":"Q?","options":["a","b"],"correctOptionIndex":1,"explanation":"e","hint":null}}"""
        val lesson = StructuredOutputParser.deserializeLesson(legacy, "Gravity", LearningLevel.BEGINNER)!!
        assertEquals(1, lesson.quizzes.size)
        assertEquals(1, lesson.quiz!!.correctOptionIndex)
        assertTrue(lesson.keyPoints.isEmpty())
        assertTrue(StructuredOutputParser.deserializeLessonProgress(legacy).isEmpty())
    }

    @Test
    fun jsonOutput_stillParsesViaFallback() {
        val raw = """{"title": "Gravity", "overview": "Pull", "sections": [{"heading": "Mass", "content": "More mass"}],
            "quiz": {"question": "Q?", "options": ["a", "b"], "correctOptionIndex": 1}}"""
        val lesson = StructuredOutputParser.parseStructuredLesson(raw, "Gravity", LearningLevel.BEGINNER)!!
        assertEquals("Gravity", lesson.title)
        assertEquals(1, lesson.quizzes.size)
    }

    @Test
    fun practicePrompt_listsExistingQuestionsAndUsesQuizFormat() {
        val prompt = PromptBuilder.buildLessonPracticePrompt(
            topic = "Photosynthesis",
            lessonTitle = "How Plants Make Food",
            lessonContext = "Plants turn light into sugar.",
            existingQuestions = listOf("What gas do plants release?")
        )
        assertTrue(prompt.contains("- What gas do plants release?"))
        assertTrue(prompt.contains("QUIZ:"))
        assertTrue(prompt.contains("ANSWER:"))
        assertFalse(prompt.contains("{"))
    }

    @Test
    fun batteryLessonWithExplicitDiagram_parsesGenerativeUiSchematic() {
        val batteryLesson = """
            TITLE: The Battery Magic Trick: How Energy Gets Stored and Released
            OVERVIEW: A battery is like a tiny, rechargeable energy bank. It stores electrical energy in a chemical reaction.
            DIAGRAM: The Battery Magic Trick
            DIAGRAM_LEFT: Positive (+)
            DIAGRAM_LEFT: Negative (-)
            DIAGRAM_CENTER: Chemical reaction | orange | creates electrons
            DIAGRAM_CENTER: Electrical energy output | blue | powers your device
            DIAGRAM_RIGHT: Chemical reaction | creates electrons
            DIAGRAM_RIGHT: Electrical energy output | powers your device
            KEY: It has two ends: positive and negative.
            KEY: A chemical reaction inside makes electrons move.
            QUIZ: Which terminal releases electrons?
            A) Positive
            B) Negative
            ANSWER: B
            WHY: Negative terminal releases electrons through the circuit.
        """.trimIndent() + "\n"

        val result = LessonMarkupParser.parse(batteryLesson, "How a battery works", LearningLevel.BEGINNER, isFinal = true)
        val lesson = result.lesson

        assertTrue(result.hasMarkup)
        val diagram = lesson.diagram
        assertTrue(diagram != null)
        assertEquals("The Battery Magic Trick", diagram!!.title)
        assertEquals(2, diagram.leftLabels.size)
        assertEquals("Positive (+)", diagram.leftLabels[0].first)
        assertEquals("Negative (-)", diagram.leftLabels[1].first)
        assertEquals(2, diagram.centerSegments.size)
        assertEquals("Chemical reaction", diagram.centerSegments[0].label)
        assertEquals("orange", diagram.centerSegments[0].color)
        assertEquals("Electrical energy output", diagram.centerSegments[1].label)
        assertEquals("blue", diagram.centerSegments[1].color)
        assertEquals(2, diagram.rightLabels.size)
        assertEquals("Chemical reaction", diagram.rightLabels[0].first)
        assertEquals("creates electrons", diagram.rightLabels[0].second)

        // Verify serialization roundtrip
        val json = StructuredOutputParser.serializeLesson(lesson)
        val restored = StructuredOutputParser.deserializeLesson(json, "How a battery works", LearningLevel.BEGINNER)
        assertEquals(diagram, restored?.diagram)
    }

    @Test
    fun batteryLessonWithParts_derivesGenerativeUiSchematicMatchingScreenshot() {
        val batteryWithParts = """
            TITLE: The Battery Magic Trick
            OVERVIEW: A battery is like a tiny energy bank.
            PART: Positive Terminal (+) = Collects electrons
            PART: Chemical Reaction = Creates free electrons
            PART: Electrical Energy Output = Powers your device
            PART: Negative Terminal (-) = Releases electrons
            KEY: Has two ends.
            QUIZ: What powers your device?
            A) Sound
            B) Current
            ANSWER: B
            WHY: Flow of current powers the device.
        """.trimIndent() + "\n"

        val result = LessonMarkupParser.parse(batteryWithParts, "How a battery works", LearningLevel.BEGINNER, isFinal = true)
        val diagram = result.lesson.diagram

        assertTrue(diagram != null)
        assertEquals(2, diagram!!.leftLabels.size)
        assertEquals("Positive Terminal (+)", diagram.leftLabels[0].first)
        assertEquals("Negative Terminal (-)", diagram.leftLabels[1].first)
        assertEquals(2, diagram.centerSegments.size)
        assertEquals("Chemical Reaction", diagram.centerSegments[0].label)
        assertEquals("Electrical Energy Output", diagram.centerSegments[1].label)
    }

    @Test
    fun svgAndMermaidDiagram_parsesCorrectly() {
        val svgLesson = """
            TITLE: Cell Structure
            OVERVIEW: Plant cells have walls.
            SVG:
            <svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="40"/></svg>
            KEY: Plant cells have chlorophyll.
            QUIZ: Do plant cells have walls?
            A) Yes
            B) No
            ANSWER: A
            WHY: Cell walls provide rigid structure.
        """.trimIndent() + "\n"

        val result = LessonMarkupParser.parse(svgLesson, "Plant Cell", LearningLevel.BEGINNER, isFinal = true)
        val diagram = result.lesson.diagram
        assertTrue(diagram != null)
        assertTrue(diagram?.rawSvg?.contains("<svg") == true)
        assertTrue(diagram?.rawSvg?.contains("</svg>") == true)
    }

    @Test
    fun jetEngineTopic_derivesEngineDiagramAndNotBattery() {
        val jetEngineMarkup = """
            TITLE: How a Jet Engine Works
            OVERVIEW: A jet engine produces thrust through suck, squeeze, burn, and blow.
            PART: Air Intake = Ingestion of atmospheric airflow
            PART: Compressor = Squeezes incoming air to high pressure
            PART: Combustion Chamber = Injects fuel and ignites mixture
            PART: Turbine and Exhaust Nozzle = Expels high-velocity gas providing thrust
            KEY: Newton's third law of motion powers forward flight.
            QUIZ: What stage ignites the fuel-air mixture?
            A) Intake
            B) Compressor
            C) Combustion Chamber
            D) Bypass
            ANSWER: C
            WHY: The combustor burns the compressed air and fuel.
        """.trimIndent() + "\n"

        val result = LessonMarkupParser.parse(jetEngineMarkup, "How a jet engine works", LearningLevel.INTERMEDIATE, isFinal = true)
        val diagram = result.lesson.diagram
        assertTrue("Diagram must be derived for jet engine", diagram != null)
        assertEquals("engine", diagram!!.type)
        assertTrue("Left labels must contain intake or compressor", diagram.leftLabels.any { it.first.contains("Intake", true) })
        assertTrue("Right labels must contain nozzle or exhaust", diagram.rightLabels.any { it.first.contains("Turbine", true) || it.first.contains("Nozzle", true) || it.first.contains("Thrust", true) })
    }

    @Test
    fun dynamicSections_parsesTimelineEquationTraceAndMisconceptions() {
        val richLesson = """
            TITLE: Binary Search Algorithm
            OVERVIEW: Fast divide and conquer search algorithm for sorted collections.
            TRACE: [2, 5, 8, 12, 16, 23, 38, 56, 72, 91] | low=0, mid=4, high=9 | Target is 23: compare target with mid element 16
            EQUATION: T(n) = O(\log n) | Logarithmic time complexity reduces search space by half each iteration
            WARNING: Binary search only works on sorted arrays. Applying it to unsorted data produces incorrect results.
            TIMELINE: 1946 | John Mauchly | First published mention of binary search on electronic computers
            TIMELINE: 1960 | Derrick Henry Lehmer | Formalized binary search publication
            KEY: Cuts search space in half each comparison.
            CODE: python
            def binary_search(arr, target):
                low, high = 0, len(arr) - 1
                while low <= high:
                    mid = (low + high) // 2
                    if arr[mid] == target:
                        return mid
                    elif arr[mid] < target:
                        low = mid + 1
                    else:
                        high = mid - 1
                return -1
            QUIZ: What is the time complexity of binary search?
            A) O(n)
            B) O(log n)
            C) O(n^2)
            ANSWER: B
            WHY: Each step divides the candidate elements in half.
        """.trimIndent() + "\n"

        val result = LessonMarkupParser.parse(richLesson, "Binary Search", LearningLevel.INTERMEDIATE, isFinal = true)
        val lesson = result.lesson

        assertTrue(result.hasMarkup)
        assertEquals("Binary Search Algorithm", lesson.title)
        assertTrue(lesson.dynamicSections.isNotEmpty())

        // Check algorithm trace
        val trace = lesson.algorithmTrace
        assertTrue("Algorithm trace must be populated", trace != null)
        assertEquals(10, trace!!.elements.size)
        assertEquals(0, trace.pointers["low"])
        assertEquals(4, trace.pointers["mid"])
        assertEquals(9, trace.pointers["high"])

        // Check equation
        val eq = lesson.equation
        assertTrue("Equation must be populated", eq != null)
        assertTrue(eq!!.formula.contains("O(\\log n)"))

        // Check warning
        assertTrue("Warning must be populated", lesson.warning != null)
        assertTrue(lesson.warning!!.contains("sorted arrays"))

        // Check timeline
        assertEquals(2, lesson.timelineEvents.size)
        assertEquals("1946", lesson.timelineEvents[0].timeOrPeriod)
        assertEquals("John Mauchly", lesson.timelineEvents[0].title)

        // Check code
        assertEquals(1, lesson.codeExamples.size)
        assertEquals("python", lesson.codeExamples[0].language)

        // Verify JSON roundtrip
        val json = StructuredOutputParser.serializeLesson(lesson)
        val restored = StructuredOutputParser.deserializeLesson(json, "Binary Search", LearningLevel.INTERMEDIATE)
        assertTrue(restored != null)
        assertEquals(lesson.timelineEvents.size, restored!!.timelineEvents.size)
        assertEquals(lesson.equation?.formula, restored.equation?.formula)
        assertEquals(lesson.algorithmTrace?.elements, restored.algorithmTrace?.elements)
        assertEquals(lesson.algorithmTrace?.pointers, restored.algorithmTrace?.pointers)
        assertEquals(lesson.warning, restored.warning)
        assertEquals(lesson.dynamicSections.size, restored.dynamicSections.size)
    }
}
