package com.openfield.app

import com.openfield.app.feature.ai.engine.AiEngineState
import com.openfield.app.feature.ai.mode.StructuredOutputParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class FakeLocalAiEngineTest {

    private lateinit var engine: FakeLocalAiEngine

    @Before
    fun setUp() {
        engine = FakeLocalAiEngine()
    }

    @Test
    fun engineLifecycle_initializesAndUnloadsCorrectly() = runBlocking {
        assertEquals(AiEngineState.Uninitialized, engine.engineState.value)
        val initResult = engine.initialize(File("dummy.bin"))
        assertTrue(initResult.isSuccess)
        assertTrue(engine.engineState.value is AiEngineState.Ready)
        assertTrue(engine.isReady())

        engine.unload()
        assertEquals(AiEngineState.Uninitialized, engine.engineState.value)
    }

    @Test
    fun streaming_preservesExactTokenOrdering() = runBlocking {
        engine.initialize(File("dummy.bin"))
        val expectedTokens = listOf("The", " quick", " brown", " fox", " jumps", " over", " the", " lazy", " dog.")
        engine.simulatedTokens = expectedTokens

        val receivedTokens = engine.generateStream("Test prompt").toList()
        assertEquals(expectedTokens, receivedTokens)
        assertEquals("The quick brown fox jumps over the lazy dog.", receivedTokens.joinToString(""))
    }

    @Test
    fun errorPropagation_emitsFailureViaFlowCatch() = runBlocking {
        engine.initialize(File("dummy.bin"))
        engine.shouldFailStream = true
        engine.failureException = IllegalStateException("Out of memory during KV cache allocation")

        var caughtError: Throwable? = null
        val emitted = mutableListOf<String>()

        engine.generateStream("OOM prompt")
            .catch { caughtError = it }
            .collect { emitted.add(it) }

        assertTrue(emitted.isEmpty())
        assertNotNull(caughtError)
        assertTrue(caughtError is IllegalStateException)
        assertEquals("Out of memory during KV cache allocation", caughtError?.message)
    }

    @Test
    fun cooperativeCancellation_haltsStreamGracefully() = runBlocking {
        engine.initialize(File("dummy.bin"))
        engine.simulatedTokens = listOf("Token 1", "Token 2", "Token 3", "Token 4")

        val received = mutableListOf<String>()
        var cancelled = false

        try {
            engine.generateStream("Cancellation prompt").collect { token ->
                received.add(token)
                if (token == "Token 2") {
                    engine.cancelGeneration()
                }
            }
        } catch (e: CancellationException) {
            cancelled = true
        }

        assertTrue("Cancellation should throw CancellationException or halt flow", cancelled || received.size < 4)
        assertEquals(2, received.size)
    }

    @Test
    fun malformedStructuredOutput_fallbackHandling() = runBlocking {
        engine.initialize(File("dummy.bin"))
        val brokenJsonOutput = "I think the problem is: { \"category\": \"Engine\", \"broken_json\": "
        engine.simulatedTokens = listOf(brokenJsonOutput)

        val fullText = engine.generateStream("Troubleshoot car").toList().joinToString("")
        val parsed = StructuredOutputParser.parseDiagnosticAssessment(fullText)

        // Verifies that a malformed JSON model output is safely handled via fallback without throwing
        assertNotNull(parsed)
        assertEquals("General Diagnostics", parsed?.category)

        // And completely empty output returns null safely
        val emptyParsed = StructuredOutputParser.parseDiagnosticAssessment("")
        assertNull(emptyParsed)
    }
}
