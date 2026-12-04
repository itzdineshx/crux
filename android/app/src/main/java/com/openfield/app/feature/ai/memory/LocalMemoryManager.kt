package com.openfield.app.feature.ai.memory

import com.openfield.app.data.local.dao.SettingsDao
import com.openfield.app.data.local.entity.SettingEntity
import com.openfield.app.feature.ai.mode.LenientJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Manages user-controlled on-device personal memory across explicit categories (Phase 3 Gate 7).
 * Zero cloud transmission. Fully inspectable, editable, and clearable by the user.
 */
class LocalMemoryManager(
    private val settingsDao: SettingsDao,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO)
) {
    private val persistenceMutex = Mutex()
    @Volatile private var modified = false
    private val _memories = MutableStateFlow<List<LocalMemoryItem>>(emptyList())
    val memories: StateFlow<List<LocalMemoryItem>> = _memories.asStateFlow()

    init {
        loadPersistedMemories()
    }

    private fun loadPersistedMemories() {
        scope.launch {
            try {
                val rawJson = settingsDao.getSetting(SETTINGS_KEY)
                if (!rawJson.isNullOrBlank()) {
                    val list = (LenientJson.parse(rawJson) as? List<*>) ?: emptyList<Any>()
                    val parsed = list.mapNotNull { item ->
                        val map = item as? Map<*, *> ?: return@mapNotNull null
                        val id = map["id"]?.toString() ?: return@mapNotNull null
                        val catStr = map["category"]?.toString() ?: MemoryCategory.PREFERENCES.name
                        val category = try {
                            MemoryCategory.valueOf(catStr)
                        } catch (e: Exception) {
                            MemoryCategory.PREFERENCES
                        }
                        val content = map["content"]?.toString() ?: return@mapNotNull null
                        val createdAt = (map["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
                        LocalMemoryItem(id = id, category = category, content = content, createdAt = createdAt)
                    }
                    persistenceMutex.withLock { if (!modified) _memories.value = parsed }
                }
            } catch (ignored: Exception) {}
        }
    }

    fun addMemory(category: MemoryCategory, content: String): LocalMemoryItem {
        val sanitized = sanitizeSensitiveInfo(content.trim())
        val item = LocalMemoryItem(category = category, content = sanitized)
        modified = true
        _memories.value = _memories.value + item
        persistMemories()
        return item
    }

    fun updateMemory(id: String, newContent: String) {
        val sanitized = sanitizeSensitiveInfo(newContent.trim())
        modified = true
        _memories.value = _memories.value.map {
            if (it.id == id) it.copy(content = sanitized) else it
        }
        persistMemories()
    }

    fun deleteMemory(id: String) {
        modified = true
        _memories.value = _memories.value.filter { it.id != id }
        persistMemories()
    }

    fun clearAll() {
        modified = true
        _memories.value = emptyList()
        persistMemories()
    }

    /**
     * Formats memory items into a compact context string for LLM prompt prefill.
     * Bounded to a maximum number of items to prevent CPU prompt latency bloat.
     */
    fun buildContextForPrompt(maxItems: Int = 5): String {
        val active = _memories.value.take(maxItems)
        if (active.isEmpty()) return ""

        return buildString {
            append("User Profile & Context:\n")
            active.groupBy { it.category }.forEach { (category, items) ->
                append("- ${category.displayName}: ")
                append(items.joinToString("; ") { it.content })
                append("\n")
            }
        }.trim()
    }

    private fun persistMemories() {
        scope.launch {
            persistenceMutex.withLock {
                writeMemories(_memories.value)
            }
        }
    }

    suspend fun clearForReset(deleteData: suspend () -> Unit) = persistenceMutex.withLock {
        modified = true
        deleteData()
        _memories.value = emptyList()
    }

    private suspend fun writeMemories(current: List<LocalMemoryItem>) {
        try {
            val serializableList = current.map { item ->
                mapOf(
                    "id" to item.id,
                    "category" to item.category.name,
                    "content" to item.content,
                    "createdAt" to item.createdAt
                )
            }
            val json = LenientJson.write(serializableList)
            if (current.isEmpty()) {
                settingsDao.deleteSetting(SETTINGS_KEY)
            } else {
                settingsDao.setSetting(SettingEntity(key = SETTINGS_KEY, value = json))
            }
        } catch (ignored: Exception) {}
    }

    companion object {
        const val SETTINGS_KEY = "user_structured_memories"

        private val CREDIT_CARD_REGEX = Regex("\\b(?:\\d[ -]*?){13,16}\\b")
        private val API_KEY_REGEX = Regex("\\b(?:sk-[a-zA-Z0-9]{20,}|ghp_[a-zA-Z0-9]{20,}|ey[a-zA-Z0-9_-]{30,})\\b")
        private val PASSWORD_REGEX = Regex("(?i)\\b(?:password|passwd|secret|apikey)\\s*[:=]\\s*\\S+")

        fun sanitizeSensitiveInfo(input: String): String {
            var sanitized = input
            sanitized = CREDIT_CARD_REGEX.replace(sanitized, "[REDACTED_CARD]")
            sanitized = API_KEY_REGEX.replace(sanitized, "[REDACTED_API_KEY]")
            sanitized = PASSWORD_REGEX.replace(sanitized, "password: [REDACTED_PASSWORD]")
            return sanitized
        }
    }
}
