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
    val voiceInputManager: VoiceInputManager,
    private val speechSynthesisManager: SpeechSynthesisManager,
    private val externalScope: CoroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
) {
    private val tag = "VoiceCallManager"
    var callSessionId: String = "voice_call_" + UUID.randomUUID().toString().take(8)
        private set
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

    private val _statusNote = MutableStateFlow<String?>(null)
    val statusNote: StateFlow<String?> = _statusNote.asStateFlow()

    val isUsingOnlineFallback: StateFlow<Boolean> = voiceInputManager.isUsingOnlineFallback

    fun switchLanguage(languageTag: String) {
        if (voiceInputManager.languageManager.setActiveLanguage(languageTag)) {
            if (_callState.value is VoiceCallState.Listening && !_isMuted.value) {
                transitionToListening()
            }
        }
    }

    private var timerJob: Job? = null
    private var generationJob: Job? = null
    private var inputObserverJob: Job? = null
    private var packWaitJob: Job? = null
    private var isGenerationFinished = false
    private var hasAutoTriggeredPack = false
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

        callSessionId = "voice_call_" + UUID.randomUUID().toString().take(8)
        _turns.value = emptyList()
        _callState.value = VoiceCallState.Connecting
        _durationSeconds.value = 0
        startTimer()

        // Enable speakerphone mode for comfortable hands-free conversation
        setSpeakerphone(true)

        transitionToListening()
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

    fun retryListening() {
        if (_callState.value is VoiceCallState.Ended) return
        _statusNote.value = null
        if (_callState.value is VoiceCallState.Paused) {
            _callState.value = VoiceCallState.Listening()
        }
        transitionToListening()
    }

    private fun transitionToListening() {
        if (_callState.value is VoiceCallState.Ended || _callState.value is VoiceCallState.Paused) {
            return
        }

        if (_isMuted.value) {
            _statusNote.value = null
            _callState.value = VoiceCallState.Listening(userSpeech = "(Microphone muted)", rmsDb = 0f)
            return
        }

        packWaitJob?.cancel()
        _statusNote.value = null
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
            var consecutiveServiceErrors = 0

            combine(
                voiceInputManager.rmsDb,
                voiceInputManager.partialText,
                voiceInputManager.state
            ) { rms, partial, inputState ->
                Triple(rms, partial, inputState)
            }.collect { (rms, partial, inputState) ->
                val current = _callState.value
                if (current is VoiceCallState.Listening) {
                    if (partial.isNotBlank()) {
                        consecutiveServiceErrors = 0
                        _statusNote.value = null
                    }

                    _callState.value = VoiceCallState.Listening(
                        userSpeech = partial,
                        rmsDb = if (inputState is VoiceInputState.Listening) rms else 0f
                    )

                    when (inputState) {
                        is VoiceInputState.Starting -> {
                            _statusNote.value = "Starting the microphone..."
                        }
                        is VoiceInputState.Listening -> {
                            hasSeenListening = true
                            _statusNote.value = null
                        }
                        is VoiceInputState.Processing -> {
                            _statusNote.value = "Finishing speech recognition..."
                        }
                        is VoiceInputState.PackMissing -> {
                            hasSeenListening = false
                            val langMgr = voiceInputManager.languageManager
                            val isEnglish = inputState.languageTag.startsWith("en", ignoreCase = true)
                            if (isEnglish && !hasAutoTriggeredPack &&
                                langMgr.getNetworkState() == com.openfield.app.feature.voice.VoiceNetworkState.UNMETERED
                            ) {
                                hasAutoTriggeredPack = true
                                langMgr.startDownload(inputState.languageTag, forceOnMetered = false)
                                _statusNote.value = "Preparing offline English voice… Please wait."
                            } else if (langMgr.getStatus(inputState.languageTag) is com.openfield.app.feature.voice.VoiceLanguageStatus.Downloading) {
                                _statusNote.value = "Preparing offline ${inputState.languageName} voice… Please wait."
                            } else {
                                _statusNote.value = "${inputState.languageName} offline pack needed. Tap orb to retry or check Settings."
                            }
                            waitForLanguagePackAndResume(inputState.languageTag)
                        }
                        is VoiceInputState.NoSpeechService -> {
                            hasSeenListening = false
                            _statusNote.value = "Speech recognition service unavailable on this phone."
                        }
                        is VoiceInputState.Idle, is VoiceInputState.Error -> {
                            val isSilenceTimeout = inputState is VoiceInputState.Error &&
                                inputState.message.contains("did not catch", ignoreCase = true)

                            if (isSilenceTimeout) {
                                hasSeenListening = false
                                consecutiveServiceErrors = 0
                                delay(200)
                                if (_callState.value is VoiceCallState.Listening && !_isMuted.value) {
                                    voiceInputManager.startListening { query ->
                                        externalScope.launch {
                                            handleUserSpeechResult(query)
                                        }
                                    }
                                }
                            } else if (inputState is VoiceInputState.Error && !hasSeenListening) {
                                _statusNote.value = "${inputState.message} Tap the orb to retry."
                            } else if (hasSeenListening) {
                                hasSeenListening = false
                                if (inputState is VoiceInputState.Error) {
                                    consecutiveServiceErrors++
                                } else {
                                    consecutiveServiceErrors = 0
                                }

                                if (consecutiveServiceErrors <= 2) {
                                    delay(250)
                                    if (_callState.value is VoiceCallState.Listening && !_isMuted.value) {
                                        voiceInputManager.startListening { query ->
                                            externalScope.launch {
                                                handleUserSpeechResult(query)
                                            }
                                        }
                                    }
                                } else {
                                    val msg = (inputState as? VoiceInputState.Error)?.message
                                        ?: "Speech recognizer paused. Tap orb to retry."
                                    _statusNote.value = "$msg (Tap orb to retry)"
                                }
                            }
                        }
                        else -> {}
                    }
                }
            }
        }
    }

    private fun waitForLanguagePackAndResume(languageTag: String) {
        packWaitJob?.cancel()
        packWaitJob = externalScope.launch {
            voiceInputManager.languageManager.languageStatuses.collect { statuses ->
                val status = statuses[languageTag]
                if (status is com.openfield.app.feature.voice.VoiceLanguageStatus.Installed &&
                    _callState.value is VoiceCallState.Listening &&
                    !_isMuted.value
                ) {
                    _statusNote.value = null
                    transitionToListening()
                    cancel()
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

        val detectedLanguage = voiceInputManager.detectedLanguageTag
        val scriptLanguage = com.openfield.app.feature.voice.speechScriptLanguage(trimmed)
        val replyLanguage = if (scriptLanguage == "hi" && detectedLanguage?.startsWith("mr") == true) {
            detectedLanguage
        } else {
            scriptLanguage ?: detectedLanguage
        }
        processAiTurn(trimmed, replyLanguage)
    }

    private fun processAiTurn(userQuery: String, detectedLanguage: String?) {
        voiceInputManager.cancelListening()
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
                speechSynthesisManager.speakSentence(sentence, isFirst = isFirst, languageTag = detectedLanguage)
            }

            try {
                if (!orchestrator.awaitReady()) {
                    _callState.value = VoiceCallState.Listening()
                    _statusNote.value = "The local AI model is unavailable. Check model setup, then tap the orb to retry."
                    return@launch
                }
                val recentHistory = _turns.value.dropLast(1).takeLast(8).map { it.role to it.text }
                var lastUiUpdate = 0L
                orchestrator.streamVoiceCompanion(
                    userMessage = userQuery,
                    recentTurns = recentHistory,
                    detectedLanguage = detectedLanguage,
                    sessionId = callSessionId
                ).collect { token ->
                    accumulated.append(token)
                    sentenceBuffer.appendToken(token)
                    val now = System.currentTimeMillis()
                    if (now - lastUiUpdate >= 80L) {
                        lastUiUpdate = now
                        val currentSpeaking = _callState.value
                        if (currentSpeaking is VoiceCallState.Speaking) {
                            _callState.value = currentSpeaking.copy(fullResponse = accumulated.toString())
                        }
                    }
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

                // If TTS has already finished speaking (and nothing is pending) or nothing was spoken, transition back to listening
                if (!speechSynthesisManager.isSpeakingOrPending() || sentenceBuffer.emittedCount == 0) {
                    if (fullAnswer.isNotBlank() && sentenceBuffer.emittedCount > 0 && !speechSynthesisManager.isSpeakingOrPending()) {
                        _statusNote.value = "Voice output unavailable for this language offline — check Settings > Text-to-Speech."
                    }
                    transitionToListening()
                }
            } catch (e: CancellationException) {
                isGenerationFinished = true
                Log.i(tag, "Generation cancelled by user barge-in")
            } catch (e: Exception) {
                isGenerationFinished = true
                Log.e(tag, "Voice generation error", e)
                _statusNote.value = "Local AI isn't ready yet. Check model setup or tap orb to retry."
                _callState.value = VoiceCallState.Listening()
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
            voiceInputManager.cancelListening()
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
            _callState.value = VoiceCallState.Listening()
            transitionToListening()
        } else {
            // Pause call
            generationJob?.cancel()
            speechSynthesisManager.stop()
            voiceInputManager.cancelListening()
            _callState.value = VoiceCallState.Paused
        }
    }

    fun setSpeakerphone(on: Boolean) {
        _isSpeakerphoneOn.value = on
        try {
            val am = audioManager ?: return
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                if (on) {
                    val speaker = am.availableCommunicationDevices
                        .firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) am.setCommunicationDevice(speaker)
                } else {
                    am.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = on
            }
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
        packWaitJob?.cancel()

        speechSynthesisManager.stop()
        voiceInputManager.cancelListening()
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
        externalScope.cancel()
    }
}
