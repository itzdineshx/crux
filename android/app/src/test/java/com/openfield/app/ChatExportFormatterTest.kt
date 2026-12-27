package com.openfield.app

import com.openfield.app.core.model.ChatMessage
import com.openfield.app.feature.chat.ChatExportFormatter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatExportFormatterTest {

    @Test
    fun formatConversationMarkdown_includesTitleTurnsAndSource() {
        val messages = listOf(
            ChatMessage(id = "1", isUser = true, text = "Explain Ohm's Law", timestamp = "10:00"),
            ChatMessage(id = "2", isUser = false, text = "V = I * R", timestamp = "10:01", sourcePage = "Page 4"),
            ChatMessage(id = "3", isUser = false, text = "   ", timestamp = "10:02")
        )

        val md = ChatExportFormatter.formatConversationMarkdown("Physics Notes", messages)
        assertTrue(md.contains("# Physics Notes"))
        assertTrue(md.contains("### You\nExplain Ohm's Law"))
        assertTrue(md.contains("### CRUX\nV = I * R"))
        assertTrue(md.contains("_Source: Page 4_"))
        assertFalse(md.contains("   \n"))
        assertTrue(md.contains("Exported offline from CRUX"))
    }

    @Test
    fun formatConversationMarkdown_blankTitleFallsBackToConversation() {
        val md = ChatExportFormatter.formatConversationMarkdown("  ", emptyList())
        assertTrue(md.startsWith("# Conversation"))
    }
}
