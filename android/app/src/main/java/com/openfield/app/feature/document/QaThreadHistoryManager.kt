package com.openfield.app.feature.document

import com.openfield.app.core.model.ChatMessage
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

data class QaThreadEntry(
    val id: String,
    val title: String,
    val scopeLabel: String,
    val scopeIds: List<String>,
    val messages: List<ChatMessage>,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Real-time persistent thread history shared by Document Q&A and Cross-Source Q&A.
 * Stored locally in Room's app_settings table (no schema migration required) and capped
 * at 25 threads per namespace.
 */
class QaThreadHistoryManager(
    private val settingsDao: SettingsDao,
    private val settingsKey: String,
    private val scope: CoroutineScope,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    companion object {
        const val DOC_QA_KEY = "document_qa_history"
        const val CROSS_SOURCE_QA_KEY = "cross_source_qa_history"
        const val DEFAULT_MAX_ENTRIES = 25

        fun serializeEntries(entries: List<QaThreadEntry>): String {
            val array = JSONArray()
            entries.forEach { entry ->
                array.put(JSONObject().apply {
                    put("id", entry.id)
                    put("title", entry.title)
                    put("scopeLabel", entry.scopeLabel)
                    put("scopeIds", JSONArray(entry.scopeIds))
                    put("updatedAt", entry.updatedAt)

                    val msgArray = JSONArray()
                    entry.messages.filter { it.isComplete && it.text.isNotBlank() }.forEach { m ->
                        msgArray.put(JSONObject().apply {
                            put("id", m.id)
                            put("isUser", m.isUser)
                            put("text", m.text)
                            put("timestamp", m.timestamp)
                            m.sourcePage?.let { put("sourcePage", it) }
                        })
                    }
                    put("messages", msgArray)
                })
            }
            return array.toString()
        }

        fun parseEntries(json: String?): List<QaThreadEntry> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val array = JSONArray(json)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        val scopeIds = mutableListOf<String>()
                        val idsArr = obj.optJSONArray("scopeIds")
                        if (idsArr != null) {
                            for (k in 0 until idsArr.length()) {
                                scopeIds.add(idsArr.optString(k))
                            }
                        }
                        val messages = mutableListOf<ChatMessage>()
                        val msgArr = obj.optJSONArray("messages")
                        if (msgArr != null) {
                            for (j in 0 until msgArr.length()) {
                                val m = msgArr.getJSONObject(j)
                                messages.add(
                                    ChatMessage(
                                        id = m.optString("id", "${i}_$j"),
                                        isUser = m.optBoolean("isUser", false),
                                        text = m.optString("text", ""),
                                        timestamp = m.optString("timestamp", "Earlier"),
                                        sourcePage = m.optString("sourcePage").ifBlank { null },
                                        isComplete = true
                                    )
                                )
                            }
                        }
                        if (messages.isNotEmpty()) {
                            add(
                                QaThreadEntry(
                                    id = obj.getString("id"),
                                    title = obj.optString("title", "Q&A Session"),
                                    scopeLabel = obj.optString("scopeLabel", "Documents"),
                                    scopeIds = scopeIds,
                                    messages = messages,
                                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                                )
                            )
                        }
                    }
                }.sortedByDescending { it.updatedAt }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    private val _entries = MutableStateFlow<List<QaThreadEntry>>(emptyList())
    val entries: StateFlow<List<QaThreadEntry>> = _entries.asStateFlow()

    @Volatile
    private var hasMutated = false

    init {
        scope.launch(ioDispatcher) {
            val raw = runCatching { settingsDao.getSetting(settingsKey) }.getOrNull()
            if (!hasMutated) {
                _entries.value = parseEntries(raw)
            }
        }
    }

    fun saveOrUpdate(entry: QaThreadEntry) {
        if (entry.messages.none { it.isComplete && it.text.isNotBlank() }) return
        hasMutated = true
        val current = _entries.value.toMutableList()
        current.removeAll { it.id == entry.id }
        current.add(0, entry)
        val trimmed = current.take(maxEntries)
        _entries.value = trimmed
        scope.launch(ioDispatcher) {
            runCatching {
                settingsDao.setSetting(SettingEntity(settingsKey, serializeEntries(trimmed)))
            }
        }
    }

    fun deleteEntry(id: String) {
        hasMutated = true
        val updated = _entries.value.filterNot { it.id == id }
        _entries.value = updated
        scope.launch(ioDispatcher) {
            runCatching {
                settingsDao.setSetting(SettingEntity(settingsKey, serializeEntries(updated)))
            }
        }
    }

    suspend fun clearAll() {
        hasMutated = true
        _entries.value = emptyList()
        runCatching { settingsDao.deleteSetting(settingsKey) }
    }
}
