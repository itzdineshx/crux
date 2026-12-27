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
    val detectedLanguageTag: String? get() = null
    fun isAvailable(): Boolean
    fun startListening(locale: Locale = Locale.getDefault(), onResult: (String) -> Unit)
    fun stopListening()
    fun cancelListening()
    fun release()
}

/**
 * Android system speech-to-text adapter (offline-first).
 * - Uses the on-device recognizer unless the user explicitly enables online fallback.
 * - Offline recognition requires an available on-device Android service.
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
    private var attemptId = 0
    private var autoSwitchDisabled = false
    private var autoSwitchRequested = false
    override var detectedLanguageTag: String? = null
        private set
    private var hasRetriedStartup = false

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

    override fun isAvailable(): Boolean =
        (android.os.Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) ||
            (languageManager?.canUseOnlineRecognition() == true && SpeechRecognizer.isRecognitionAvailable(context))

    private fun recreateRecognizer(preferOffline: Boolean = currentPreferOffline): SpeechRecognizer {
        destroyRecognizer()
        val recognizer = when {
            !preferOffline -> {
                check(languageManager?.canUseOnlineRecognition() == true) {
                    "Online speech recognition is disabled."
                }
                SpeechRecognizer.createSpeechRecognizer(context)
            }
            android.os.Build.VERSION.SDK_INT >= 31 &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context) -> {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            }
            else -> error("On-device speech recognition is unavailable on this device.")
        }
        speechRecognizer = recognizer
        return recognizer
    }

    private fun destroyRecognizer() {
        attemptId++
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
        val runnable = Runnable {
            if (!recognizerCallbackReceived && isListeningSessionActive) {
                Log.w(tag, "Speech recognizer startup timed out")
                retryStartup()
            }
        }
        watchdogRunnable = runnable
        mainHandler.postDelayed(runnable, 5000L)
    }

    private fun retryStartup() {
        if (currentPreferOffline && !hasRetriedStartup) {
            hasRetriedStartup = true
            val locale = if (currentLocale.language == "en" && currentLocale.country != "US") Locale.US else currentLocale
            if (locale.language == "en") triedEnglishTags.add(locale.toLanguageTag())
            startAttempt(locale, preferOffline = true)
        } else if (!tryOnlineRecovery()) {
            failStartup()
        }
    }

    private fun tryOnlineRecovery(): Boolean {
        if (!currentPreferOffline || hasTriedOnlineFallback ||
            languageManager?.canUseOnlineRecognition() != true ||
            languageManager.getNetworkState() == com.openfield.app.feature.voice.VoiceNetworkState.DISCONNECTED ||
            !SpeechRecognizer.isRecognitionAvailable(context)) return false

        hasTriedOnlineFallback = true
        languageManager.recordOfflineFailure(requestedLocale)
        startAttempt(requestedLocale, preferOffline = false)
        return true
    }

    private fun failStartup() {
        cancelWatchdog()
        isListeningSessionActive = false
        destroyRecognizer()
        _state.value = VoiceInputState.Error("Speech service did not start. Check voice settings and try again.")
    }

    private fun startAttempt(locale: Locale, preferOffline: Boolean) {
        if (!isListeningSessionActive) return
        currentLocale = locale
        detectedLanguageTag = null
        currentPreferOffline = preferOffline
        _isUsingOnlineFallback.value = !preferOffline
        _state.value = VoiceInputState.Starting
        try {
            val recognizer = recreateRecognizer(preferOffline)
            recognizer.setRecognitionListener(buildListener(locale))
            scheduleWatchdog()
            recognizer.startListening(createRecognizerIntent(locale, preferOffline))
        } catch (e: Exception) {
            Log.w(tag, "Speech recognizer could not start", e)
            if (!tryOnlineRecovery()) failStartup()
        }
    }

    private inline fun onMain(crossinline action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else mainHandler.post { action() }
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
        val runnable = Runnable { commitAccumulatedSpeech() }
        commitRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun commitAccumulatedSpeech() {
        cancelCommitTimer()
        if (!isListeningSessionActive) return
        val finalResult = accumulatedSpeech.trim()
        val callback = onTextCallback
        cancelSession()
        if (finalResult.isNotBlank()) callback?.invoke(finalResult)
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
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
            autoSwitchRequested = false
            if (android.os.Build.VERSION.SDK_INT >= 34 && !autoSwitchDisabled) {
                val candidates = languageManager?.selectedLanguageTags?.value.orEmpty()
                    .filter { !preferOffline || languageManager?.getStatus(it) is com.openfield.app.feature.voice.VoiceLanguageStatus.Installed }
                val languages = (candidates + languageTag).distinct()
                putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                if (languages.map { Locale.forLanguageTag(it).language }.distinct().size > 1) {
                    val tags = ArrayList(languages)
                    putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, tags)
                    putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, tags)
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                    autoSwitchRequested = true
                }
            }
        }
    }

    // -----------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------

    override fun startListening(locale: Locale, onResult: (String) -> Unit) = onMain {
        if (!isAvailable()) {
            Log.e(tag, "isRecognitionAvailable()=false")
            _state.value = VoiceInputState.NoSpeechService
            return@onMain
        }

        cancelCommitTimer()
        accumulatedSpeech = ""
        isListeningSessionActive = true
        hasRetriedBusy = false
        hasRetriedStartup = false
        autoSwitchDisabled = false
        _partialText.value = ""
        _rmsDb.value = 0f
        hasTriedOnlineFallback = false
        onTextCallback = onResult
        requestedLocale = locale
        requestedTag = locale.toLanguageTag()
        triedEnglishTags.clear()

        val canUseOnlineFallback = languageManager?.canUseOnlineRecognition() == true &&
            languageManager.getNetworkState() != com.openfield.app.feature.voice.VoiceNetworkState.DISCONNECTED
        val knownStatus = languageManager?.getStatus(VoiceLanguageManager.findByTag(requestedTag).tag)

        // If device has no offline pack at all for this language (Unsupported) and online fallback is enabled,
        // skip the guaranteed error-13 offline probe and start directly in standard mode.
        val onDeviceAvailable = android.os.Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        if (!onDeviceAvailable && !canUseOnlineFallback) {
            isListeningSessionActive = false
            _state.value = VoiceInputState.Error("On-device speech recognition is unavailable on this device.")
            return@onMain
        }
        val startPreferOffline = onDeviceAvailable &&
            !(canUseOnlineFallback && (languageManager.shouldTryOnlineFirst(locale) ||
                knownStatus is com.openfield.app.feature.voice.VoiceLanguageStatus.Unsupported))
        currentPreferOffline = startPreferOffline
        _isUsingOnlineFallback.value = !startPreferOffline

        val cachedEnglishTag = workingEnglishTag
        val initialLocale = if (startPreferOffline && locale.language.equals("en", ignoreCase = true) && cachedEnglishTag != null) {
            Locale.forLanguageTag(cachedEnglishTag)
        } else {
            locale
        }
        currentLocale = initialLocale
        if (initialLocale.language.equals("en", ignoreCase = true)) {
            triedEnglishTags.add(initialLocale.toLanguageTag())
        }

        Log.i(tag, "startListening: requested=$requestedTag active=${initialLocale.toLanguageTag()} preferOffline=$startPreferOffline")

        startAttempt(initialLocale, startPreferOffline)
    }

    override fun stopListening() = onMain {
        if (_state.value is VoiceInputState.Starting || !isListeningSessionActive) {
            cancelSession()
            return@onMain
        }
        if (accumulatedSpeech.isNotBlank()) {
            commitAccumulatedSpeech()
        } else {
            _state.value = VoiceInputState.Processing
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
                failStartup()
                return@onMain
            }
            scheduleResultTimeout()
        }
    }

    private fun scheduleResultTimeout() {
        cancelWatchdog()
        val runnable = Runnable {
            if (accumulatedSpeech.isNotBlank()) commitAccumulatedSpeech()
            else if (isListeningSessionActive) failStartup()
        }
        watchdogRunnable = runnable
        mainHandler.postDelayed(runnable, 5000L)
    }

    override fun cancelListening() = onMain { cancelSession() }

    override fun release() = onMain { cancelSession() }

    private fun cancelSession() {
        cancelWatchdog()
        cancelCommitTimer()
        accumulatedSpeech = ""
        onTextCallback = null
        _partialText.value = ""
        _rmsDb.value = 0f
        _isUsingOnlineFallback.value = false
        isListeningSessionActive = false
        destroyRecognizer()
        _state.value = VoiceInputState.Idle
    }

    // -----------------------------------------------------------------
    // RecognitionListener
    // -----------------------------------------------------------------

    private fun buildListener(locale: Locale, listenerAttempt: Int = attemptId): RecognitionListener = object : RecognitionListener {

        override fun onReadyForSpeech(params: Bundle?) {
            if (!isListeningSessionActive || listenerAttempt != attemptId) return
            cancelWatchdog()
            val activeTag = locale.toLanguageTag()
            Log.i(tag, "onReadyForSpeech: locale=$activeTag preferOffline=$currentPreferOffline")
            if (currentPreferOffline) languageManager?.clearOfflineFailure(requestedLocale)
            _state.value = VoiceInputState.Listening
            if (accumulatedSpeech.isBlank()) _partialText.value = ""
            _rmsDb.value = 0f
        }

        override fun onBeginningOfSpeech() {
            if (!isListeningSessionActive || listenerAttempt != attemptId) return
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
            if (!isListeningSessionActive || listenerAttempt != attemptId) return
            if (_state.value is VoiceInputState.Starting) {
                cancelWatchdog()
                _state.value = VoiceInputState.Listening
            }
            _rmsDb.value = rmsdB
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            if (!isListeningSessionActive || listenerAttempt != attemptId) return
            _state.value = VoiceInputState.Processing
            _rmsDb.value = 0f
            scheduleResultTimeout()
        }

        override fun onError(error: Int) {
            if (!isListeningSessionActive || listenerAttempt != attemptId) return
            cancelWatchdog()
            Log.w(tag, "onError: code=$error locale=${locale.toLanguageTag()}")
            _rmsDb.value = 0f

            // Trailing silence after user spoke — commit accumulated speech
            if (accumulatedSpeech.isNotBlank() &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                commitAccumulatedSpeech()
                return
            }

            if (autoSwitchRequested && (error == 12 || error == 13 ||
                    error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_SERVER)) {
                autoSwitchDisabled = true
                startAttempt(locale, currentPreferOffline)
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
                        startAttempt(Locale.forLanguageTag(nextCandidate), preferOffline = true)
                        return
                    }
                    workingEnglishTag = null
                    languageManager?.clearWorkingEnglishTag()
                }

                if (currentPreferOffline) {
                    languageManager?.recordRuntimeObservation(requestedTag, isInstalled = false)
                }

                if (tryOnlineRecovery()) return

                val voiceLang = VoiceLanguageManager.findByTag(requestedTag)
                isListeningSessionActive = false
                destroyRecognizer()
                _state.value = VoiceInputState.PackMissing(voiceLang.tag, voiceLang.displayName)
                return
            }

            if ((error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == 10) && !hasRetriedBusy) {
                hasRetriedBusy = true
                mainHandler.postDelayed({
                    if (isListeningSessionActive && listenerAttempt == attemptId) {
                        startAttempt(locale, currentPreferOffline)
                    }
                }, 450L)
                return
            }
            if (error == SpeechRecognizer.ERROR_SERVER || error == SpeechRecognizer.ERROR_CLIENT || error == 11) {
                if (tryOnlineRecovery()) return
            }

            isListeningSessionActive = false
            destroyRecognizer()

            val errorMessage = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone access."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "Speech service problem, try again"
                SpeechRecognizer.ERROR_CLIENT -> "Speech recognizer state error. Please try again."
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    "I did not catch that. Please speak again."
                else -> "Speech recognition error ($error). Please try again."
            }
            _state.value = VoiceInputState.Error(errorMessage)
        }

        override fun onResults(results: Bundle?) {
            if (!isListeningSessionActive || listenerAttempt != attemptId) return
            cancelWatchdog()
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val topMatch = matches?.firstOrNull()?.trim().orEmpty()

            if (topMatch.isNotBlank()) {
                accumulatedSpeech = mergeSpeechSegments(accumulatedSpeech, topMatch)
                _partialText.value = accumulatedSpeech
                commitAccumulatedSpeech()
            } else if (accumulatedSpeech.isNotBlank()) {
                commitAccumulatedSpeech()
            } else {
                cancelSession()
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!isListeningSessionActive || listenerAttempt != attemptId) return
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

        override fun onLanguageDetection(results: Bundle) {
            if (android.os.Build.VERSION.SDK_INT >= 34 &&
                isListeningSessionActive && listenerAttempt == attemptId &&
                results.getInt(SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL) >=
                SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL_CONFIDENT) {
                detectedLanguageTag = results.getString(SpeechRecognizer.DETECTED_LANGUAGE)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
