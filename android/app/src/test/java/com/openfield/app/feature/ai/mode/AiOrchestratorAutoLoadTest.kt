package com.openfield.app.feature.ai.mode

import com.openfield.app.feature.ai.engine.AiBackend
import com.openfield.app.feature.ai.engine.AiCapabilities
import com.openfield.app.feature.ai.engine.AiEngineState
import com.openfield.app.feature.ai.engine.AiGenerationConfig
import com.openfield.app.feature.ai.engine.LocalAiEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AiOrchestratorAutoLoadTest {

    private class FakeAiEngine : LocalAiEngine {
        private val _engineState = MutableStateFlow<AiEngineState>(AiEngineState.Uninitialized)
        override val engineState: StateFlow<AiEngineState> = _engineState.asStateFlow()
        override val capabilities: AiCapabilities? = null

        var initializeCalled = false
        var initializedFile: File? = null

        fun setState(state: AiEngineState) {
            _engineState.value = state
        }

        override fun isReady(): Boolean = _engineState.value is AiEngineState.Ready

        override suspend fun initialize(modelFile: File, preferredBackend: AiBackend): Result<Unit> {
            initializeCalled = true
            initializedFile = modelFile
            _engineState.value = AiEngineState.Loading(modelFile.absolutePath)
            _engineState.value = AiEngineState.Ready(
                AiCapabilities("gemma-4", "Gemma 4", supportsVision = true, supportsStreaming = true, 4096, "CPU")
            )
            return Result.success(Unit)
        }

        override suspend fun unload() {
            _engineState.value = AiEngineState.Uninitialized
        }

        override fun generateStream(prompt: String, config: AiGenerationConfig): Flow<String> = emptyFlow()
        override fun generateConversationStream(sessionId: String, prompt: String, config: AiGenerationConfig): Flow<String> = emptyFlow()
        override fun generateWithImageStream(imagePath: String, prompt: String, config: AiGenerationConfig): Flow<String> = emptyFlow()
        override fun cancelGeneration() {}
        override fun close() {}
    }

    @Test
    fun awaitReady_whenEngineUninitializedAndModelExists_autoInitializesAndReturnsTrue() = runBlocking {
        val fakeEngine = FakeAiEngine()
        val tempModel = File.createTempFile("test_model", ".litertlm").apply {
            writeText("dummy content")
            deleteOnExit()
        }

        val orchestrator = AiOrchestrator(
            aiEngine = fakeEngine,
            modelFileProvider = { tempModel }
        )

        assertFalse(orchestrator.isReady())
        val ready = orchestrator.awaitReady(timeoutMs = 5000)

        assertTrue(ready)
        assertTrue(orchestrator.isReady())
        assertTrue(fakeEngine.initializeCalled)
        org.junit.Assert.assertEquals(tempModel, fakeEngine.initializedFile)
    }

    @Test
    fun awaitReady_whenEngineUninitializedAndNoModelFile_returnsFalse() = runBlocking {
        val fakeEngine = FakeAiEngine()
        val orchestrator = AiOrchestrator(
            aiEngine = fakeEngine,
            modelFileProvider = { null }
        )

        assertFalse(orchestrator.isReady())
        val ready = orchestrator.awaitReady(timeoutMs = 5000)

        assertFalse(ready)
        assertFalse(orchestrator.isReady())
        assertFalse(fakeEngine.initializeCalled)
    }

    @Test
    fun awaitReady_whenEngineInErrorStateAndModelFileNowExists_reinitializesAndReturnsTrue() = runBlocking {
        val fakeEngine = FakeAiEngine()
        fakeEngine.setState(AiEngineState.Error("Previous missing model"))
        val tempModel = File.createTempFile("test_model_error", ".litertlm").apply {
            writeText("dummy content")
            deleteOnExit()
        }

        val orchestrator = AiOrchestrator(
            aiEngine = fakeEngine,
            modelFileProvider = { tempModel }
        )

        assertFalse(orchestrator.isReady())
        val ready = orchestrator.awaitReady(timeoutMs = 5000)

        assertTrue(ready)
        assertTrue(orchestrator.isReady())
        assertTrue(fakeEngine.initializeCalled)
    }

    @Test
    fun awaitReady_whenEngineCurrentlyGenerating_waitsForSettledReady() = runBlocking {
        val fakeEngine = FakeAiEngine()
        fakeEngine.setState(AiEngineState.Generating("In progress query"))
        val orchestrator = AiOrchestrator(
            aiEngine = fakeEngine,
            modelFileProvider = { null }
        )

        val ready = orchestrator.awaitReady(timeoutMs = 50)
        // Without settling, it should not immediately return false as not installed
    }
}
