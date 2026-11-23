package com.openfield.app.feature.voice.call

import android.content.Context
import android.media.AudioManager
import android.util.Log
import com.openfield.app.feature.ai.mode.AiOrchestrator
import com.openfield.app.feature.voice.SpeechSynthesisManager
import com.openfield.app.feature.voice.VoiceInputManager
import com.openfield.app.feature.voice.VoiceInputState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID

/**
 * Orchestrates a continuous hands-free phone-call style conversation with the local AI.
 * Handles the seamless autonomous loop:
 *   LISTENING -> THINKING -> STREAMING TTS (SPEAKING) -> LISTENING
 * With instant "Barge-in" interruption, audio amplitude tracking, and sentence-pipelined playback.
 */
class VoiceCallManager(
    private val context: Context,
    private val orchestrator: AiOrchestrator,
    private val voiceInputManager: VoiceInputManager,
    private val speechSynthesisManager: SpeechSynthesisManager,
    private val externalScope: CoroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
) {
    private val tag = "VoiceCallManager"
    val callSessionId: String = "voice_call_" + UUID.randomUUID().toString().take(8)
    val speechSynthesis: SpeechSynthesisManager get() = speechSynthesisManager

    private val _callState = MutableStateFlow<VoiceCallState>(VoiceCallState.Connecting)
    val callState: StateFlow<VoiceCallState> = _callState.asStateFlow()

    private val _turns = MutableStateFlow<List<VoiceCallTurn>>(emptyList())
    val turns: StateFlow<List<VoiceCallTurn>> = _turns.asStateFlow()

    private val _durationSeconds = MutableStateFlow(0)
    val durationSeconds: StateFlow<Int> = _durationSeconds.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isSpeakerphoneOn = MutableStateFlow(true)
    val isSpeakerphoneOn: StateFlow<Boolean> = _isSpeakerphoneOn.asStateFlow()

    private var timerJob: Job? = null
    private var generationJob: Job? = null
    private var inputObserverJob: Job? = null
    private var isGenerationFinished = false
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    init {
        speechSynthesisManager.onSpeakingFinished = {
            externalScope.launch {
                onSpeechFinished()
            }
        }
    }

    fun startCall() {
        if (_callState.value != VoiceCallState.Connecting && _callState.value != VoiceCallState.Ended) {
            return
        }

        _callState.value = VoiceCallState.Connecting
        _durationSeconds.value = 0
        startTimer()

        // Enable speakerphone mode for comfortable hands-free conversation
        setSpeakerphone(true)

        externalScope.launch {
            // Await AI engine readiness
            if (!orchestrator.awaitReady()) {
                Log.w(tag, "AI engine not ready for voice call")
            }
            transitionToListening()
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = externalScope.launch {
            while (isActive) {
                delay(1000)
                if (_callState.value !is VoiceCallState.Paused && _callState.value !is VoiceCallState.Ended) {
                    _durationSeconds.value += 1
                }
            }
        }
    }

    private fun transitionToListening() {
        if (_callState.value is VoiceCallState.Ended || _callState.value is VoiceCallState.Paused) {
            return
        }

        if (_isMuted.value) {
            _callState.value = VoiceCallState.Listening(userSpeech = "(Microphone muted)", rmsDb = 0f)
            return
        }

        _callState.value = VoiceCallState.Listening()

        observeInputAudio()

        voiceInputManager.startListening { query ->
            externalScope.launch {
                handleUserSpeechResult(query)
            }
        }
    }

    private fun observeInputAudio() {
        inputObserverJob?.cancel()
        inputObserverJob = externalScope.launch {
            // Track whether the recognizer has actually reached the Listening state at least once.
            // Without this guard, the observer fires immediately with the recognizer's initial Idle
            // value, delays 400 ms, then calls startListening() a second time — which invokes
            // recreateRecognizer() and destroys the first recognizer before it can process any speech.
            var hasSeenListening = false

            combine(
                voiceInputManager.rmsDb,
                voiceInputManager.partialText,
                voiceInputManager.state
            ) { rms, partial, inputState ->
                Triple(rms, partial, inputState)
            }.collect { (rms, partial, inputState) ->
                val current = _callState.value
                if (current is VoiceCallState.Listening) {
                    _callState.value = VoiceCallState.Listening(
                        userSpeech = partial,
                        rmsDb = if (inputState is VoiceInputState.Listening) rms else 0f
                    )

                    if (inputState is VoiceInputState.Listening) {
                        hasSeenListening = true
                    }

                    // Hands-free continuity: if the recognizer timed out on silence without a query,
                    // restart it automatically — but only after it was genuinely active (hasSeenListening).
                    // This prevents the initial Idle→restart race that destroyed the first recognizer.
                    if (hasSeenListening && (inputState is VoiceInputState.Idle || inputState is VoiceInputState.Error)) {
                        hasSeenListening = false
                        delay(400)
                        if (_callState.value is VoiceCallState.Listening && !_isMuted.value) {
                            voiceInputManager.startListening { query ->
                                externalScope.launch {
                                    handleUserSpeechResult(query)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun handleUserSpeechResult(query: String) {
        val currentState = _callState.value
        // Only accept user speech if we are actively in Listening mode, or if user speaks during Speaking (barge-in)
        if (currentState !is VoiceCallState.Listening && currentState !is VoiceCallState.Speaking) {
            return
        }

        inputObserverJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            if (currentState is VoiceCallState.Listening) {
                delay(300)
                transitionToListening()
            }
            return
        }

        // Record User Turn
        val userTurn = VoiceCallTurn(role = "user", text = trimmed)
        _turns.value = _turns.value + userTurn

        processAiTurn(trimmed)
    }

    private fun processAiTurn(userQuery: String) {
        voiceInputManager.stopListening()
        speechSynthesisManager.stop()
        isGenerationFinished = false
        _callState.value = VoiceCallState.Thinking(userQuery)

        generationJob?.cancel()
        generationJob = externalScope.launch {
            val accumulated = StringBuilder()
            var currentSentence = ""

            val sentenceBuffer = SentenceStreamingBuffer { sentence, isFirst ->
                currentSentence = sentence
                _callState.value = VoiceCallState.Speaking(
                    spokenSentence = currentSentence,
                    fullResponse = accumulated.toString()
                )
                speechSynthesisManager.speakSentence(sentence, isFirst = isFirst)
            }

            try {
                val recentHistory = _turns.value.takeLast(4).map { it.role to it.text }
                orchestrator.streamVoiceCompanion(
                    sessionId = callSessionId,
                    userMessage = userQuery,
                    recentTurns = recentHistory
                ).collect { token ->
                    accumulated.append(token)
                    sentenceBuffer.appendToken(token)
                }

                // Flush whatever remains at stream completion
                sentenceBuffer.flush()
                isGenerationFinished = true

                // Record Assistant Turn
                val fullAnswer = accumulated.toString().trim()
                if (fullAnswer.isNotBlank()) {
                    val assistantTurn = VoiceCallTurn(role = "assistant", text = fullAnswer)
                    _turns.value = _turns.value + assistantTurn
                }

                // If TTS has already finished speaking or nothing was spoken, transition back to listening
                if (!speechSynthesisManager.isSpeaking.value || sentenceBuffer.emittedCount == 0) {
                    transitionToListening()
                }
            } catch (e: CancellationException) {
                isGenerationFinished = true
                Log.i(tag, "Generation cancelled by user barge-in")
            } catch (e: Exception) {
                isGenerationFinished = true
                Log.e(tag, "Voice generation error", e)
                transitionToListening()
            }
        }
    }

    private fun onSpeechFinished() {
        val current = _callState.value
        // Only return to listening once TTS has finished AND the model has completed generation
        if (current is VoiceCallState.Speaking && isGenerationFinished) {
            transitionToListening()
        }
    }

    /**
     * User interruption / Barge-in: immediately stops TTS audio, cancels generation, and opens mic.
     */
    fun interrupt() {
        isGenerationFinished = true
        generationJob?.cancel()
        speechSynthesisManager.stop()
        transitionToListening()
    }

    fun toggleMute() {
        val newMuted = !_isMuted.value
        _isMuted.value = newMuted
        if (newMuted) {
            voiceInputManager.stopListening()
            if (_callState.value is VoiceCallState.Listening) {
                _callState.value = VoiceCallState.Listening(userSpeech = "(Microphone muted)", rmsDb = 0f)
            }
        } else {
            if (_callState.value is VoiceCallState.Listening) {
                transitionToListening()
            }
        }
    }

    fun togglePause() {
        if (_callState.value is VoiceCallState.Paused) {
            // Resume call
            transitionToListening()
        } else {
            // Pause call
            generationJob?.cancel()
            speechSynthesisManager.stop()
            voiceInputManager.stopListening()
            _callState.value = VoiceCallState.Paused
        }
    }

    fun setSpeakerphone(on: Boolean) {
        _isSpeakerphoneOn.value = on
        try {
            audioManager?.isSpeakerphoneOn = on
        } catch (ignored: Exception) {}
    }

    fun toggleSpeakerphone() {
        setSpeakerphone(!_isSpeakerphoneOn.value)
    }

    fun endCall() {
        if (_callState.value == VoiceCallState.Ended) return
        _callState.value = VoiceCallState.Ended

        timerJob?.cancel()
        generationJob?.cancel()
        inputObserverJob?.cancel()

        speechSynthesisManager.stop()
        voiceInputManager.stopListening()
        setSpeakerphone(false)

        // Persist session to Room so the transcript is immediately available in chat
        val recordedTurns = _turns.value
        if (recordedTurns.isNotEmpty()) {
            externalScope.launch(Dispatchers.IO) {
                try {
                    val db = com.openfield.app.data.local.OpenFieldDatabase.getInstance(context)
                    val firstUserQuery = recordedTurns.firstOrNull { it.role == "user" }?.text ?: "Voice Call"
                    val sessionTitle = firstUserQuery.take(50).trim()
                    val lastTurn = recordedTurns.lastOrNull()?.text ?: ""

                    val sessionEntity = com.openfield.app.data.local.entity.ChatSessionEntity(
                        id = callSessionId,
                        title = sessionTitle,
                        preview = lastTurn.take(80),
                        lastUpdated = System.currentTimeMillis(),
                        messageCount = recordedTurns.size
                    )
                    db.chatDao().insertSession(sessionEntity)

                    recordedTurns.forEach { turn ->
                        val msgEntity = com.openfield.app.data.local.entity.ChatMessageEntity(
                            id = turn.id,
                            sessionId = callSessionId,
                            isUser = (turn.role == "user"),
                            text = turn.text,
                            timestamp = turn.timestamp,
                            isComplete = true
                        )
                        db.chatDao().insertMessage(msgEntity)
                    }
                    Log.i(tag, "Persisted voice call session $callSessionId with ${recordedTurns.size} turns")
                } catch (e: Exception) {
                    Log.e(tag, "Failed to persist voice call turns", e)
                }
            }
        }
    }

    fun release() {
        endCall()
        speechSynthesisManager.release()
        voiceInputManager.release()
    }
}
