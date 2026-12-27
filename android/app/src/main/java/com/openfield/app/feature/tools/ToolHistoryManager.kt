package com.openfield.app.feature.tools

import com.openfield.app.data.local.dao.SettingsDao
import com.openfield.app.data.local.entity.SettingEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ToolHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val toolId: String,
    val toolTitle: String,
    val inputText: String,
    val outputText: String,
    val targetLanguage: String = "Spanish",
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Real-time persistent history for AI Utility Tools (Summarize, Translate, Rewrite, etc.).
 * Stored locally in Room's app_settings table (no schema migration needed) and bounded to
 * the most recent 40 runs.
 */
class ToolHistoryManager(
    private val settingsDao: SettingsDao,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    companion object {
        const val SETTINGS_KEY = "tool_run_history"
        const val MAX_ENTRIES = 40

        fun serializeEntries(entries: List<ToolHistoryEntry>): String {
            val array = JSONArray()
            entries.forEach { e ->
                array.put(JSONObject().apply {
                    put("id", e.id)
                    put("toolId", e.toolId)
                    put("toolTitle", e.toolTitle)
                    put("inputText", e.inputText)
                    put("outputText", e.outputText)
                    put("targetLanguage", e.targetLanguage)
                    put("updatedAt", e.updatedAt)
                })
            }
            return array.toString()
        }

        fun parseEntries(json: String?): List<ToolHistoryEntry> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val array = JSONArray(json)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        add(
                            ToolHistoryEntry(
                                id = obj.getString("id"),
                                toolId = obj.optString("toolId", ""),
                                toolTitle = obj.optString("toolTitle", "Tool"),
                                inputText = obj.optString("inputText", ""),
                                outputText = obj.optString("outputText", ""),
                                targetLanguage = obj.optString("targetLanguage", "Spanish"),
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                            )
                        )
                    }
                }.sortedByDescending { it.updatedAt }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    private val _entries = MutableStateFlow<List<ToolHistoryEntry>>(emptyList())
    val entries: StateFlow<List<ToolHistoryEntry>> = _entries.asStateFlow()

    @Volatile
    private var hasMutated = false

    init {
        scope.launch(ioDispatcher) {
            val raw = runCatching { settingsDao.getSetting(SETTINGS_KEY) }.getOrNull()
            if (!hasMutated) {
                _entries.value = parseEntries(raw)
            }
        }
    }

    fun recordRun(
        toolId: String,
        toolTitle: String,
        inputText: String,
        outputText: String,
        targetLanguage: String = "Spanish"
    ) {
        if (inputText.isBlank() || outputText.isBlank()) return
        hasMutated = true
        val entry = ToolHistoryEntry(
            toolId = toolId,
            toolTitle = toolTitle,
            inputText = inputText.trim(),
            outputText = outputText.trim(),
            targetLanguage = targetLanguage,
            updatedAt = System.currentTimeMillis()
        )
        val updated = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
        _entries.value = updated
        scope.launch(ioDispatcher) {
            runCatching {
                settingsDao.setSetting(SettingEntity(SETTINGS_KEY, serializeEntries(updated)))
            }
        }
    }

    fun deleteEntry(id: String) {
        hasMutated = true
        val updated = _entries.value.filterNot { it.id == id }
        _entries.value = updated
        scope.launch(ioDispatcher) {
            runCatching {
                settingsDao.setSetting(SettingEntity(SETTINGS_KEY, serializeEntries(updated)))
            }
        }
    }

    suspend fun clearAll() {
        hasMutated = true
        _entries.value = emptyList()
        runCatching { settingsDao.deleteSetting(SETTINGS_KEY) }
    }
}
