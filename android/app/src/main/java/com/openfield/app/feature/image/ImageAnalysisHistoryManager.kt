package com.openfield.app.feature.image

import com.openfield.app.core.model.ChatMessage
import com.openfield.app.data.local.dao.SettingsDao
import com.openfield.app.data.local.entity.SettingEntity
import com.openfield.app.feature.ai.mode.ImageAnalysisSections
import com.openfield.app.feature.ai.mode.VisionAnalysisMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ImageAnalysisHistoryEntry(
    val id: String,
    val subject: String,
    val question: String,
    val visionMode: VisionAnalysisMode,
    val savedImagePath: String?,
    val rawText: String,
    val sections: ImageAnalysisSections,
    val followUps: List<ChatMessage> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Real-time persistent history for Analyze Image.
 * Stores metadata in Room's app_settings table (no schema migration required)
 * and persists compressed photo copies under filesDir/image_history/ so thumbnails
 * and follow-up vision context remain available across app restarts and cache clears.
 */
class ImageAnalysisHistoryManager(
    private val settingsDao: SettingsDao,
    private val historyDir: File,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    companion object {
        const val SETTINGS_KEY = "image_analysis_history"
        const val MAX_ENTRIES = 30

        fun serializeEntries(entries: List<ImageAnalysisHistoryEntry>): String {
            val array = JSONArray()
            entries.forEach { entry ->
                val obj = JSONObject().apply {
                    put("id", entry.id)
                    put("subject", entry.subject)
                    put("question", entry.question)
                    put("visionMode", entry.visionMode.name)
                    entry.savedImagePath?.let { put("savedImagePath", it) }
                    put("rawText", entry.rawText)
                    put("updatedAt", entry.updatedAt)

                    put("sections", JSONObject().apply {
                        put("subject", entry.sections.subject)
                        put("whatISee", entry.sections.whatISee)
                        put("importantDetails", JSONArray(entry.sections.importantDetails))
                        put("explanation", entry.sections.explanation)
                        entry.sections.possibleIdentification?.let { put("possibleIdentification", it) }
                        put("suggestedNextSteps", JSONArray(entry.sections.suggestedNextSteps))
                        entry.sections.uncertaintyAndLimitations?.let { put("uncertaintyAndLimitations", it) }
                    })

                    val followUpsArr = JSONArray()
                    entry.followUps.filter { it.text.isNotBlank() && it.isComplete }.forEach { msg ->
                        followUpsArr.put(JSONObject().apply {
                            put("id", msg.id)
                            put("isUser", msg.isUser)
                            put("text", msg.text)
                            put("timestamp", msg.timestamp)
                        })
                    }
                    put("followUps", followUpsArr)
                }
                array.put(obj)
            }
            return array.toString()
        }

        fun parseEntries(json: String?): List<ImageAnalysisHistoryEntry> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val array = JSONArray(json)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        val modeName = obj.optString("visionMode", VisionAnalysisMode.GENERAL.name)
                        val mode = VisionAnalysisMode.entries.find { it.name == modeName } ?: VisionAnalysisMode.GENERAL

                        val secObj = obj.optJSONObject("sections") ?: JSONObject()
                        val details = jsonArrayToList(secObj.optJSONArray("importantDetails"))
                        val steps = jsonArrayToList(secObj.optJSONArray("suggestedNextSteps"))

                        val sections = ImageAnalysisSections(
                            subject = secObj.optString("subject", obj.optString("subject", "Image Analysis")),
                            whatISee = secObj.optString("whatISee", ""),
                            importantDetails = details,
                            explanation = secObj.optString("explanation", ""),
                            possibleIdentification = secObj.optString("possibleIdentification").ifBlank { null },
                            suggestedNextSteps = steps,
                            uncertaintyAndLimitations = secObj.optString("uncertaintyAndLimitations").ifBlank { null }
                        )

                        val followUps = mutableListOf<ChatMessage>()
                        val fArr = obj.optJSONArray("followUps")
                        if (fArr != null) {
                            for (j in 0 until fArr.length()) {
                                val m = fArr.getJSONObject(j)
                                followUps.add(
                                    ChatMessage(
                                        id = m.optString("id", "${i}_$j"),
                                        isUser = m.optBoolean("isUser", false),
                                        text = m.optString("text", ""),
                                        timestamp = m.optString("timestamp", "Earlier"),
                                        isComplete = true
                                    )
                                )
                            }
                        }

                        add(
                            ImageAnalysisHistoryEntry(
                                id = obj.getString("id"),
                                subject = obj.optString("subject", sections.subject),
                                question = obj.optString("question", ""),
                                visionMode = mode,
                                savedImagePath = obj.optString("savedImagePath").ifBlank { null },
                                rawText = obj.optString("rawText", ""),
                                sections = sections,
                                followUps = followUps,
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                            )
                        )
                    }
                }.sortedByDescending { it.updatedAt }
            } catch (_: Exception) {
                emptyList()
            }
        }

        private fun jsonArrayToList(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    add(arr.optString(i))
                }
            }.filter { it.isNotBlank() }
        }
    }

    private val _entries = MutableStateFlow<List<ImageAnalysisHistoryEntry>>(emptyList())
    val entries: StateFlow<List<ImageAnalysisHistoryEntry>> = _entries.asStateFlow()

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

    /**
     * Copies a prepared local JPEG into persistent app-private storage so the history
     * entry's thumbnail and follow-up vision input survive cache clears and restarts.
     */
    fun persistImageFile(entryId: String, sourcePath: String?): String? {
        if (sourcePath.isNullOrBlank()) return null
        val src = File(sourcePath)
        if (!src.exists() || !src.isFile) return null
        return try {
            if (!historyDir.exists()) historyDir.mkdirs()
            val dest = File(historyDir, "${entryId}.jpg")
            if (src.absolutePath != dest.absolutePath) {
                src.copyTo(dest, overwrite = true)
            }
            dest.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun saveOrUpdate(entry: ImageAnalysisHistoryEntry) {
        hasMutated = true
        val current = _entries.value.toMutableList()
        current.removeAll { it.id == entry.id }
        current.add(0, entry)

        val pruned = if (current.size > MAX_ENTRIES) {
            val dropped = current.subList(MAX_ENTRIES, current.size).toList()
            dropped.forEach { d ->
                d.savedImagePath?.let { path -> runCatching { File(path).delete() } }
            }
            current.take(MAX_ENTRIES)
        } else {
            current
        }

        _entries.value = pruned
        scope.launch(ioDispatcher) {
            runCatching {
                settingsDao.setSetting(SettingEntity(SETTINGS_KEY, serializeEntries(pruned)))
            }
        }
    }

    fun deleteEntry(id: String) {
        hasMutated = true
        val target = _entries.value.find { it.id == id }
        target?.savedImagePath?.let { path -> runCatching { File(path).delete() } }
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
        _entries.value.forEach { entry ->
            entry.savedImagePath?.let { path -> runCatching { File(path).delete() } }
        }
        runCatching {
            if (historyDir.exists()) historyDir.deleteRecursively()
        }
        _entries.value = emptyList()
        runCatching { settingsDao.deleteSetting(SETTINGS_KEY) }
    }
}
