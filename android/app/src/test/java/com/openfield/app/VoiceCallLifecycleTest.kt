package com.openfield.app

import com.openfield.app.feature.voice.call.VoiceCallState
import com.openfield.app.feature.voice.call.VoiceCallTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCallLifecycleTest {

    @Test
    fun voiceCallState_transitionIntegrity() {
        var state: VoiceCallState = VoiceCallState.Connecting
        assertEquals(VoiceCallState.Connecting, state)

        state = VoiceCallState.Listening(userSpeech = "Hello CRUX", rmsDb = 4.5f)
        assertTrue(state is VoiceCallState.Listening)
        assertEquals("Hello CRUX", (state as VoiceCallState.Listening).userSpeech)
        assertEquals(4.5f, (state as VoiceCallState.Listening).rmsDb, 0.01f)

        state = VoiceCallState.Thinking(query = "Hello CRUX")
        assertTrue(state is VoiceCallState.Thinking)
        assertEquals("Hello CRUX", (state as VoiceCallState.Thinking).query)

        state = VoiceCallState.Speaking(spokenSentence = "Hello! How can I help you today?", fullResponse = "Hello! How can I help you today?")
        assertTrue(state is VoiceCallState.Speaking)
        assertEquals("Hello! How can I help you today?", (state as VoiceCallState.Speaking).spokenSentence)

        state = VoiceCallState.Paused
        assertEquals(VoiceCallState.Paused, state)

        state = VoiceCallState.Ended
        assertEquals(VoiceCallState.Ended, state)
    }

    @Test
    fun voiceCallTurn_propertiesAndRoleIntegrity() {
        val userTurn = VoiceCallTurn(role = "user", text = "What is the boiling point of water?")
        assertEquals("user", userTurn.role)
        assertEquals("What is the boiling point of water?", userTurn.text)
        assertTrue(userTurn.timestamp > 0)
        assertFalse(userTurn.id.isBlank())

        val assistantTurn = VoiceCallTurn(role = "assistant", text = "Water boils at 100 degrees Celsius.")
        assertEquals("assistant", assistantTurn.role)
        assertEquals("Water boils at 100 degrees Celsius.", assistantTurn.text)
    }
}
