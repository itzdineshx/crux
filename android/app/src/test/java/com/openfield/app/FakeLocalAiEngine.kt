package com.openfield.app

import com.openfield.app.feature.ai.engine.AiBackend
import com.openfield.app.feature.ai.engine.AiCapabilities
import com.openfield.app.feature.ai.engine.AiEngineState
import com.openfield.app.feature.ai.engine.AiGenerationConfig
import com.openfield.app.feature.ai.engine.LocalAiEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import java.io.File

class FakeLocalAiEngine : LocalAiEngine {

    private val _engineState = MutableStateFlow<AiEngineState>(AiEngineState.Uninitialized)
    override val engineState: StateFlow<AiEngineState> = _engineState.asStateFlow()

    override var capabilities: AiCapabilities? = AiCapabilities(
        modelId = "gemma-4-E2B-it",
        modelName = "Gemma 4 E2B IT",
        supportsVision = true,
        supportsStreaming = true,
        maxContextLength = 8192,
        activeBackend = "CPU"
    )

    var simulatedTokens: List<String> = listOf("Hello", " ", "world", "!")
    var shouldFailStream: Boolean = false
    var failureException: Throwable = RuntimeException("Simulated inference failure")
    var isCancelled: Boolean = false

    override suspend fun initialize(modelFile: File, preferredBackend: AiBackend): Result<Unit> {
        _engineState.value = AiEngineState.Ready(capabilities!!)
        return Result.success(Unit)
    }

    override suspend fun unload() {
        _engineState.value = AiEngineState.Uninitialized
    }

    override fun generateStream(prompt: String, config: AiGenerationConfig): Flow<String> = flow {
        if (shouldFailStream) {
            throw failureException
        }
        for (token in simulatedTokens) {
            if (!currentCoroutineContext().isActive || isCancelled) {
                throw CancellationException("Generation cancelled")
            }
            emit(token)
        }
    }

    override fun generateConversationStream(
        sessionId: String,
        prompt: String,
        config: AiGenerationConfig
    ): Flow<String> = generateStream(prompt, config)

    override fun generateWithImageStream(
        imagePath: String,
        prompt: String,
        config: AiGenerationConfig
    ): Flow<String> = generateStream(prompt, config)

    override fun cancelGeneration() {
        isCancelled = true
    }

    override fun isReady(): Boolean = _engineState.value is AiEngineState.Ready

    override fun close() {
        _engineState.value = AiEngineState.Uninitialized
    }
}
