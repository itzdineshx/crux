package com.openfield.app.feature.voice

import android.content.Context
import android.speech.SpeechRecognizer
import com.openfield.app.feature.voice.engine.SpeechToTextEngine
import com.openfield.app.feature.voice.engine.SystemSpeechToTextEngine
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

sealed interface VoiceInputState {
    data object Idle : VoiceInputState
    data object Starting : VoiceInputState
    data object Listening : VoiceInputState
    data object Processing : VoiceInputState
    data class Error(val message: String) : VoiceInputState
    data class PackMissing(val languageTag: String, val languageName: String) : VoiceInputState
    data object NoSpeechService : VoiceInputState
}

/**
 * Manages explicit, user-triggered on-device speech recognition in OpenField.
 * On-device by default with user-controlled online fallback:
 * - User-initiated recording only (zero background or always-listening loops).
 * - Immediate termination on silence, completion, or user cancellation.
 * - Transcript emitted for preview and editing before dispatch.
 * - Uses VoiceLanguageManager for pack state and offline readiness.
 */
class VoiceInputManager(
    private val context: Context,
    val languageManager: VoiceLanguageManager = VoiceLanguageManager(context),
    customEngine: SpeechToTextEngine? = null
) {
    private val engine: SpeechToTextEngine = customEngine ?: SystemSpeechToTextEngine(context, languageManager)

    val detectedLanguageTag: String? get() = engine.detectedLanguageTag
    val state: StateFlow<VoiceInputState> = engine.state
    val rmsDb: StateFlow<Float> = engine.rmsDb
    val partialText: StateFlow<String> = engine.partialText
    val isUsingOnlineFallback: StateFlow<Boolean> = engine.isUsingOnlineFallback

    companion object {
        fun isVoiceRecognitionAvailable(context: Context): Boolean {
            return SpeechRecognizer.isRecognitionAvailable(context)
        }
    }

    fun startListening(
        locale: Locale? = null,
        onResult: (String) -> Unit
    ) {
        val targetLocale = locale ?: languageManager.getRecognitionLocale()

        engine.startListening(targetLocale, onResult)
    }

    fun stopListening() {
        engine.stopListening()
    }

    fun cancelListening() {
        engine.cancelListening()
    }

    fun release() {
        engine.release()
    }
}
