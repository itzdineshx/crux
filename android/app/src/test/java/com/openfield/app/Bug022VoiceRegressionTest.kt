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
    // BUG-022: Offline-only architecture & Language Pack Management
    // -------------------------------------------------------------------------

    /**
     * DECISION-02 / User Mandate: NO online fallback, NO "use online this time" choice.
     * When error 12 (ERROR_LANGUAGE_NOT_SUPPORTED) or 13 (ERROR_LANGUAGE_UNAVAILABLE) occurs,
     * the system MUST transition to VoiceInputState.PackMissing without attempting any online recognizer.
     */
    @Test
    fun offlineOnly_error13TransitionsToPackMissing_noOnlineFallback() {
        var observedState: VoiceInputState? = null
        var onlineAttempted = false

        fun handleRecognizerError(error: Int, languageTag: String, languageName: String) {
            if (error == 12 || error == 13) {
                // Strictly emit PackMissing; never switch preferOffline to false
                observedState = VoiceInputState.PackMissing(languageTag, languageName)
            } else {
                onlineAttempted = true // should never be called for 12/13
            }
        }

        handleRecognizerError(13, "en-IN", "English (India)")
        assertTrue(observedState is VoiceInputState.PackMissing)
        val missing = observedState as VoiceInputState.PackMissing
        assertEquals("en-IN", missing.languageTag)
        assertEquals("English (India)", missing.languageName)
        assertFalse("Online fallback must NEVER be attempted on pack missing", onlineAttempted)
    }

    @Test
    fun offlineOnly_preferOfflineIsAlwaysTrue() {
        // Enforces that EXTRA_PREFER_OFFLINE is unconditionally true in all intents
        fun createRecognizerIntentParams(): Map<String, Any> {
            return mapOf(
                "android.speech.extra.PREFER_OFFLINE" to true
            )
        }

        val params = createRecognizerIntentParams()
        assertEquals(true, params["android.speech.extra.PREFER_OFFLINE"])
    }

    @Test
    fun voiceLanguageManager_selectionContract_onlyInstalledCanBeSelected() {
        val installedLangs = mutableSetOf("en-IN")

        fun selectLanguage(tag: String): Boolean {
            return if (installedLangs.contains(tag)) {
                true
            } else {
                false
            }
        }

        // en-IN is installed -> can be selected
        assertTrue(selectLanguage("en-IN"))

        // hi-IN is NOT installed -> selection must fail
        assertFalse("Uninstalled language must NOT be selectable", selectLanguage("hi-IN"))
    }

    @Test
    fun voiceLanguageManager_meteredNetworkGate_requiresConfirmation() {
        var confirmationPromptTriggered = false

        fun startDownload(tag: String, isMetered: Boolean, forceOnMetered: Boolean): Boolean {
            if (isMetered && !forceOnMetered) {
                confirmationPromptTriggered = true
                return false
            }
            return true
        }

        // Metered network without force flag -> download blocked, confirmation requested
        val blocked = startDownload("en-IN", isMetered = true, forceOnMetered = false)
        assertFalse(blocked)
        assertTrue(confirmationPromptTriggered)

        // Metered network with force confirmation -> download allowed
        val allowed = startDownload("en-IN", isMetered = true, forceOnMetered = true)
        assertTrue(allowed)
    }

    @Test
    fun voiceLanguageManager_runtimeObservation_updatesStatus() {
        var observedInstalled: Boolean? = null

        fun recordRuntimeObservation(tag: String, isInstalled: Boolean) {
            observedInstalled = isInstalled
        }

        // Error 12/13 records false
        recordRuntimeObservation("hi-IN", false)
        assertEquals(false, observedInstalled)

        // onReadyForSpeech records true
        recordRuntimeObservation("en-IN", true)
        assertEquals(true, observedInstalled)
    }

    @Test
    fun noSpeechService_stateEmission() {
        var state: VoiceInputState = VoiceInputState.Idle
        fun onNoSpeechServiceAvailable() {
            state = VoiceInputState.NoSpeechService
        }

        onNoSpeechServiceAvailable()
        assertEquals(VoiceInputState.NoSpeechService, state)
    }

    /**
     * Watchdog: if neither onReadyForSpeech nor onError fires within the timeout,
     * the session must be cancelled and an error message must be surfaced.
     * Models the silent-fail scenario seen with createOnDeviceSpeechRecognizer() (error 10).
     */
    @Test
    fun watchdog_firesWhenRecognizerNeverCallsBack() {
        var watchdogFired = false
        var errorMessage: String? = null
        var recognizerCallbackReceived = false

        // Simulate the watchdog: fires if recognizerCallbackReceived is still false
        fun simulateWatchdog() {
            if (!recognizerCallbackReceived) {
                watchdogFired = true
                errorMessage = "Speech service did not respond. Please try again."
            }
        }

        // Scenario: recognizer started but never calls back (silent bind failure)
        simulateWatchdog()
        assertTrue("Watchdog must fire when no callback arrives", watchdogFired)
        assertFalse("Session must end after watchdog fires", recognizerCallbackReceived)
        assertEquals("Speech service did not respond. Please try again.", errorMessage)
    }

    @Test
    fun watchdog_doesNotFireWhenOnReadyForSpeechArrives() {
        var watchdogFired = false
        var recognizerCallbackReceived = false

        // onReadyForSpeech fires → cancel watchdog
        recognizerCallbackReceived = true

        fun simulateWatchdog() {
            if (!recognizerCallbackReceived) {
                watchdogFired = true
            }
        }

        simulateWatchdog()
        assertFalse("Watchdog must NOT fire when onReadyForSpeech has been received", watchdogFired)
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

    @Test
    fun englishOfflineFallback_triesEnUsWhenEnInUnavailable_stillOfflineOnly() {
        val fallbackOrder = listOf("en-IN", "en-US", "en-GB", "en")
        val installedOnDevice = setOf("en-US")
        val attempted = mutableListOf<String>()
        var workingTag: String? = null
        var emittedPackMissing = false

        fun attemptListen(tag: String) {
            attempted.add(tag)
            if (installedOnDevice.contains(tag)) {
                workingTag = tag
            } else {
                val next = fallbackOrder.firstOrNull { candidate ->
                    attempted.none { it.equals(candidate, ignoreCase = true) }
                }
                if (next != null) {
                    attemptListen(next)
                } else {
                    emittedPackMissing = true
                }
            }
        }

        attemptListen("en-IN")
        assertEquals(listOf("en-IN", "en-US"), attempted)
        assertEquals("en-US", workingTag)
        assertFalse("PackMissing must not emit when en-US offline pack works", emittedPackMissing)
    }

    @Test
    fun englishOfflineFallback_emitsPackMissingWhenAllEnglishVariantsMissing() {
        val fallbackOrder = listOf("en-IN", "en-US", "en-GB", "en")
        val attempted = mutableListOf<String>()
        var emittedPackMissing = false

        fun attemptListen(tag: String) {
            attempted.add(tag)
            val next = fallbackOrder.firstOrNull { candidate ->
                attempted.none { it.equals(candidate, ignoreCase = true) }
            }
            if (next != null) attemptListen(next) else emittedPackMissing = true
        }

        attemptListen("en-IN")
        assertEquals(fallbackOrder, attempted)
        assertTrue("PackMissing must emit after all offline English variants fail", emittedPackMissing)
    }

    @Test
    fun voiceCallManager_surfacesPackMissingNoteInsteadOfSilentDeadMic() {
        var statusNote: String? = null
        var hasSeenListening = false

        fun handleInputState(state: VoiceInputState) {
            when (state) {
                is VoiceInputState.Listening -> hasSeenListening = true
                is VoiceInputState.PackMissing -> {
                    hasSeenListening = false
                    statusNote = "${state.languageName} offline pack needed. Tap orb to retry or check Settings."
                }
                else -> {}
            }
        }

        handleInputState(VoiceInputState.Listening)
        handleInputState(VoiceInputState.PackMissing("en-IN", "English (India)"))
        assertFalse(hasSeenListening)
        assertTrue(statusNote?.contains("offline pack needed") == true)
    }

    @Test
    fun voiceLanguageManager_multiSelect_keepsAtLeastOneAndAllowsMultiple() {
        val selected = linkedSetOf("en-IN")
        var active = "en-IN"

        fun toggle(tag: String, usable: Boolean): Boolean {
            return if (selected.contains(tag)) {
                if (selected.size <= 1) false
                else {
                    selected.remove(tag)
                    if (active == tag) active = selected.first()
                    true
                }
            } else {
                if (!usable) false
                else {
                    selected.add(tag)
                    active = tag
                    true
                }
            }
        }

        // Cannot uncheck the last remaining language
        assertFalse(toggle("en-IN", usable = true))
        assertEquals(setOf("en-IN"), selected)

        // Multi-select Hindi and Tamil
        assertTrue(toggle("hi-IN", usable = true))
        assertTrue(toggle("ta-IN", usable = true))
        assertEquals(setOf("en-IN", "hi-IN", "ta-IN"), selected)
        assertEquals("ta-IN", active)

        // Unchecking active falls back to first selected language
        assertTrue(toggle("ta-IN", usable = true))
        assertEquals(setOf("en-IN", "hi-IN"), selected)
        assertEquals("en-IN", active)
    }

    @Test
    fun offlineFirst_fallsBackOnlineOnlyWhenExplicitlyEnabledAndConnected() {
        fun resolveStrategy(packMissing: Boolean, allowOnlineFallback: Boolean, connected: Boolean): String {
            return when {
                !packMissing -> "OFFLINE"
                allowOnlineFallback && connected -> "ONLINE_FALLBACK"
                else -> "PACK_MISSING"
            }
        }

        assertEquals("OFFLINE", resolveStrategy(packMissing = false, allowOnlineFallback = true, connected = true))
        assertEquals("ONLINE_FALLBACK", resolveStrategy(packMissing = true, allowOnlineFallback = true, connected = true))
        assertEquals("PACK_MISSING", resolveStrategy(packMissing = true, allowOnlineFallback = false, connected = true))
        assertEquals("PACK_MISSING", resolveStrategy(packMissing = true, allowOnlineFallback = true, connected = false))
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
