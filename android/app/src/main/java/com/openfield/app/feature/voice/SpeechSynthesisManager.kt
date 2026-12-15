package com.openfield.app.feature.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * Manages decoupled local Text-To-Speech (TTS) using Android's native on-device TTS engine.
 * Consumes zero NPU/GPU model memory, preserving all resources for Gemma inference.
 * Supports curated Male & Female voice personas, pitch/rate modulation, and AudioTrack pre-warming.
 */
class SpeechSynthesisManager(private val context: Context) : TextToSpeech.OnInitListener {

    private val tag = "SpeechSynthesisManager"
    private var tts: TextToSpeech? = null
    private var isInitialized = false

    private val prefs = context.getSharedPreferences("openfield_prefs", Context.MODE_PRIVATE)

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _currentUtteranceId = MutableStateFlow<String?>(null)
    val currentUtteranceId: StateFlow<String?> = _currentUtteranceId.asStateFlow()

    // Active persona, pitch, and speech rate
    private val savedPersonaId = prefs.getString("pref_voice_persona_id", VoicePersona.BREEZE.id) ?: VoicePersona.BREEZE.id
    private val initialPersona = VoicePersona.fromId(savedPersonaId)

    private val _selectedPersona = MutableStateFlow(initialPersona)
    val selectedPersona: StateFlow<VoicePersona> = _selectedPersona.asStateFlow()

    private val _speechPitch = MutableStateFlow(prefs.getFloat("pref_voice_pitch", initialPersona.defaultPitch))
    val speechPitch: StateFlow<Float> = _speechPitch.asStateFlow()

    private val _speechRate = MutableStateFlow(prefs.getFloat("pref_voice_rate", initialPersona.defaultRate))
    val speechRate: StateFlow<Float> = _speechRate.asStateFlow()

    private val pendingUtteranceIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    var onSpeakingFinished: (() -> Unit)? = null
    var onUtteranceStarted: ((String) -> Unit)? = null

    // Cached discovered offline voices
    private var availableOfflineVoices: List<Voice> = emptyList()
    private var selectedOfflineVoice: Voice? = null

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.let { engine ->
                val systemLocale = Locale.getDefault()
                val result = engine.setLanguage(systemLocale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    // The device TTS engine doesn't have data for the system locale (e.g. Hindi, Tamil).
                    // Fall back to English so TTS is still audible; the AI already responds in the right
                    // language and the user hears spoken output rather than silence.
                    Log.w(tag, "TTS language ${systemLocale.toLanguageTag()} not supported (code $result), falling back to English")
                    engine.setLanguage(Locale.ENGLISH)
                }
                // Always mark initialized — TTS is functional even without the preferred language pack.
                isInitialized = true

                // Query and categorize available offline voices
                queryAndApplyVoice(engine, _selectedPersona.value, _speechPitch.value, _speechRate.value)

                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        if (utteranceId != "prewarm_silence") {
                            _isSpeaking.value = true
                            _currentUtteranceId.value = utteranceId
                            utteranceId?.let { onUtteranceStarted?.invoke(it) }
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        utteranceId?.let { pendingUtteranceIds.remove(it) }
                        if (pendingUtteranceIds.isEmpty()) {
                            _isSpeaking.value = false
                            _currentUtteranceId.value = null
                            if (utteranceId != "prewarm_silence") {
                                onSpeakingFinished?.invoke()
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        utteranceId?.let { pendingUtteranceIds.remove(it) }
                        if (pendingUtteranceIds.isEmpty()) {
                            _isSpeaking.value = false
                            _currentUtteranceId.value = null
                            if (utteranceId != "prewarm_silence") {
                                onSpeakingFinished?.invoke()
                            }
                        }
                    }
                })

                // Warm up audio track to eliminate cold-start DAC latency
                prewarm()
            }
        }
    }

    private fun queryAndApplyVoice(engine: TextToSpeech, persona: VoicePersona, pitch: Float, rate: Float) {
        try {
            val allVoices = engine.voices ?: emptySet()
            // Filter only 100% offline voices (no network connection required)
            availableOfflineVoices = allVoices.filter { !it.isNetworkConnectionRequired }.toList()

            val currentLang = Locale.getDefault().language
            val langVoices = availableOfflineVoices.filter { it.locale.language.equals(currentLang, ignoreCase = true) }
                .ifEmpty { availableOfflineVoices.filter { it.locale.language.equals("en", ignoreCase = true) } }
                .ifEmpty { availableOfflineVoices }

            // Match persona gender
            selectedOfflineVoice = when (persona.gender) {
                VoiceGender.FEMALE -> {
                    langVoices.find { voice ->
                        voice.name.contains("female", ignoreCase = true) ||
                        voice.name.contains("sfg", ignoreCase = true) ||
                        voice.name.contains("-c-", ignoreCase = true) ||
                        voice.name.contains("-a-", ignoreCase = true) ||
                        voice.features?.contains("female") == true
                    } ?: langVoices.firstOrNull()
                }
                VoiceGender.MALE -> {
                    langVoices.find { voice ->
                        voice.name.contains("male", ignoreCase = true) ||
                        voice.name.contains("tpd", ignoreCase = true) ||
                        voice.name.contains("-b-", ignoreCase = true) ||
                        voice.name.contains("-d-", ignoreCase = true) ||
                        voice.features?.contains("male") == true
                    } ?: langVoices.lastOrNull()
                }
                VoiceGender.NEUTRAL -> engine.defaultVoice?.takeUnless { it.isNetworkConnectionRequired } ?: langVoices.firstOrNull()
            }

            selectedOfflineVoice?.let { engine.voice = it }
            engine.setPitch(pitch)
            engine.setSpeechRate(rate)

            Log.i(tag, "Applied Persona '${persona.displayName}' with voice '${selectedOfflineVoice?.name}', pitch=$pitch, rate=$rate")
        } catch (e: Exception) {
            Log.w(tag, "Failed to apply voice persona", e)
            engine.setPitch(pitch)
            engine.setSpeechRate(rate)
        }
    }

    /**
     * Applies a new VoicePersona and persists user preference.
     */
    fun setPersona(persona: VoicePersona, save: Boolean = true) {
        _selectedPersona.value = persona
        _speechPitch.value = persona.defaultPitch
        _speechRate.value = persona.defaultRate

        if (save) {
            prefs.edit()
                .putString("pref_voice_persona_id", persona.id)
                .putFloat("pref_voice_pitch", persona.defaultPitch)
                .putFloat("pref_voice_rate", persona.defaultRate)
                .apply()
        }

        tts?.let { queryAndApplyVoice(it, persona, persona.defaultPitch, persona.defaultRate) }
    }

    fun setPitch(pitch: Float, save: Boolean = true) {
        val clamped = pitch.coerceIn(0.6f, 1.5f)
        _speechPitch.value = clamped
        if (save) prefs.edit().putFloat("pref_voice_pitch", clamped).apply()
        tts?.setPitch(clamped)
    }

    fun setSpeechRate(rate: Float, save: Boolean = true) {
        val clamped = rate.coerceIn(0.7f, 1.6f)
        _speechRate.value = clamped
        if (save) prefs.edit().putFloat("pref_voice_rate", clamped).apply()
        tts?.setSpeechRate(clamped)
    }

    /**
     * Pre-warms the AudioTrack buffer by playing an inaudible short token.
     * Drops cold-start latency by ~200-300ms on mobile DACs.
     */
    fun prewarm() {
        if (!isInitialized || tts?.voice?.isNetworkConnectionRequired != false) return
        try {
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0.0f)
            }
            tts?.speak(" ", TextToSpeech.QUEUE_FLUSH, params, "prewarm_silence")
        } catch (ignored: Exception) {}
    }

    fun isSpeakingOrPending(): Boolean = _isSpeaking.value || pendingUtteranceIds.isNotEmpty()

    private fun enqueueSpeak(text: String, queueMode: Int, utteranceId: String) {
        val engine = tts ?: return
        if (engine.voice?.isNetworkConnectionRequired != false) {
            _currentUtteranceId.value = null
            onSpeakingFinished?.invoke()
            return
        }
        pendingUtteranceIds.add(utteranceId)
        val result = engine.speak(text, queueMode, null, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            pendingUtteranceIds.remove(utteranceId)
            if (pendingUtteranceIds.isEmpty()) {
                _isSpeaking.value = false
                _currentUtteranceId.value = null
                onSpeakingFinished?.invoke()
            }
        }
    }

    /**
     * Plays a sample phrase for the specified persona so the user can test the voice.
     */
    fun previewPersona(persona: VoicePersona, pitch: Float = persona.defaultPitch, rate: Float = persona.defaultRate) {
        if (!isInitialized || tts == null) return
        stop()

        tts?.let { queryAndApplyVoice(it, persona, pitch, rate) }
        val sample = persona.samplePhrase
        val utteranceId = "preview_" + UUID.randomUUID().toString().take(6)
        enqueueSpeak(sample, TextToSpeech.QUEUE_FLUSH, utteranceId)
    }

    fun speak(text: String, utteranceId: String = UUID.randomUUID().toString()) {
        if (!isInitialized || tts == null) return

        stop()
        _currentUtteranceId.value = utteranceId

        val cleanText = com.openfield.app.core.text.Markdown.toPlainText(text)
            .replace("•", "")
            .replace(Regex("[ \\t]+"), " ")
            .trim()

        if (cleanText.isNotBlank()) {
            enqueueSpeak(cleanText, TextToSpeech.QUEUE_FLUSH, utteranceId)
        }
    }

    fun speakSentence(
        sentence: String,
        isFirst: Boolean,
        utteranceId: String = UUID.randomUUID().toString(),
        languageTag: String? = null
    ) {
        if (!isInitialized || tts == null) return

        if (isFirst) {
            stop()
        }

        val language = speechScriptLanguage(sentence) ?: languageTag?.let { Locale.forLanguageTag(it).language }
        tts?.let { engine ->
            val voice = if (language == null) selectedOfflineVoice else {
                availableOfflineVoices.firstOrNull { it.locale.toLanguageTag().equals(languageTag, true) && it.locale.language == language }
                    ?: availableOfflineVoices.firstOrNull { it.locale.language == language }
            }
            if (voice == null) return
            if (engine.voice != voice && engine.setVoice(voice) != TextToSpeech.SUCCESS) return
        }

        val cleanText = com.openfield.app.core.text.Markdown.toPlainText(sentence)
            .replace("•", "")
            .replace(Regex("[ \\t]+"), " ")
            .trim()

        if (cleanText.isNotBlank()) {
            val queueMode = if (isFirst) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            enqueueSpeak(cleanText, queueMode, utteranceId)
        }
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (ignored: Exception) {}
        pendingUtteranceIds.clear()
        _isSpeaking.value = false
        _currentUtteranceId.value = null
    }

    fun release() {
        stop()
        try {
            tts?.shutdown()
        } catch (ignored: Exception) {}
        tts = null
        isInitialized = false
    }
}


internal fun speechScriptLanguage(text: String): String? {
    val scripts = text.groupingBy { letter ->
        when (letter) {
            in '\u0B80'..'\u0BFF' -> "ta"
            in '\u0900'..'\u097F' -> "hi"
            in '\u0C00'..'\u0C7F' -> "te"
            in '\u0C80'..'\u0CFF' -> "kn"
            in '\u0D00'..'\u0D7F' -> "ml"
            in '\u0980'..'\u09FF' -> "bn"
            in '\u0A80'..'\u0AFF' -> "gu"
            else -> null
        }
    }.eachCount()
    return scripts.entries.filter { it.key != null }.maxByOrNull { it.value }?.key
}
