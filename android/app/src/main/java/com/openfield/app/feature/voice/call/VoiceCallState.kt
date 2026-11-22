package com.openfield.app.feature.voice.call

import java.util.UUID

sealed interface VoiceCallState {
    data object Connecting : VoiceCallState
    data class Listening(val userSpeech: String = "", val rmsDb: Float = 0f) : VoiceCallState
    data class Thinking(val query: String) : VoiceCallState
    data class Speaking(val spokenSentence: String = "", val fullResponse: String = "") : VoiceCallState
    data object Paused : VoiceCallState
    data object Ended : VoiceCallState
}

data class VoiceCallTurn(
    val id: String = UUID.randomUUID().toString(),
    val role: String, // "user" or "assistant"
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)
