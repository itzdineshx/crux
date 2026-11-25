package com.openfield.app.feature.voice.engine

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.openfield.app.feature.voice.VoiceInputState
import com.openfield.app.feature.voice.VoiceLanguageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Dedicated abstraction for speech-to-text engines in OpenField.
 * Decouples speech recognition from generative LLM inference (Gemma 4 E2B IT).
 */
interface SpeechToTextEngine {
    val state: StateFlow<VoiceInputState>
    val rmsDb: StateFlow<Float>
    val partialText: StateFlow<String>
    val isUsingOnlineFallback: StateFlow<Boolean>
    fun isAvailable(): Boolean
    fun startListening(locale: Locale = Locale.getDefault(), onResult: (String) -> Unit)
    fun stopListening()
    fun cancelListening()
    fun release()
}

/**
 * Android system speech-to-text adapter (offline-first).
 * - Always uses SpeechRecognizer.createSpeechRecognizer(context).
 * - Always prefers on-device offline recognition (`EXTRA_PREFER_OFFLINE = true`) first.
 * - For English, tries available offline English variants before reporting missing.
 * - When `VoiceLanguageManager.allowOnlineFallback` is enabled and no offline pack exists on
 *   the device (e.g., pending English or languages without an offline pack like Tamil), falls
 *   back transparently to standard Android speech recognition (surfaced via `isUsingOnlineFallback`).
 */
class SystemSpeechToTextEngine(
    private val context: Context,
    private val languageManager: VoiceLanguageManager? = null
) : SpeechToTextEngine {

    private val tag = "OpenFieldVoice"
    private var speechRecognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow<VoiceInputState>(VoiceInputState.Idle)
    override val state: StateFlow<VoiceInputState> = _state.asStateFlow()

    private val _rmsDb = MutableStateFlow(0f)
    override val rmsDb: StateFlow<Float> = _rmsDb.asStateFlow()

    private val _partialText = MutableStateFlow("")
    override val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _isUsingOnlineFallback = MutableStateFlow(false)
    override val isUsingOnlineFallback: StateFlow<Boolean> = _isUsingOnlineFallback.asStateFlow()

    private var onTextCallback: ((String) -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var accumulatedSpeech = ""
    private var isListeningSessionActive = false
    private var currentLocale: Locale = Locale.getDefault()
    private var requestedLocale: Locale = Locale.getDefault()
    private var requestedTag: String = "en-IN"
    private var workingEnglishTag: String? = null
    private val triedEnglishTags = mutableSetOf<String>()
    private var hasTriedOnlineFallback = false
    private var currentPreferOffline = true
    private var hasRetriedBusy = false

    companion object {
        private val ENGLISH_FALLBACK_TAGS = listOf("en-IN", "en-US", "en-GB", "en")
    }

    private var commitRunnable: Runnable? = null
    private var watchdogRunnable: Runnable? = null
    private var recognizerCallbackReceived = false

    override fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    private fun recreateRecognizer(): SpeechRecognizer {
        destroyRecognizer()
        Log.i(tag, "Creating standard speech recognizer via createSpeechRecognizer(context)")
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer
        return recognizer
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.w(tag, "Exception destroying SpeechRecognizer", e)
        }
        speechRecognizer = null
    }

    // -----------------------------------------------------------------
    // Watchdog
    // -----------------------------------------------------------------

    private fun scheduleWatchdog() {
        recognizerCallbackReceived = false
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = Runnable {
            if (!recognizerCallbackReceived && isListeningSessionActive) {
                Log.e(tag, "WATCHDOG: recognizer did not respond within 3 s — silent service failure")
                isListeningSessionActive = false
                destroyRecognizer()
                _state.value = VoiceInputState.Error("Speech service did not respond. Please try again.")
            }
        }
        mainHandler.postDelayed(watchdogRunnable!!, 3000L)
    }

    private fun cancelWatchdog() {
        recognizerCallbackReceived = true
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = null
    }

    private fun cancelCommitTimer() {
        commitRunnable?.let { mainHandler.removeCallbacks(it) }
        commitRunnable = null
    }

    private fun scheduleCommit(delayMs: Long = 850L) {
        cancelCommitTimer()
        commitRunnable = Runnable { commitAccumulatedSpeech() }
        mainHandler.postDelayed(commitRunnable!!, delayMs)
    }

    private fun commitAccumulatedSpeech() {
        cancelCommitTimer()
        if (!isListeningSessionActive) return
        isListeningSessionActive = false

        val finalResult = accumulatedSpeech.trim()
        accumulatedSpeech = ""
        _partialText.value = ""
        _rmsDb.value = 0f
        _state.value = VoiceInputState.Idle

        try { speechRecognizer?.stopListening() } catch (_: Exception) {}

        if (finalResult.isNotBlank()) {
            Log.i(tag, "Speech committed: '${finalResult.take(80)}'")
            onTextCallback?.invoke(finalResult)
        }
    }

    // -----------------------------------------------------------------
    // Speech merging
    // -----------------------------------------------------------------

    private fun mergeSpeechSegments(existing: String, incoming: String): String {
        val e = existing.trim()
        val i = incoming.trim()
        if (e.isBlank()) return i
        if (i.isBlank()) return e

        val lE = e.lowercase()
        val lI = i.lowercase()

        if (lI.startsWith(lE)) return i
        if (lE.endsWith(lI) || lE == lI) return e

        val eWords = e.split("\\s+".toRegex())
        val iWords = i.split("\\s+".toRegex())
        if (eWords.isNotEmpty() && iWords.isNotEmpty() && eWords.last().lowercase() == iWords.first().lowercase()) {
            val tail = iWords.drop(1).joinToString(" ")
            return if (tail.isNotBlank()) "$e $tail" else e
        }
        return "$e $i"
    }

    // -----------------------------------------------------------------
    // Intent construction — STRICTLY OFFLINE ONLY
    // -----------------------------------------------------------------

    fun createRecognizerIntent(locale: Locale, preferOffline: Boolean = true): Intent {
        val languageTag = locale.toLanguageTag()
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra("android.speech.extra.PREFER_OFFLINE", preferOffline)
        }
    }

    // -----------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------

    override fun startListening(locale: Locale, onResult: (String) -> Unit) {
        if (!isAvailable()) {
            Log.e(tag, "isRecognitionAvailable()=false")
            _state.value = VoiceInputState.NoSpeechService
            return
        }

        cancelCommitTimer()
        accumulatedSpeech = ""
        isListeningSessionActive = true
        hasRetriedBusy = false
        hasTriedOnlineFallback = false
        onTextCallback = onResult
        requestedLocale = locale
        requestedTag = locale.toLanguageTag()
        triedEnglishTags.clear()

        val canUseOnlineFallback = languageManager?.allowOnlineFallback?.value == true &&
            languageManager.getNetworkState() != com.openfield.app.feature.voice.VoiceNetworkState.DISCONNECTED
        val knownStatus = languageManager?.getStatus(VoiceLanguageManager.findByTag(requestedTag).tag)

        // If device has no offline pack at all for this language (Unsupported) and online fallback is enabled,
        // skip the guaranteed error-13 offline probe and start directly in standard mode.
        val startPreferOffline = !(canUseOnlineFallback && knownStatus is com.openfield.app.feature.voice.VoiceLanguageStatus.Unsupported)
        currentPreferOffline = startPreferOffline
        _isUsingOnlineFallback.value = !startPreferOffline

        val initialLocale = if (startPreferOffline && locale.language.equals("en", ignoreCase = true) && workingEnglishTag != null) {
            Locale.forLanguageTag(workingEnglishTag!!)
        } else {
            locale
        }
        currentLocale = initialLocale
        if (initialLocale.language.equals("en", ignoreCase = true)) {
            triedEnglishTags.add(initialLocale.toLanguageTag())
        }

        Log.i(tag, "startListening: requested=$requestedTag active=${initialLocale.toLanguageTag()} preferOffline=$startPreferOffline")

        mainHandler.post {
            if (!isListeningSessionActive) return@post
            try {
                val recognizer = recreateRecognizer()
                recognizer.setRecognitionListener(buildListener(initialLocale))
                val intent = createRecognizerIntent(initialLocale, preferOffline = startPreferOffline)
                recognizer.startListening(intent)
                _state.value = VoiceInputState.Listening
                scheduleWatchdog()
            } catch (e: Exception) {
                Log.e(tag, "Failed to start listening attempt", e)
                isListeningSessionActive = false
                _state.value = VoiceInputState.Error(e.message ?: "Failed to start speech recognition")
            }
        }
    }

    override fun stopListening() {
        cancelWatchdog()
        cancelCommitTimer()
        if (accumulatedSpeech.isNotBlank()) {
            commitAccumulatedSpeech()
        } else {
            isListeningSessionActive = false
            _state.value = VoiceInputState.Idle
            mainHandler.post {
                try { speechRecognizer?.stopListening() } catch (_: Exception) {}
            }
        }
    }

    override fun cancelListening() {
        cancelWatchdog()
        cancelCommitTimer()
        accumulatedSpeech = ""
        _partialText.value = ""
        _rmsDb.value = 0f
        isListeningSessionActive = false
        _state.value = VoiceInputState.Idle
        mainHandler.post {
            try { speechRecognizer?.cancel() } catch (_: Exception) {}
        }
    }

    override fun release() {
        cancelWatchdog()
        cancelCommitTimer()
        accumulatedSpeech = ""
        isListeningSessionActive = false
        _state.value = VoiceInputState.Idle
        mainHandler.post {
            destroyRecognizer()
        }
    }

    // -----------------------------------------------------------------
    // RecognitionListener
    // -----------------------------------------------------------------

    private fun buildListener(locale: Locale): RecognitionListener = object : RecognitionListener {

        override fun onReadyForSpeech(params: Bundle?) {
            cancelWatchdog()
            val activeTag = locale.toLanguageTag()
            Log.i(tag, "onReadyForSpeech: locale=$activeTag preferOffline=$currentPreferOffline")
            _state.value = VoiceInputState.Listening
            if (accumulatedSpeech.isBlank()) _partialText.value = ""
            _rmsDb.value = 0f
        }

        override fun onBeginningOfSpeech() {
            cancelWatchdog()
            if (currentPreferOffline) {
                val activeTag = locale.toLanguageTag()
                if (locale.language.equals("en", ignoreCase = true)) {
                    workingEnglishTag = activeTag
                    languageManager?.recordWorkingEnglishTag(activeTag)
                }
                languageManager?.recordRuntimeObservation(requestedTag, isInstalled = true)
            }
            _state.value = VoiceInputState.Listening
            cancelCommitTimer()
        }

        override fun onRmsChanged(rmsdB: Float) {
            _rmsDb.value = rmsdB
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _state.value = VoiceInputState.Processing
            _rmsDb.value = 0f
        }

        override fun onError(error: Int) {
            cancelWatchdog()
            Log.w(tag, "onError: code=$error locale=${locale.toLanguageTag()}")
            _rmsDb.value = 0f

            // Trailing silence after user spoke — commit accumulated speech
            if (accumulatedSpeech.isNotBlank() &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                Log.i(tag, "Trailing silence with speech — committing: '${accumulatedSpeech.take(60)}'")
                commitAccumulatedSpeech()
                return
            }

            // Error 12 (ERROR_LANGUAGE_NOT_SUPPORTED) or 13 (ERROR_LANGUAGE_UNAVAILABLE)
            if (error == 12 || error == 13) {
                if (currentPreferOffline && locale.language.equals("en", ignoreCase = true)) {
                    val nextCandidate = ENGLISH_FALLBACK_TAGS.firstOrNull { candidate ->
                        triedEnglishTags.none { it.equals(candidate, ignoreCase = true) }
                    }
                    if (nextCandidate != null && isListeningSessionActive) {
                        triedEnglishTags.add(nextCandidate)
                        val nextLocale = Locale.forLanguageTag(nextCandidate)
                        currentLocale = nextLocale
                        Log.i(tag, "Offline ${locale.toLanguageTag()} unavailable (code=$error) — trying $nextCandidate offline")
                        mainHandler.post {
                            if (!isListeningSessionActive) return@post
                            try {
                                val recognizer = recreateRecognizer()
                                recognizer.setRecognitionListener(buildListener(nextLocale))
                                recognizer.startListening(createRecognizerIntent(nextLocale, preferOffline = true))
                                scheduleWatchdog()
                            } catch (e: Exception) {
                                Log.e(tag, "Fallback offline locale $nextCandidate failed", e)
                                isListeningSessionActive = false
                                _state.value = VoiceInputState.Error(e.message ?: "Speech recognition error")
                            }
                        }
                        return
                    }
                    workingEnglishTag = null
                    languageManager?.clearWorkingEnglishTag()
                }

                if (currentPreferOffline) {
                    languageManager?.recordRuntimeObservation(requestedTag, isInstalled = false)
                }

                val canFallbackOnline = currentPreferOffline &&
                    !hasTriedOnlineFallback &&
                    languageManager?.allowOnlineFallback?.value == true &&
                    languageManager.getNetworkState() != com.openfield.app.feature.voice.VoiceNetworkState.DISCONNECTED

                if (canFallbackOnline && isListeningSessionActive) {
                    hasTriedOnlineFallback = true
                    currentPreferOffline = false
                    _isUsingOnlineFallback.value = true
                    val onlineLocale = requestedLocale
                    currentLocale = onlineLocale
                    Log.i(tag, "Offline pack unavailable for $requestedTag — switching to standard recognition (online fallback enabled)")
                    mainHandler.post {
                        if (!isListeningSessionActive) return@post
                        try {
                            val recognizer = recreateRecognizer()
                            recognizer.setRecognitionListener(buildListener(onlineLocale))
                            recognizer.startListening(createRecognizerIntent(onlineLocale, preferOffline = false))
                            scheduleWatchdog()
                        } catch (e: Exception) {
                            Log.e(tag, "Online fallback recognition start failed", e)
                            isListeningSessionActive = false
                            _state.value = VoiceInputState.Error(e.message ?: "Speech recognition error")
                        }
                    }
                    return
                }

                val voiceLang = VoiceLanguageManager.findByTag(requestedTag)
                isListeningSessionActive = false
                destroyRecognizer()
                _state.value = VoiceInputState.PackMissing(voiceLang.tag, voiceLang.displayName)
                return
            }

            // ERROR_RECOGNIZER_BUSY (8): Retry once
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && !hasRetriedBusy) {
                hasRetriedBusy = true
                Log.w(tag, "ERROR_RECOGNIZER_BUSY — retrying once after 400 ms")
                mainHandler.postDelayed({
                    if (isListeningSessionActive) {
                        try {
                            val recognizer = recreateRecognizer()
                            recognizer.setRecognitionListener(buildListener(locale))
                            recognizer.startListening(createRecognizerIntent(locale, preferOffline = currentPreferOffline))
                            scheduleWatchdog()
                        } catch (e: Exception) {
                            _state.value = VoiceInputState.Error("Speech recognition is busy. Please try again.")
                        }
                    }
                }, 400L)
                return
            }

            // ERROR_TOO_MANY_REQUESTS (10): Back off and retry once
            if (error == 10 && !hasRetriedBusy) {
                hasRetriedBusy = true
                Log.w(tag, "ERROR_TOO_MANY_REQUESTS (10) — backing off and retrying once")
                mainHandler.postDelayed({
                    if (isListeningSessionActive) {
                        try {
                            val recognizer = recreateRecognizer()
                            recognizer.setRecognitionListener(buildListener(locale))
                            recognizer.startListening(createRecognizerIntent(locale, preferOffline = currentPreferOffline))
                            scheduleWatchdog()
                        } catch (e: Exception) {
                            _state.value = VoiceInputState.Error("Speech service is busy. Please try again.")
                        }
                    }
                }, 500L)
                return
            }

            isListeningSessionActive = false
            destroyRecognizer()

            val errorMessage = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone access."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER, 11 -> "Speech service problem, try again"
                SpeechRecognizer.ERROR_CLIENT -> "Speech recognizer state error. Please try again."
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    "I did not catch that. Please speak again."
                else -> "Speech recognition error ($error). Please try again."
            }
            _state.value = VoiceInputState.Error(errorMessage)
        }

        override fun onResults(results: Bundle?) {
            cancelWatchdog()
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val topMatch = matches?.firstOrNull()?.trim().orEmpty()
            Log.i(tag, "onResults: '$topMatch'")

            if (topMatch.isNotBlank()) {
                accumulatedSpeech = mergeSpeechSegments(accumulatedSpeech, topMatch)
                _partialText.value = accumulatedSpeech
                commitAccumulatedSpeech()
            } else if (accumulatedSpeech.isNotBlank()) {
                commitAccumulatedSpeech()
            } else {
                _state.value = VoiceInputState.Idle
                isListeningSessionActive = false
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            cancelWatchdog()
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotBlank()) {
                val preview = mergeSpeechSegments(accumulatedSpeech, partial)
                _partialText.value = preview
                _state.value = VoiceInputState.Listening
                scheduleCommit(delayMs = 1100L)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
