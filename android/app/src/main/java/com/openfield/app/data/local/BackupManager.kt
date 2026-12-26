package com.openfield.app.data.local

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.openfield.app.data.local.entity.ChatMessageEntity
import com.openfield.app.data.local.entity.ChatSessionEntity
import com.openfield.app.data.local.entity.LearningSessionEntity
import com.openfield.app.data.local.entity.TroubleshootSessionEntity
import com.openfield.app.data.local.entity.WritingDraftEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Handles 100% offline, local backup and restore of user data (chats, notes, lessons, troubleshoots).
 * Zero cloud dependency — writes directly to user-selected SAF file destination.
 */
class BackupManager(private val database: OpenFieldDatabase) {

    data class BackupPayload(
        val sessions: List<ChatSessionEntity> = emptyList(),
        val messages: List<ChatMessageEntity> = emptyList(),
        val writingDrafts: List<WritingDraftEntity> = emptyList(),
        val troubleshootSessions: List<TroubleshootSessionEntity> = emptyList(),
        val learningSessions: List<LearningSessionEntity> = emptyList()
    ) {
        val totalRecords: Int
            get() = sessions.size + messages.size + writingDrafts.size + troubleshootSessions.size + learningSessions.size
    }

    suspend fun exportBackup(context: Context, destinationUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val payload = BackupPayload(
                sessions = database.chatDao().getAllSessions(),
                messages = database.chatDao().getAllMessages(),
                writingDrafts = database.modeSessionDao().getWritingDraftsList(),
                troubleshootSessions = database.modeSessionDao().getAllTroubleshootSessions(),
                learningSessions = database.modeSessionDao().getAllLearningSessions()
            )

            val jsonString = serializeBackup(payload)
            context.contentResolver.openOutputStream(destinationUri)?.use { outStream ->
                outStream.write(jsonString.toByteArray(Charsets.UTF_8))
                outStream.flush()
            } ?: return@withContext Result.failure(Exception("Could not open destination file for writing"))

            Result.success(payload.totalRecords)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importBackup(context: Context, sourceUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val maxBackupChars = 32 * 1024 * 1024
            val content = StringBuilder()
            context.contentResolver.openInputStream(sourceUri)?.use { inputStream ->
                BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        if (content.length + line.length > maxBackupChars) {
                            return@withContext Result.failure(IllegalArgumentException("Backup file exceeds the 32 MB import limit."))
                        }
                        content.append(line)
                        line = reader.readLine()
                    }
                }
            } ?: return@withContext Result.failure(Exception("Could not open source backup file"))

            importBackup(content.toString())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importBackup(jsonString: String): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val payload = parseBackup(jsonString).getOrThrow()
            restorePayload(payload)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun restorePayload(payload: BackupPayload): Result<Int> = withContext(Dispatchers.IO) {
        try {
            var restoredCount = 0
            database.withTransaction {
                if (payload.sessions.isNotEmpty()) {
                    database.chatDao().insertSessions(payload.sessions)
                    restoredCount += payload.sessions.size
                }
                if (payload.messages.isNotEmpty()) {
                    database.chatDao().insertMessages(payload.messages)
                    restoredCount += payload.messages.size
                }
                if (payload.writingDrafts.isNotEmpty()) {
                    database.modeSessionDao().insertWritingDrafts(payload.writingDrafts)
                    restoredCount += payload.writingDrafts.size
                }
                if (payload.troubleshootSessions.isNotEmpty()) {
                    database.modeSessionDao().insertTroubleshootSessions(payload.troubleshootSessions)
                    restoredCount += payload.troubleshootSessions.size
                }
                if (payload.learningSessions.isNotEmpty()) {
                    database.modeSessionDao().insertLearningSessions(payload.learningSessions)
                    restoredCount += payload.learningSessions.size
                }
            }
            Result.success(restoredCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val CURRENT_BACKUP_VERSION = 1

        fun serializeBackup(payload: BackupPayload, timestamp: Long = System.currentTimeMillis()): String {
            val rootJson = JSONObject().apply {
                put("format", "crux_backup")
                put("version", CURRENT_BACKUP_VERSION)
                put("exportedAt", timestamp)

                // Sessions
                val sessionsArray = JSONArray()
                payload.sessions.forEach { s ->
                    sessionsArray.put(JSONObject().apply {
                        put("id", s.id)
                        put("title", s.title)
                        put("preview", s.preview)
                        put("lastUpdated", s.lastUpdated)
                        put("messageCount", s.messageCount)
                        put("isPinned", s.isPinned)
                    })
                }
                put("sessions", sessionsArray)

                // Messages
                val messagesArray = JSONArray()
                payload.messages.forEach { m ->
                    messagesArray.put(JSONObject().apply {
                        put("id", m.id)
                        put("sessionId", m.sessionId)
                        put("text", m.text)
                        put("isUser", m.isUser)
                        put("timestamp", m.timestamp)
                        put("isComplete", m.isComplete)
                        m.stepsJson?.let { put("stepsJson", it) }
                        m.imageUri?.let { put("imageUri", it) }
                        m.sourcePage?.let { put("sourcePage", it) }
                        m.generationStatus?.let { put("generationStatus", it) }
                    })
                }
                put("messages", messagesArray)

                // Writing Drafts
                val draftsArray = JSONArray()
                payload.writingDrafts.forEach { d ->
                    draftsArray.put(JSONObject().apply {
                        put("id", d.id)
                        put("title", d.title)
                        put("intent", d.intent)
                        put("tone", d.tone)
                        put("content", d.content)
                        put("wordCount", d.wordCount)
                        put("updatedAt", d.updatedAt)
                    })
                }
                put("writingDrafts", draftsArray)

                // Troubleshoot Sessions
                val troubleshootArray = JSONArray()
                payload.troubleshootSessions.forEach { t ->
                    troubleshootArray.put(JSONObject().apply {
                        put("id", t.id)
                        put("problem", t.problem)
                        put("category", t.category)
                        put("currentStepNumber", t.currentStepNumber)
                        put("isResolved", t.isResolved)
                        put("assessmentJson", t.assessmentJson)
                        put("historyJson", t.historyJson)
                        put("updatedAt", t.updatedAt)
                    })
                }
                put("troubleshootSessions", troubleshootArray)

                // Learning Sessions
                val learningArray = JSONArray()
                payload.learningSessions.forEach { l ->
                    learningArray.put(JSONObject().apply {
                        put("id", l.id)
                        put("topic", l.topic)
                        put("level", l.level)
                        put("lessonTitle", l.lessonTitle)
                        put("lessonJson", l.lessonJson)
                        put("isQuizCompleted", l.isQuizCompleted)
                        put("updatedAt", l.updatedAt)
                    })
                }
                put("learningSessions", learningArray)
            }
            return rootJson.toString(2)
        }

        fun parseBackup(jsonString: String): Result<BackupPayload> {
            return try {
                val rootJson = JSONObject(jsonString)
                val format = rootJson.optString("format")
                if (format != "crux_backup" && format != "openfield_backup") {
                    return Result.failure(IllegalArgumentException("Invalid file format: '$format'. Expected CRUX backup."))
                }

                val version = rootJson.optInt("version", -1)
                if (version <= 0 || version > CURRENT_BACKUP_VERSION) {
                    return Result.failure(IllegalArgumentException("Unsupported backup version: $version"))
                }

                val sessionEntities = mutableListOf<ChatSessionEntity>()
                if (rootJson.has("sessions")) {
                    val sessionsArray = rootJson.getJSONArray("sessions")
                    for (i in 0 until sessionsArray.length()) {
                        val obj = sessionsArray.getJSONObject(i)
                        sessionEntities.add(
                            ChatSessionEntity(
                                id = obj.getString("id"),
                                title = obj.getString("title"),
                                preview = obj.optString("preview", ""),
                                lastUpdated = obj.optLong("lastUpdated", System.currentTimeMillis()),
                                messageCount = obj.optInt("messageCount", 0),
                                isPinned = obj.optBoolean("isPinned", false)
                            )
                        )
                    }
                }

                val messageEntities = mutableListOf<ChatMessageEntity>()
                if (rootJson.has("messages")) {
                    val messagesArray = rootJson.getJSONArray("messages")
                    for (i in 0 until messagesArray.length()) {
                        val obj = messagesArray.getJSONObject(i)
                        messageEntities.add(
                            ChatMessageEntity(
                                id = obj.getString("id"),
                                sessionId = obj.getString("sessionId"),
                                text = obj.getString("text"),
                                isUser = obj.getBoolean("isUser"),
                                timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                                isComplete = obj.optBoolean("isComplete", true),
                                stepsJson = obj.optString("stepsJson").ifBlank { null },
                                imageUri = obj.optString("imageUri").ifBlank { null },
                                sourcePage = obj.optString("sourcePage").ifBlank { null },
                                generationStatus = obj.optString("generationStatus").ifBlank { null }
                            )
                        )
                    }
                }

                val draftEntities = mutableListOf<WritingDraftEntity>()
                if (rootJson.has("writingDrafts")) {
                    val draftsArray = rootJson.getJSONArray("writingDrafts")
                    for (i in 0 until draftsArray.length()) {
                        val obj = draftsArray.getJSONObject(i)
                        draftEntities.add(
                            WritingDraftEntity(
                                id = obj.getString("id"),
                                title = obj.getString("title"),
                                intent = obj.optString("intent", "general"),
                                tone = obj.optString("tone", "neutral"),
                                content = obj.getString("content"),
                                wordCount = obj.optInt("wordCount", 0),
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                            )
                        )
                    }
                }

                val troubleshootList = mutableListOf<TroubleshootSessionEntity>()
                if (rootJson.has("troubleshootSessions")) {
                    val array = rootJson.getJSONArray("troubleshootSessions")
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        troubleshootList.add(
                            TroubleshootSessionEntity(
                                id = obj.getString("id"),
                                problem = obj.getString("problem"),
                                category = obj.optString("category", "General"),
                                currentStepNumber = obj.optInt("currentStepNumber", 1),
                                isResolved = obj.optBoolean("isResolved", false),
                                assessmentJson = obj.optString("assessmentJson", "{}"),
                                historyJson = obj.optString("historyJson", "[]"),
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                            )
                        )
                    }
                }

                val learningList = mutableListOf<LearningSessionEntity>()
                if (rootJson.has("learningSessions")) {
                    val array = rootJson.getJSONArray("learningSessions")
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        learningList.add(
                            LearningSessionEntity(
                                id = obj.getString("id"),
                                topic = obj.getString("topic"),
                                level = obj.optString("level", "INTERMEDIATE"),
                                lessonTitle = obj.optString("lessonTitle", ""),
                                lessonJson = obj.optString("lessonJson", "{}"),
                                isQuizCompleted = obj.optBoolean("isQuizCompleted", false),
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                            )
                        )
                    }
                }

                Result.success(
                    BackupPayload(
                        sessions = sessionEntities,
                        messages = messageEntities,
                        writingDrafts = draftEntities,
                        troubleshootSessions = troubleshootList,
                        learningSessions = learningList
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}
