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
 * Android system speech-to-text adapter with a three-step fallback chain.
 *
 * Step 1 — on-device recognizer, requested locale (createOnDeviceSpeechRecognizer, Android 12+)
 * Step 2 — standard recognizer, requested locale  (createSpeechRecognizer, may use network)
 * Step 3 — standard recognizer, English locale    (last resort so basic speech always works)
 *
 * The original code reused createOnDeviceSpeechRecognizer() even during the "preferOffline=false"
 * fallback, so locale-not-supported errors (13/14) looped back into the same failing recognizer.
 * The fix separates recognizer type (on-device vs. standard) from the preferOffline intent flag
 * and advances through all three steps before giving up.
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

    // Current attempt parameters — updated at the start of each startListeningAttempt call
    private var currentLocale: Locale = Locale.getDefault()
    private var currentPreferOffline = true
    private var currentUseOnDevice = true   // controls which recognizer type is created

    private var commitRunnable: Runnable? = null

    // Watchdog: if neither onReadyForSpeech nor onError fires within 3 s of startListening,
    // the service bound to the wrong interface and the recognizer is silently dead (error 10 path).
    private var watchdogRunnable: Runnable? = null
    private var recognizerCallbackReceived = false

    override fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    // -----------------------------------------------------------------
    // Recognizer factory
    // -----------------------------------------------------------------

    /**
     * Creates either the on-device recognizer (createOnDeviceSpeechRecognizer, Android 12+) or
     * the standard system recognizer (createSpeechRecognizer). The [useOnDevice] flag allows
     * the fallback path to explicitly request the standard recognizer even when on-device is
     * technically available — without this, all fallback attempts failed identically.
     */
    private fun recreateRecognizer(useOnDevice: Boolean): SpeechRecognizer {
        try { speechRecognizer?.destroy() } catch (_: Exception) {}

        // createOnDeviceSpeechRecognizer() is skipped by default because on devices with
        // Google AI Core (com.google.android.as) it binds to AiAiSpeechRecognitionService which
        // is NOT a RecognitionService subclass — the bind fails silently with error 10.
        // createSpeechRecognizer() binds to googlequicksearchbox which works correctly.
        val recognizer = if (useOnDevice
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            Log.i(tag, "Creating on-device speech recognizer (locale=$currentLocale)")
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            Log.i(tag, "Creating standard speech recognizer (locale=$currentLocale)")
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        speechRecognizer = recognizer
        return recognizer
    }

    // -----------------------------------------------------------------
    // Commit timer
    // -----------------------------------------------------------------

    private fun scheduleWatchdog() {
        recognizerCallbackReceived = false
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = Runnable {
            if (!recognizerCallbackReceived && isListeningSessionActive) {
                Log.e(tag, "WATCHDOG: recognizer did not respond within 3 s — silent service failure")
                isListeningSessionActive = false
                try { speechRecognizer?.cancel() } catch (_: Exception) {}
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
    // Intent construction
    // -----------------------------------------------------------------

    private fun createRecognizerIntent(locale: Locale, preferOffline: Boolean): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            // MINIMUM_LENGTH intentionally omitted — the 2000 ms default blocks short words
            // like "Hello" / "Yes" / "No" (≈300–500 ms). Leave Android to decide.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            if (preferOffline) {
                putExtra("android.speech.extra.PREFER_OFFLINE", true)
            }
        }
    }

    // -----------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------

    override fun startListening(locale: Locale, onResult: (String) -> Unit) {
        if (!isAvailable()) {
            Log.w(tag, "isRecognitionAvailable()=false — will still attempt. locale=${locale.toLanguageTag()}")
        }
        cancelCommitTimer()
        accumulatedSpeech = ""
        isListeningSessionActive = true
        onTextCallback = onResult
        Log.i(tag, "startListening: locale=${locale.toLanguageTag()} isAvailable=${isAvailable()}")
        // Skip createOnDeviceSpeechRecognizer() — on devices where the on-device service is
        // com.google.android.as/AiAiSpeechRecognitionService (Google AI Core, Android 12+), that
        // service does NOT implement RecognitionService and the bind fails silently with error 10
        // (ERROR_TOO_MANY_REQUESTS / wrong interface), delivering no onError callback.
        // createSpeechRecognizer() binds to com.google.android.googlequicksearchbox which IS a
        // proper RecognitionService and works. Begin at Step 1 (standard, prefer-offline).
        startListeningAttempt(locale, preferOffline = true, useOnDevice = false)
    }

    // -----------------------------------------------------------------
    // Core recognition attempt — three-step fallback
    // -----------------------------------------------------------------

    private fun startListeningAttempt(locale: Locale, preferOffline: Boolean, useOnDevice: Boolean) {
        currentLocale = locale
        currentPreferOffline = preferOffline
        currentUseOnDevice = useOnDevice

        mainHandler.post {
            try {
                val recognizer = recreateRecognizer(useOnDevice)
                recognizer.setRecognitionListener(buildListener(locale, preferOffline, useOnDevice))
                val intent = createRecognizerIntent(locale, preferOffline)
                recognizer.startListening(intent)
                _state.value = VoiceInputState.Listening
                scheduleWatchdog()
            } catch (e: Exception) {
                Log.e(tag, "Failed to start listening attempt", e)
                _state.value = VoiceInputState.Error(e.message ?: "Failed to start speech recognition")
            }
        }
    }

    private fun buildListener(
        locale: Locale,
        preferOffline: Boolean,
        useOnDevice: Boolean
    ): RecognitionListener = object : RecognitionListener {

        override fun onReadyForSpeech(params: Bundle?) {
            cancelWatchdog()
            _state.value = VoiceInputState.Listening
            if (accumulatedSpeech.isBlank()) _partialText.value = ""
            _rmsDb.value = 0f
        }

        override fun onBeginningOfSpeech() {
            _state.value = VoiceInputState.Listening
            cancelCommitTimer()
        }

        override fun onRmsChanged(rmsdB: Float) { _rmsDb.value = rmsdB }
        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _state.value = VoiceInputState.Processing
            _rmsDb.value = 0f
        }

        override fun onError(error: Int) {
            cancelWatchdog()
            Log.w(tag, "onError: code=$error preferOffline=$preferOffline locale=${locale.toLanguageTag()}")
            _rmsDb.value = 0f

            // Trailing silence after the user spoke — commit what we have.
            if (accumulatedSpeech.isNotBlank() &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                Log.i(tag, "Trailing silence — committing: '${accumulatedSpeech.take(60)}'")
                commitAccumulatedSpeech()
                return
            }

            // Offline fallback chain for language-pack errors (error 13/14/server):
            //
            // Step 1  PREFER_OFFLINE=true  + locale → error 13/14  (offline pack not installed)
            //       → retry Step 2: PREFER_OFFLINE=false + same locale
            //         (may use Google network ASR — see privacy note below)
            //
            // Step 2  PREFER_OFFLINE=false + non-English locale → error 13/14
            //       → retry Step 3: PREFER_OFFLINE=false + English (last resort)
            //
            // Step 3  error 13/14 → hard fail
            //
            // PRIVACY NOTE (owner decision): Step 2 and Step 3 may send audio to Google servers
            // when no offline pack is installed. A Settings toggle (default OFF) to disable the
            // online fallback is tracked as a future owner decision item (BUG-022-PRIVACY).
            val isLocaleError = error == 13 || error == 14 || error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED
            if (isLocaleError) {
                if (preferOffline) {
                    // Offline pack not installed — retry without PREFER_OFFLINE (allows network ASR).
                    // Do NOT call triggerModelDownload() here: it shows a system dialog on every mic
                    // tap, which is disruptive. The user can install the offline pack from Settings
                    // when they choose to; a one-time nudge belongs in the Settings screen, not here.
                    Log.i(tag, "Offline pack missing for ${locale.toLanguageTag()} → retrying online (preferOffline=false)")
                    startListeningAttempt(locale, preferOffline = false, useOnDevice = false)
                    return
                } else if (locale.language != "en") {
                    // Online ASR also unavailable for this non-English locale → English last resort
                    Log.i(tag, "${locale.toLanguageTag()} not supported online → falling back to English")
                    startListeningAttempt(Locale.ENGLISH, preferOffline = false, useOnDevice = false)
                    return
                }
                // All steps exhausted — fall through to hard fail
            }

            // ERROR_TOO_MANY_REQUESTS (10): usually means the on-device service bound to the wrong
            // interface (e.g. AiAiSpeechRecognitionService). Fall back to standard recognizer.
            if (error == 10) {
                Log.w(tag, "ERROR_TOO_MANY_REQUESTS (10) — on-device service incompatible, switching to standard recognizer")
                mainHandler.postDelayed({
                    if (isListeningSessionActive) startListeningAttempt(currentLocale, preferOffline = false, useOnDevice = false)
                }, 300L)
                return
            }

            // ERROR_CLIENT (5): recognizer was called in an invalid state; recreate + retry
            if (error == SpeechRecognizer.ERROR_CLIENT) {
                Log.w(tag, "ERROR_CLIENT — recreating recognizer")
                mainHandler.postDelayed({
                    if (isListeningSessionActive) startListeningAttempt(currentLocale, currentPreferOffline, currentUseOnDevice)
                }, 300L)
                return
            }

            // ERROR_RECOGNIZER_BUSY (8): system speech service occupied; retry after delay
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                Log.w(tag, "ERROR_RECOGNIZER_BUSY — retrying after 500 ms")
                mainHandler.postDelayed({
                    if (isListeningSessionActive) startListeningAttempt(currentLocale, currentPreferOffline, currentUseOnDevice)
                }, 500L)
                return
            }

            // Silence timeout with no speech yet — restart listening so the user can try again
            if (isListeningSessionActive && accumulatedSpeech.isBlank() &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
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

            // Hard failure — stop session and surface a plain-language error
            isListeningSessionActive = false
            cancelCommitTimer()
            accumulatedSpeech = ""
            _partialText.value = ""

            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone access."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "Network required for speech. Install Google speech language packs for offline use."
                13, 14 -> "Speech language pack not installed. Go to Settings → Google → Speech Recognition to install it."
                else -> "Speech recognition error ($error)."
            }
            Log.e(tag, "Speech recognition hard fail: $message")
            _state.value = VoiceInputState.Error(message)
        }

        override fun onResults(results: Bundle?) {
            val segment = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim() ?: ""

            val merged = when {
                segment.isNotBlank() -> mergeSpeechSegments(accumulatedSpeech, segment)
                else -> _partialText.value.trim()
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

            // 850 ms of silence commits the utterance; cycle listening for more words
            scheduleCommit(850L)
            mainHandler.post {
                if (isListeningSessionActive) {
                    try {
                        // Re-use the SAME recognizer instance with the settled locale/flags
                        val intent = createRecognizerIntent(currentLocale, currentPreferOffline)
                        speechRecognizer?.startListening(intent)
                        _state.value = VoiceInputState.Listening
                    } catch (e: Exception) {
                        Log.w(tag, "Failed to cycle continuous listening: ${e.message}")
                    }
                }
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim()
            if (!partial.isNullOrBlank()) {
                _partialText.value = mergeSpeechSegments(accumulatedSpeech, partial)
                cancelCommitTimer()
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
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

    // -----------------------------------------------------------------
    // Stop / cancel / release
    // -----------------------------------------------------------------

    override fun stopListening() {
        mainHandler.post {
            if (accumulatedSpeech.isNotBlank()) {
                commitAccumulatedSpeech()
            } else {
                isListeningSessionActive = false
                cancelCommitTimer()
                try { speechRecognizer?.stopListening() } catch (_: Exception) {}
                _state.value = VoiceInputState.Idle
                _partialText.value = ""
                _rmsDb.value = 0f
            }
        }
    }

    override fun cancelListening() {
        mainHandler.post {
            isListeningSessionActive = false
            cancelWatchdog()
            cancelCommitTimer()
            accumulatedSpeech = ""
            _partialText.value = ""
            _rmsDb.value = 0f
            try { speechRecognizer?.cancel() } catch (_: Exception) {}
            _state.value = VoiceInputState.Idle
        }
    }

    override fun release() {
        mainHandler.post {
            isListeningSessionActive = false
            cancelWatchdog()
            cancelCommitTimer()
            accumulatedSpeech = ""
            try { speechRecognizer?.destroy() } catch (_: Exception) {}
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

    override fun stopListening() { if (_state.value is VoiceInputState.Listening) _state.value = VoiceInputState.Idle }
    override fun cancelListening() { _state.value = VoiceInputState.Idle }
    override fun release() { _state.value = VoiceInputState.Idle }
}
