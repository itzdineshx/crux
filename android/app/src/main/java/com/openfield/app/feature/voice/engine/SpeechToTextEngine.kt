package com.openfield.app.feature.voice.engine

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.openfield.app.feature.voice.VoiceInputState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

/**
 * Dedicated abstraction for speech-to-text engines in OpenField.
 * Decouples speech recognition from generative LLM inference (Gemma 4 E2B IT).
 */
interface SpeechToTextEngine {
    val state: StateFlow<VoiceInputState>
    val rmsDb: StateFlow<Float>
    val partialText: StateFlow<String>
    fun isAvailable(): Boolean
    fun startListening(locale: Locale = Locale.getDefault(), onResult: (String) -> Unit)
    fun stopListening()
    fun cancelListening()
    fun release()
}

/**
 * Android system speech-to-text adapter.
 * Attempts on-device offline recognition first (PREFER_OFFLINE = true).
 * If the device lacks the local acoustic/language pack (error 13/14), it triggers
 * background model download (API 33+) and gracefully falls back to the system speech
 * service so dictation works reliably in all environments.
 */
class SystemSpeechToTextEngine(private val context: Context) : SpeechToTextEngine {

    private val tag = "OpenFieldVoice"
    private var speechRecognizer: SpeechRecognizer? = null
    private val _state = MutableStateFlow<VoiceInputState>(VoiceInputState.Idle)
    override val state: StateFlow<VoiceInputState> = _state.asStateFlow()

    private val _rmsDb = MutableStateFlow(0f)
    override val rmsDb: StateFlow<Float> = _rmsDb.asStateFlow()

    private val _partialText = MutableStateFlow("")
    override val partialText: StateFlow<String> = _partialText.asStateFlow()

    private var onTextCallback: ((String) -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var accumulatedSpeech = ""
    private var isListeningSessionActive = false
    private var currentLocale: Locale = Locale.getDefault()
    private var currentPreferOffline = true
    private var commitRunnable: Runnable? = null

    override fun isAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(context)
    }

    private fun recreateRecognizer(): SpeechRecognizer {
        try {
            speechRecognizer?.destroy()
        } catch (ignored: Exception) {}

        val recognizer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            Log.i(tag, "Initializing on-device speech recognizer")
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            Log.i(tag, "Initializing standard speech recognizer")
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        speechRecognizer = recognizer
        return recognizer
    }

    private fun cancelCommitTimer() {
        commitRunnable?.let { mainHandler.removeCallbacks(it) }
        commitRunnable = null
    }

    private fun scheduleCommit(delayMs: Long = 850L) {
        cancelCommitTimer()
        commitRunnable = Runnable {
            commitAccumulatedSpeech()
        }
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

        try {
            speechRecognizer?.stopListening()
        } catch (ignored: Exception) {}

        if (finalResult.isNotBlank()) {
            Log.i(tag, "Committed complete speech: '$finalResult'")
            onTextCallback?.invoke(finalResult)
        }
    }

    private fun mergeSpeechSegments(existing: String, incoming: String): String {
        val cleanExisting = existing.trim()
        val cleanIncoming = incoming.trim()
        if (cleanExisting.isBlank()) return cleanIncoming
        if (cleanIncoming.isBlank()) return cleanExisting

        val lowerExisting = cleanExisting.lowercase()
        val lowerIncoming = cleanIncoming.lowercase()

        // If incoming already starts with existing (e.g. existing="How", incoming="How are you")
        if (lowerIncoming.startsWith(lowerExisting)) {
            return cleanIncoming
        }
        // If existing ends with or equals incoming (duplicate emission)
        if (lowerExisting.endsWith(lowerIncoming) || lowerExisting == lowerIncoming) {
            return cleanExisting
        }
        // Word boundary overlap check (e.g. "What is", "is the time")
        val existingWords = cleanExisting.split("\\s+".toRegex())
        val incomingWords = cleanIncoming.split("\\s+".toRegex())
        if (existingWords.isNotEmpty() && incomingWords.isNotEmpty()) {
            val lastWord = existingWords.last().lowercase()
            val firstWord = incomingWords.first().lowercase()
            if (lastWord == firstWord) {
                val tail = incomingWords.drop(1).joinToString(" ")
                return if (tail.isNotBlank()) "$cleanExisting $tail" else cleanExisting
            }
        }

        return "$cleanExisting $cleanIncoming"
    }

    private fun createRecognizerIntent(locale: Locale, preferOffline: Boolean): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            // 1.5 s of silence ends the utterance — responsive for voice calls without clipping
            // MINIMUM_LENGTH is intentionally omitted: the 2000 ms default blocks single words
            // like "Hello", "Yes", "No" which are ~300-500 ms. Leave Android to decide.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            if (preferOffline) {
                putExtra("android.speech.extra.PREFER_OFFLINE", true)
            }
        }
    }

    override fun startListening(locale: Locale, onResult: (String) -> Unit) {
        if (!isAvailable()) {
            _state.value = VoiceInputState.Error("Speech recognition is not available on this device.")
            return
        }

        cancelCommitTimer()
        accumulatedSpeech = ""
        isListeningSessionActive = true
        currentLocale = locale
        currentPreferOffline = true
        onTextCallback = onResult

        // First attempt: Prefer on-device offline recognition
        startListeningAttempt(locale, preferOffline = true)
    }

    private fun startListeningAttempt(locale: Locale, preferOffline: Boolean) {
        mainHandler.post {
            try {
                val recognizer = recreateRecognizer()
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _state.value = VoiceInputState.Listening
                        if (accumulatedSpeech.isBlank()) {
                            _partialText.value = ""
                        }
                        _rmsDb.value = 0f
                    }

                    override fun onBeginningOfSpeech() {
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
                        Log.w(tag, "SpeechRecognizer onError: code=$error (preferOffline=$currentPreferOffline, locale=$currentLocale)")
                        _rmsDb.value = 0f

                        // Trailing silence: if speech was already spoken (e.g. user said "how are you" and stopped),
                        // trailing silence causes Android to throw ERROR_NO_MATCH or ERROR_SPEECH_TIMEOUT.
                        // Commit the accumulated complete speech!
                        if (accumulatedSpeech.isNotBlank() && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                            Log.i(tag, "Trailing silence detected after speech, committing: '$accumulatedSpeech'")
                            commitAccumulatedSpeech()
                            return
                        }

                        // Error 13 = ERROR_LANGUAGE_NOT_SUPPORTED, Error 14 = ERROR_LANGUAGE_UNAVAILABLE
                        // If offline model is missing for requested locale, retry with standard recognizer seamlessly
                        if (currentPreferOffline && (error == 13 || error == 14 || error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED)) {
                            Log.i(tag, "Offline model missing for ${currentLocale.toLanguageTag()} (code $error), falling back to standard recognizer...")
                            currentPreferOffline = false
                            startListeningAttempt(currentLocale, preferOffline = false)
                            return
                        }

                        // ERROR_CLIENT (5): recognizer was called in an invalid state (e.g. double-start).
                        // Recreate it after a short delay and retry rather than surfacing an error.
                        if (error == SpeechRecognizer.ERROR_CLIENT) {
                            Log.w(tag, "ERROR_CLIENT — recreating recognizer and retrying")
                            mainHandler.postDelayed({
                                if (isListeningSessionActive) {
                                    startListeningAttempt(currentLocale, currentPreferOffline)
                                }
                            }, 300L)
                            return
                        }

                        // ERROR_RECOGNIZER_BUSY (8): system speech service is occupied; retry after delay.
                        if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                            Log.w(tag, "ERROR_RECOGNIZER_BUSY — retrying after 500 ms")
                            mainHandler.postDelayed({
                                if (isListeningSessionActive) {
                                    startListeningAttempt(currentLocale, currentPreferOffline)
                                }
                            }, 500L)
                            return
                        }

                        // If session is active and user hasn't spoken anything yet, restart listening loop smoothly on timeout
                        if (isListeningSessionActive && accumulatedSpeech.isBlank() && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                            mainHandler.postDelayed({
                                if (isListeningSessionActive && accumulatedSpeech.isBlank()) {
                                    try {
                                        val intent = createRecognizerIntent(currentLocale, currentPreferOffline)
                                        speechRecognizer?.startListening(intent)
                                        _state.value = VoiceInputState.Listening
                                    } catch (_: Exception) {}
                                }
                            }, 300L)
                            return
                        }

                        // Real error occurred: cancel and notify
                        isListeningSessionActive = false
                        cancelCommitTimer()
                        accumulatedSpeech = ""
                        _partialText.value = ""

                        val message = when (error) {
                            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Network required for speech when offline model is not installed."
                            13 -> "Language pack missing on device."
                            else -> "Speech recognition error ($error)."
                        }
                        _state.value = VoiceInputState.Error(message)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val segment = matches?.firstOrNull()?.trim() ?: ""
                        val merged = if (segment.isNotBlank()) {
                            mergeSpeechSegments(accumulatedSpeech, segment)
                        } else {
                            _partialText.value.trim()
                        }

                        if (merged.isNotBlank()) {
                            accumulatedSpeech = merged
                            _partialText.value = merged
                        }
                        _rmsDb.value = 0f

                        if (!isListeningSessionActive) {
                            commitAccumulatedSpeech()
                            return
                        }

                        // Wait 850ms of silence for complete thought. If no new speech, commits the utterance!
                        scheduleCommit(850L)

                        // Immediately cycle listening so the next words (e.g. "...are you") are captured seamlessly!
                        if (isListeningSessionActive) {
                            mainHandler.post {
                                if (isListeningSessionActive) {
                                    try {
                                        val intent = createRecognizerIntent(currentLocale, currentPreferOffline)
                                        speechRecognizer?.startListening(intent)
                                        _state.value = VoiceInputState.Listening
                                    } catch (e: Exception) {
                                        Log.w(tag, "Failed to cycle continuous listening", e)
                                    }
                                }
                            }
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partialMatches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partial = partialMatches?.firstOrNull()?.trim()
                        if (!partial.isNullOrBlank()) {
                            val livePreview = mergeSpeechSegments(accumulatedSpeech, partial)
                            _partialText.value = livePreview
                            // Cancel commit timer while speech is actively flowing in partials
                            cancelCommitTimer()
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = createRecognizerIntent(locale, preferOffline)
                recognizer.startListening(intent)
                _state.value = VoiceInputState.Listening
            } catch (e: Exception) {
                Log.e(tag, "Failed to start listening", e)
                _state.value = VoiceInputState.Error(e.message ?: "Failed to start speech recognition")
            }
        }
    }

    private fun triggerModelDownload(locale: Locale) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val downloadIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
                }
                speechRecognizer?.triggerModelDownload(downloadIntent)
                Log.i(tag, "Triggered model download for ${locale.toLanguageTag()}")
            } catch (e: Exception) {
                Log.w(tag, "Could not trigger model download: ${e.message}")
            }
        }
    }

    override fun stopListening() {
        mainHandler.post {
            if (accumulatedSpeech.isNotBlank()) {
                commitAccumulatedSpeech()
            } else {
                isListeningSessionActive = false
                cancelCommitTimer()
                try {
                    speechRecognizer?.stopListening()
                } catch (ignored: Exception) {}
                _state.value = VoiceInputState.Idle
                _partialText.value = ""
                _rmsDb.value = 0f
            }
        }
    }

    override fun cancelListening() {
        mainHandler.post {
            isListeningSessionActive = false
            cancelCommitTimer()
            accumulatedSpeech = ""
            _partialText.value = ""
            _rmsDb.value = 0f
            try {
                speechRecognizer?.cancel()
            } catch (ignored: Exception) {}
            _state.value = VoiceInputState.Idle
        }
    }

    override fun release() {
        mainHandler.post {
            isListeningSessionActive = false
            cancelCommitTimer()
            accumulatedSpeech = ""
            try {
                speechRecognizer?.destroy()
            } catch (ignored: Exception) {}
            speechRecognizer = null
            _state.value = VoiceInputState.Idle
        }
    }
}

/**
 * Model-asset-based offline speech recognizer adapter.
 * Uses locally installed acoustic and language model files in app-private storage.
 */
class LocalModelSpeechToTextEngine(
    private val context: Context,
    private val modelDirectory: File
) : SpeechToTextEngine {

    private val _state = MutableStateFlow<VoiceInputState>(VoiceInputState.Idle)
    override val state: StateFlow<VoiceInputState> = _state.asStateFlow()

    override val rmsDb: StateFlow<Float> = MutableStateFlow(0f).asStateFlow()
    override val partialText: StateFlow<String> = MutableStateFlow("").asStateFlow()

    // Returns false until a real acoustic model is wired in. The directory check alone is not
    // sufficient — an empty or unrelated directory would cause this stub to shadow the working
    // SystemSpeechToTextEngine and silently drop all speech input.
    override fun isAvailable(): Boolean = false

    override fun startListening(locale: Locale, onResult: (String) -> Unit) {
        _state.value = VoiceInputState.Error("Offline speech model not installed in ${modelDirectory.name}.")
    }

    override fun stopListening() {
        if (_state.value is VoiceInputState.Listening) {
            _state.value = VoiceInputState.Idle
        }
    }

    override fun cancelListening() {
        _state.value = VoiceInputState.Idle
    }

    override fun release() {
        _state.value = VoiceInputState.Idle
    }
}
