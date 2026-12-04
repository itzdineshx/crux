package com.openfield.app.feature.ai.context

import com.openfield.app.data.local.dao.SettingsDao
import com.openfield.app.data.local.entity.SettingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Intelligent local memory extractor for CRUX.
 *
 * Runs locally on user prompts to extract durable user facts and preferences
 * (e.g., programming language, brevity, personal context) and persists them in SQLite.
 * Stored facts are automatically injected into future prompt contexts.
 */
object LocalMemoryExtractor {

    internal const val KEY_MEMORIES = "crux_durable_memories"

    /**
     * Extracts durable facts or preferences from a user prompt, if any are explicitly stated.
     */
    fun extractDurableFacts(userPrompt: String): List<String> {
        val trimmed = userPrompt.trim()
        val lower = trimmed.lowercase()
        val facts = mutableListOf<String>()

        // 1. Language & Technology preferences
        when {
            lower.contains("i use kotlin") || lower.contains("i write kotlin") || lower.contains("i code in kotlin") ->
                facts.add("User primarily codes in Kotlin.")
            lower.contains("i use python") || lower.contains("i write python") || lower.contains("i code in python") ->
                facts.add("User primarily codes in Python.")
            lower.contains("i am an android developer") || lower.contains("i develop android") || lower.contains("i build android apps") ->
                facts.add("User is an Android developer.")
            lower.contains("i use jetpack compose") || lower.contains("i use compose") ->
                facts.add("User builds UI using Jetpack Compose.")
        }

        // 2. Output style preferences
        when {
            lower.contains("always be concise") || lower.contains("keep answers concise") || lower.contains("i prefer short answers") ->
                facts.add("User prefers concise, direct responses without filler.")
            lower.contains("always explain in detail") || lower.contains("i prefer detailed explanations") ->
                facts.add("User prefers comprehensive, deeply technical explanations.")
            lower.contains("explain simply") || lower.contains("explain like i'm 5") ->
                facts.add("User prefers simple analogies and beginner-friendly concepts.")
        }

        // 3. Name or personal details
        val nameMatch = Regex("my name is ([a-zA-Z]+)", RegexOption.IGNORE_CASE).find(trimmed)
        if (nameMatch != null) {
            val name = nameMatch.groupValues[1].replaceFirstChar { it.uppercase() }
            facts.add("User's name is $name.")
        }

        // 4. Role or background
        val roleMatch = Regex("i work as an? ([a-zA-Z\\s]{3,25})", RegexOption.IGNORE_CASE).find(trimmed)
        if (roleMatch != null) {
            val role = roleMatch.groupValues[1].trim()
            facts.add("User works as $role.")
        }

        return facts
    }

    /**
     * Persists new facts into local settings storage without duplicates.
     */
    suspend fun saveFacts(settingsDao: SettingsDao, newFacts: List<String>) = withContext(Dispatchers.IO) {
        if (newFacts.isEmpty()) return@withContext
        val existingRaw = settingsDao.getSetting(KEY_MEMORIES) ?: ""
        val existingList = existingRaw.split("\n").map { it.trim() }.filter { it.isNotBlank() }.toMutableSet()
        val beforeCount = existingList.size

        existingList.addAll(newFacts)

        if (existingList.size > beforeCount) {
            val updated = existingList.joinToString("\n")
            settingsDao.setSetting(SettingEntity(key = KEY_MEMORIES, value = updated))
        }
    }

    /**
     * Retrieves stored durable user memories as formatted bullet points.
     */
    suspend fun getFormattedMemories(settingsDao: SettingsDao): String = withContext(Dispatchers.IO) {
        val raw = settingsDao.getSetting(KEY_MEMORIES) ?: return@withContext ""
        val lines = raw.split("\n").map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) "" else lines.joinToString("\n") { "• $it" }
    }
}
