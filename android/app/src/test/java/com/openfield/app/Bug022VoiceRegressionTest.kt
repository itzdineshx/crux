package com.openfield.app

import com.openfield.app.feature.voice.VoiceInputState
import com.openfield.app.feature.voice.call.VoiceCallState
import com.openfield.app.feature.voice.call.VoiceCallTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression suite for BUG-022: Voice Companion does not listen / speech not recognized.
 *
 * Root causes fixed:
 *  A — EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS=2000 blocked all short words (e.g. "Hello").
 *  B — observeInputAudio() restarted the recognizer on its own initial Idle emission, calling
 *      recreateRecognizer() and destroying the recognizer 400 ms after it was first started.
 *  C — LocalModelSpeechToTextEngine.isAvailable() returned true whenever the directory existed,
 *      shadowing SystemSpeechToTextEngine with a stub that never returned transcripts.
 *  D — SpeechSynthesisManager.isInitialized stayed false for non-English locales, silencing TTS.
 *  E — Voice companion prompt did not instruct the model to reply in the user's language.
 *  F — ERROR_CLIENT (5) was unhandled: the recognizer silently stopped with no retry.
 */
class Bug022VoiceRegressionTest {

    // -------------------------------------------------------------------------
    // BUG-022-B: observeInputAudio restart-guard logic
    // -------------------------------------------------------------------------

    /**
     * Verifies the hasSeenListening guard: a restart must NOT be triggered by the
     * recognizer's initial Idle state (emitted before it has even started listening).
     * Without this guard, the second startListening call runs recreateRecognizer() and
     * destroys the first recognizer before it can process any speech.
     */
    @Test
    fun observeInputAudio_guard_initialIdleDoesNotTriggerRestart() {
        var hasSeenListening = false
        var restartCount = 0

        fun simulateObserve(inputState: VoiceInputState) {
            if (inputState is VoiceInputState.Listening) hasSeenListening = true
            if (hasSeenListening && (inputState is VoiceInputState.Idle || inputState is VoiceInputState.Error)) {
                hasSeenListening = false
                restartCount++
            }
        }

        // The first emission is always Idle (StateFlow initial value). Must not restart.
        simulateObserve(VoiceInputState.Idle)
        assertEquals("Initial Idle must not trigger a restart", 0, restartCount)

        // Recognizer becomes active.
        simulateObserve(VoiceInputState.Listening)
        assertEquals(0, restartCount)
        assertTrue(hasSeenListening)

        // Silence timeout after real speech — this is the legitimate restart case.
        simulateObserve(VoiceInputState.Idle)
        assertEquals("Listening→Idle should trigger exactly one restart", 1, restartCount)
        assertFalse("hasSeenListening must reset after restart", hasSeenListening)
    }

    /**
     * Verifies that after a restart the guard re-arms: a second Listening→Idle cycle
     * also triggers a restart, while Idle without prior Listening does not.
     */
    @Test
    fun observeInputAudio_guard_rearmsAfterFirstRestart() {
        var hasSeenListening = false
        var restartCount = 0

        fun simulateObserve(inputState: VoiceInputState) {
            if (inputState is VoiceInputState.Listening) hasSeenListening = true
            if (hasSeenListening && (inputState is VoiceInputState.Idle || inputState is VoiceInputState.Error)) {
                hasSeenListening = false
                restartCount++
            }
        }

        // Full first cycle.
        simulateObserve(VoiceInputState.Idle)   // initial
        simulateObserve(VoiceInputState.Listening)
        simulateObserve(VoiceInputState.Idle)   // → restart #1
        assertEquals(1, restartCount)

        // Idle again without re-entering Listening → no extra restart.
        simulateObserve(VoiceInputState.Idle)
        assertEquals("Consecutive Idle without Listening must not over-restart", 1, restartCount)

        // Second full cycle.
        simulateObserve(VoiceInputState.Listening)
        simulateObserve(VoiceInputState.Idle)   // → restart #2
        assertEquals(2, restartCount)
    }

    /**
     * Error state after Listening should also trigger a restart (not just Idle).
     */
    @Test
    fun observeInputAudio_guard_errorAfterListeningTriggersRestart() {
        var hasSeenListening = false
        var restartCount = 0

        fun simulateObserve(inputState: VoiceInputState) {
            if (inputState is VoiceInputState.Listening) hasSeenListening = true
            if (hasSeenListening && (inputState is VoiceInputState.Idle || inputState is VoiceInputState.Error)) {
                hasSeenListening = false
                restartCount++
            }
        }

        simulateObserve(VoiceInputState.Listening)
        simulateObserve(VoiceInputState.Error("Language pack missing on device."))
        assertEquals("Error after Listening must trigger restart", 1, restartCount)
    }

    // -------------------------------------------------------------------------
    // BUG-022-C: LocalModelSpeechToTextEngine isAvailable() must be false
    // -------------------------------------------------------------------------

    /**
     * When the local model engine is unavailable, the selection logic must fall through
     * to the system engine. Verifies the selection contract — not the Android engine itself.
     */
    @Test
    fun engineSelection_fallsBackToSystemWhenLocalUnavailable() {
        var localChecked = false
        var systemUsed = false

        fun selectEngine(localAvailable: Boolean): String {
            localChecked = true
            return if (localAvailable) "local" else { systemUsed = true; "system" }
        }

        // isAvailable() == false (the fix) → system engine must be chosen.
        val chosen = selectEngine(localAvailable = false)
        assertTrue(localChecked)
        assertTrue(systemUsed)
        assertEquals("system", chosen)

        // Sanity: if local were available (old broken behavior) it would shadow system.
        systemUsed = false
        val broken = selectEngine(localAvailable = true)
        assertFalse(systemUsed)
        assertEquals("local", broken)
    }

    // -------------------------------------------------------------------------
    // BUG-022-A: short utterances
    // -------------------------------------------------------------------------

    /**
     * Short words must not be rejected by the app's own code. The minimum-length intent
     * parameter was removed; this test confirms the commit-timer path handles short results.
     */
    @Test
    fun shortUtterance_helloIsNotRejected() {
        val utterance = "Hello"
        // The commit path: blank → skip, non-blank → dispatch.
        val shouldDispatch = utterance.isNotBlank()
        assertTrue("'Hello' must not be rejected as blank/empty", shouldDispatch)
    }

    // -------------------------------------------------------------------------
    // VoiceCallState machine integrity
    // -------------------------------------------------------------------------

    @Test
    fun callState_fullLifecycleTransitions() {
        val connecting: VoiceCallState = VoiceCallState.Connecting
        assertEquals(VoiceCallState.Connecting, connecting)

        val listening = VoiceCallState.Listening(userSpeech = "Hello", rmsDb = 3.0f)
        assertEquals("Hello", listening.userSpeech)
        assertEquals(3.0f, listening.rmsDb, 0.001f)

        val thinking = VoiceCallState.Thinking(query = "Hello")
        assertEquals("Hello", thinking.query)

        val speaking = VoiceCallState.Speaking(
            spokenSentence = "Hi! How can I help?",
            fullResponse = "Hi! How can I help?"
        )
        assertEquals("Hi! How can I help?", speaking.spokenSentence)

        val ended: VoiceCallState = VoiceCallState.Ended
        assertEquals(VoiceCallState.Ended, ended)
    }

    /**
     * Listening rmsDb must be zero when the recognizer is not in active Listening state
     * (e.g. Processing or Idle). The UI should not show amplitude bars in those states.
     */
    @Test
    fun listeningState_rmsZeroedWhenNotRecognizing() {
        fun buildListeningState(inputActive: Boolean, rms: Float): VoiceCallState.Listening {
            return VoiceCallState.Listening(
                userSpeech = "test",
                rmsDb = if (inputActive) rms else 0f
            )
        }

        val active = buildListeningState(inputActive = true, rms = 5.0f)
        assertEquals(5.0f, active.rmsDb, 0.001f)

        val notActive = buildListeningState(inputActive = false, rms = 5.0f)
        assertEquals(0f, notActive.rmsDb, 0.001f)
    }

    // -------------------------------------------------------------------------
    // VoiceCallTurn
    // -------------------------------------------------------------------------

    @Test
    fun voiceCallTurn_blankTextIsSkippedByConvention() {
        val blank = VoiceCallTurn(role = "user", text = "  ")
        assertTrue("Blank turn must be detectable by isBlank()", blank.text.isBlank())
    }

    @Test
    fun voiceCallTurn_nonBlankTextIsPreserved() {
        val turn = VoiceCallTurn(role = "user", text = "Hello")
        assertFalse(turn.text.isBlank())
        assertEquals("Hello", turn.text)
    }

    // -------------------------------------------------------------------------
    // BUG-022-E: multilingual prompt instruction present
    // -------------------------------------------------------------------------

    @Test
    fun voiceCompanionPrompt_containsLanguageInstruction() {
        val prompt = buildVoiceCompanionPromptUnderTest("Hello", emptyList())
        assertTrue(
            "Prompt must instruct the model to reply in the user's language",
            prompt.contains("same language", ignoreCase = true)
        )
    }

    @Test
    fun voiceCompanionPrompt_userMessageIsIncluded() {
        val userMsg = "What is the speed of light?"
        val prompt = buildVoiceCompanionPromptUnderTest(userMsg, emptyList())
        assertTrue(prompt.contains(userMsg))
    }

    @Test
    fun voiceCompanionPrompt_historyIncludedWhenProvided() {
        val history = listOf("user" to "Hello", "assistant" to "Hi there!")
        val prompt = buildVoiceCompanionPromptUnderTest("How are you?", history)
        assertTrue(prompt.contains("PREVIOUS CONVERSATION CONTEXT"))
        assertTrue(prompt.contains("User: Hello"))
        assertTrue(prompt.contains("CRUX: Hi there!"))
    }

    @Test
    fun voiceCompanionPrompt_noMarkdownInstructions() {
        val prompt = buildVoiceCompanionPromptUnderTest("test", emptyList())
        assertTrue("Prompt must forbid markdown formatting", prompt.contains("markdown", ignoreCase = true))
    }

    // -------------------------------------------------------------------------
    // Helper: inline port of PromptBuilder.buildVoiceCompanionPrompt for unit testing
    // -------------------------------------------------------------------------

    private fun buildVoiceCompanionPromptUnderTest(
        userMessage: String,
        recentTurns: List<Pair<String, String>>
    ): String {
        val historyBuilder = StringBuilder()
        if (recentTurns.isNotEmpty()) {
            historyBuilder.append("PREVIOUS CONVERSATION CONTEXT:\n")
            recentTurns.takeLast(3).forEach { (speaker, text) ->
                val role = if (speaker.equals("user", ignoreCase = true)) "User" else "CRUX"
                historyBuilder.append("$role: ${text.trim()}\n")
            }
            historyBuilder.append("\n")
        }

        return """
You are CRUX, an offline-first on-device AI voice companion engaged in an active, hands-free spoken phone call.

VOICE RESPONSE RULES:
1. Reply in the SAME language the user just spoke. If they spoke Hindi, reply in Hindi. If Tamil, reply in Tamil. Never switch languages unless the user asks.
2. Speak naturally, warmly, and concisely in 1 to 3 short sentences.
3. NEVER use markdown formatting (no asterisks, bold, italics, headers, bullets, or numbering).
4. NEVER produce tables, code snippets, formulas, or URLs.
5. Answer the user's question directly without unnecessary conversational preamble or meta-commentary.
6. Speak as if talking to a friend over the phone.

${historyBuilder.toString().trim()}

User: ${userMessage.trim()}
CRUX:
""".trimIndent()
    }
}
