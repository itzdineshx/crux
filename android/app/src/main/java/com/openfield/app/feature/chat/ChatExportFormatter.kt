package com.openfield.app.feature.chat

import com.openfield.app.core.model.ChatMessage

/**
 * Formats a local chat conversation into clean, portable Markdown for sharing or export.
 */
object ChatExportFormatter {

    fun formatConversationMarkdown(
        title: String?,
        messages: List<ChatMessage>,
        assistantLabel: String = "CRUX"
    ): String {
        val cleanTitle = title?.trim()?.ifBlank { null } ?: "Conversation"
        val sb = StringBuilder()
        sb.appendLine("# $cleanTitle")
        sb.appendLine()

        messages.filter { it.text.isNotBlank() }.forEach { msg ->
            val speaker = if (msg.isUser) "You" else assistantLabel
            sb.appendLine("### $speaker")
            sb.appendLine(msg.text.trim())
            if (!msg.sourcePage.isNullOrBlank()) {
                sb.appendLine()
                sb.appendLine("_Source: ${msg.sourcePage.trim()}_")
            }
            sb.appendLine()
        }

        sb.appendLine("---")
        sb.appendLine("_Exported offline from ${assistantLabel}_")
        return sb.toString().trimEnd()
    }
}
