package com.openfield.app.feature.ai.mode

import com.openfield.app.feature.ai.engine.AiEngineException
import com.openfield.app.feature.ai.engine.AiEngineState
import com.openfield.app.feature.ai.engine.AiGenerationConfig
import com.openfield.app.feature.ai.engine.LocalAiEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

class AiOrchestrator(
    val aiEngine: LocalAiEngine,
    private val modelFileProvider: (() -> File?)? = null
) {

    fun isReady(): Boolean = aiEngine.isReady()

    /** Waits for an in-progress model load (e.g. auto-load at app start) or active generation instead of failing immediately. */
    suspend fun awaitReady(timeoutMs: Long = 120_000): Boolean {
        if (aiEngine.isReady()) return true
        val currentState = aiEngine.engineState.value
        if (currentState is AiEngineState.Uninitialized || currentState is AiEngineState.Error) {
            val file = modelFileProvider?.invoke()
            if (file != null && file.exists() && file.isFile) {
                aiEngine.initialize(file)
            }
        }
        if (aiEngine.engineState.value is AiEngineState.Loading || aiEngine.engineState.value is AiEngineState.Generating) {
            val settled = withTimeoutOrNull(timeoutMs) {
                aiEngine.engineState.first { it !is AiEngineState.Loading && it !is AiEngineState.Generating }
            }
            return settled != null && aiEngine.isReady()
        }
        return aiEngine.isReady()
    }

    fun cancelGeneration() {
        aiEngine.cancelGeneration()
    }

    // -------------------------------------------------------------
    // Mode A: Ask AI (Normal Conversational Chat)
    // -------------------------------------------------------------
    fun streamAskAi(
        sessionId: String,
        userPrompt: String,
        customConfig: AiGenerationConfig? = null,
        language: String? = null,
        responseLength: String? = null,
        explanationLevel: String? = null,
        measurementUnits: String? = null,
        writingTone: String? = null,
        formattingStyle: String? = null,
        customMemory: String? = null
    ): Flow<String> {
        val baseConfig = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.ASK_AI).defaultGenConfig
        val dynamicMaxTokens = when {
            responseLength?.contains("concise", ignoreCase = true) == true -> 450
            explanationLevel?.contains("adv", ignoreCase = true) == true ||
            responseLength?.contains("detail", ignoreCase = true) == true -> 2048
            explanationLevel?.contains("inter", ignoreCase = true) == true -> 1200
            else -> baseConfig.maxTokens
        }
        val config = baseConfig.copy(maxTokens = dynamicMaxTokens)
        val prompt = PromptBuilder.buildAskAiPrompt(
            userMessage = userPrompt,
            language = language,
            responseLength = responseLength,
            explanationLevel = explanationLevel,
            measurementUnits = measurementUnits,
            writingTone = writingTone,
            formattingStyle = formattingStyle,
            customMemory = customMemory
        )
        return aiEngine.generateConversationStream(sessionId, prompt, config)
    }

    fun streamVoiceCompanion(
        userMessage: String,
        recentTurns: List<Pair<String, String>> = emptyList(),
        detectedLanguage: String? = null,
        sessionId: String? = null
    ): Flow<String> {
        val language = detectedLanguage?.let {
            java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH)
        }?.takeIf { it.isNotBlank() }
        val languageInstruction = if (language == null) {
            "Answer in the language of the latest user utterance."
        } else {
            "Answer in $language using its normal writing system. Do not translate the reply into English unless the user asks."
        }
        val config = ModeConfigRegistry.get(OpenFieldMode.ASK_AI).defaultGenConfig.copy(
            maxTokens = 420,
            temperature = 0.65,
            systemPrompt = "You are OpenField, a warm, intelligent, natural live voice assistant on a spoken phone call. " +
                "$languageInstruction " +
                "Respond like a knowledgeable human friend — conversational, clear, and thorough. " +
                "Keep greetings and simple yes/no replies brief, but give rich, complete explanations (typically 2 to 5 natural sentences, with helpful detail or an example) when the user asks a substantive question. " +
                "Never use markdown, bullets, numbering, tables, code blocks, or URLs."
        )
        return if (sessionId != null) {
            // Reuse cached LiteRT-LM conversation KV cache across turns for lower latency.
            val prompt = PromptBuilder.buildVoiceCompanionTurnPrompt(userMessage, language)
            aiEngine.generateConversationStream(sessionId, prompt, config)
        } else {
            val prompt = PromptBuilder.buildVoiceCompanionPrompt(userMessage, recentTurns, language)
            aiEngine.generateStream(prompt, config)
        }
    }

    // -------------------------------------------------------------
    // Mode B: Analyze Image
    // -------------------------------------------------------------
    fun streamImageAnalysis(
        imagePath: String,
        userQuestion: String?,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        return streamSpecializedImageAnalysis(imagePath, VisionAnalysisMode.GENERAL, userQuestion, customConfig)
    }

    fun streamSpecializedImageAnalysis(
        imagePath: String,
        mode: VisionAnalysisMode,
        userQuestion: String?,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.ANALYZE_IMAGE).defaultGenConfig
        val prompt = PromptBuilder.buildSpecializedVisionPrompt(mode, userQuestion)
        return aiEngine.generateWithImageStream(imagePath, prompt, config)
    }

    fun streamImageFollowUp(
        imagePath: String,
        userQuestion: String,
        priorSummary: String?,
        conversationHistory: List<Pair<Boolean, String>> = emptyList(),
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.ANALYZE_IMAGE).defaultGenConfig
        val prompt = PromptBuilder.buildImageFollowUpPrompt(userQuestion, priorSummary, conversationHistory)
        return aiEngine.generateWithImageStream(imagePath, prompt, config)
    }

    // -------------------------------------------------------------
    // Mode C: Ask Document (Grounded RAG)
    // -------------------------------------------------------------
    fun streamDocumentQa(
        documentName: String,
        excerptsWithPages: List<Pair<Int, String>>,
        question: String,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.ASK_DOCUMENT).defaultGenConfig
        val prompt = PromptBuilder.buildDocumentQaPrompt(documentName, excerptsWithPages, question)
        return aiEngine.generateStream(prompt, config)
    }

    fun streamDocumentComparison(
        docAName: String,
        docBName: String,
        excerptsA: List<Pair<Int, String>>,
        excerptsB: List<Pair<Int, String>>,
        focusQuery: String? = null,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.ASK_DOCUMENT).defaultGenConfig
        val prompt = PromptBuilder.buildDocumentComparisonPrompt(docAName, docBName, excerptsA, excerptsB, focusQuery)
        return aiEngine.generateStream(prompt, config)
    }

    fun streamDocumentSummary(
        documentName: String,
        excerptsWithPages: List<Pair<Int, String>>,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.ASK_DOCUMENT).defaultGenConfig
        val prompt = PromptBuilder.buildDocumentSummaryPrompt(documentName, excerptsWithPages)
        return aiEngine.generateStream(prompt, config)
    }

    fun streamCrossSourceQa(
        prompt: String,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.ASK_DOCUMENT).defaultGenConfig
        return aiEngine.generateStream(prompt, config)
    }

    // -------------------------------------------------------------
    // Mode D: Solve a Problem (Interactive Diagnostics)
    // -------------------------------------------------------------
    fun streamDiagnosticAssessment(
        problemDescription: String,
        history: List<DiagnosticStepHistory> = emptyList(),
        imagePath: String? = null,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.SOLVE_PROBLEM).defaultGenConfig
        val prompt = if (history.isEmpty()) {
            PromptBuilder.buildTroubleshootIntakePrompt(problemDescription, hasImage = imagePath != null)
        } else {
            PromptBuilder.buildTroubleshootNextStepPrompt(problemDescription, history)
        }
        return if (imagePath != null && history.isEmpty()) {
            aiEngine.generateWithImageStream(imagePath, prompt, config)
        } else {
            aiEngine.generateStream(prompt, config)
        }
    }

    suspend fun executeDiagnosticAssessment(
        problemDescription: String,
        history: List<DiagnosticStepHistory> = emptyList(),
        imagePath: String? = null
    ): ValidationResult<DiagnosticAssessment> {
        val rawBuffer = StringBuilder()
        try {
            streamDiagnosticAssessment(problemDescription, history, imagePath).collect { token ->
                rawBuffer.append(token)
            }
            val raw = rawBuffer.toString()
            val parsed = StructuredOutputParser.parseDiagnosticAssessment(raw)?.let(::repairDiagnostic)
            return OutputValidator.validateDiagnosticAssessment(parsed, raw, problemDescription)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ValidationResult.Failure("Diagnostic generation failed: ${e.message}", rawBuffer.toString())
        }
    }

    fun streamStepPhotoInspection(
        imagePath: String,
        assessment: DiagnosticAssessment,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.SOLVE_PROBLEM).defaultGenConfig
        val prompt = PromptBuilder.buildStepPhotoInspectionPrompt(assessment)
        return aiEngine.generateWithImageStream(imagePath, prompt, config)
    }

    suspend fun executeStepPhotoInspection(
        imagePath: String,
        assessment: DiagnosticAssessment
    ): StepImageInspection {
        val rawBuffer = StringBuilder()
        try {
            streamStepPhotoInspection(imagePath, assessment).collect { token ->
                rawBuffer.append(token)
            }
            return StructuredOutputParser.parseStepImageInspection(rawBuffer.toString(), assessment.options.map { it.id })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return StepImageInspection(
                recommendedOptionId = null,
                observation = "Could not complete visual inspection: ${e.message}"
            )
        }
    }

    /** Small models often get the shape almost right; fix recoverable gaps instead of failing the step. */
    private fun repairDiagnostic(a: DiagnosticAssessment): DiagnosticAssessment {
        var fixed = a
        if (fixed.isResolutionReached && fixed.recommendedSolution.isNullOrBlank()) {
            fixed = if (!fixed.likelyCause.isNullOrBlank() && fixed.options.size < 2) {
                fixed.copy(recommendedSolution = "Address the likely cause described above. If you are unsure how, consult a qualified technician.")
            } else {
                fixed.copy(isResolutionReached = false)
            }
        }
        if (!fixed.isResolutionReached && fixed.options.size < 2 && fixed.question.isNotBlank()) {
            fixed = fixed.copy(
                options = listOf(
                    DiagnosticOption("A", "Yes"),
                    DiagnosticOption("B", "No"),
                    DiagnosticOption("C", "I'm not sure")
                )
            )
        }
        return fixed
    }

    // -------------------------------------------------------------
    // Mode E: Learn & Explain (Interactive Tutoring)
    // -------------------------------------------------------------
    fun streamLessonGeneration(
        topic: String,
        level: LearningLevel,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val baseConfig = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.LEARN_EXPLAIN).defaultGenConfig
        val dynamicMaxTokens = if (level == LearningLevel.ADVANCED) 2048 else baseConfig.maxTokens
        val config = baseConfig.copy(maxTokens = dynamicMaxTokens)
        val prompt = PromptBuilder.buildLearningLessonPrompt(topic, level)
        return aiEngine.generateStream(prompt, config)
    }

    /** Additional knowledge checks for an existing lesson (also used once to repair a lesson with no valid quiz). */
    fun streamLessonPractice(
        topic: String,
        lessonTitle: String,
        lessonContext: String?,
        existingQuestions: List<String>,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.LEARN_EXPLAIN).defaultGenConfig
        val prompt = PromptBuilder.buildLessonPracticePrompt(topic, lessonTitle, lessonContext, existingQuestions)
        return aiEngine.generateStream(prompt, config)
    }

    fun streamLessonFollowUp(
        topic: String,
        lessonTitle: String,
        userQuestion: String,
        lessonContext: String? = null,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.LEARN_EXPLAIN).defaultGenConfig
        val prompt = PromptBuilder.buildLearningFollowUpPrompt(topic, lessonTitle, userQuestion, lessonContext)
        return aiEngine.generateStream(prompt, config)
    }

    fun streamExplainMoreSimply(
        topic: String,
        lessonTitle: String,
        lessonContext: String? = null,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.LEARN_EXPLAIN).defaultGenConfig
        val prompt = PromptBuilder.buildExplainMoreSimplyPrompt(topic, lessonTitle, lessonContext)
        return aiEngine.generateStream(prompt, config)
    }

    fun streamShowAnotherExample(
        topic: String,
        lessonTitle: String,
        lessonContext: String? = null,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.LEARN_EXPLAIN).defaultGenConfig
        val prompt = PromptBuilder.buildShowAnotherExamplePrompt(topic, lessonTitle, lessonContext)
        return aiEngine.generateStream(prompt, config)
    }

    fun streamSummarizeTopic(
        topic: String,
        lessonTitle: String,
        lessonContext: String? = null,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.LEARN_EXPLAIN).defaultGenConfig
        val prompt = PromptBuilder.buildSummarizeTopicPrompt(topic, lessonTitle, lessonContext)
        return aiEngine.generateStream(prompt, config)
    }

    fun streamFreeResponseCheck(
        topic: String,
        question: String,
        userAnswer: String,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.LEARN_EXPLAIN).defaultGenConfig
        val prompt = PromptBuilder.buildFreeResponseCheckPrompt(topic, question, userAnswer)
        return aiEngine.generateStream(prompt, config)
    }

    // -------------------------------------------------------------
    // Mode F: Create & Write (Document Workspace)
    // -------------------------------------------------------------
    fun streamWritingDraft(
        intent: WritingIntent,
        tone: WritingTone,
        instruction: String,
        sourceText: String? = null,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.CREATE_WRITE).defaultGenConfig
        val prompt = PromptBuilder.buildWritingPrompt(intent, tone, instruction, sourceText)
        return aiEngine.generateStream(prompt, config)
    }

    fun streamWritingRefine(
        refinementType: String,
        currentContent: String,
        customConfig: AiGenerationConfig? = null
    ): Flow<String> {
        val config = customConfig ?: ModeConfigRegistry.get(OpenFieldMode.CREATE_WRITE).defaultGenConfig
        val prompt = PromptBuilder.buildWritingRefinePrompt(refinementType, currentContent)
        return aiEngine.generateStream(prompt, config)
    }
}
