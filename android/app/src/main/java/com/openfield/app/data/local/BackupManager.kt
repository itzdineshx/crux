package com.openfield.app.data.local

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.openfield.app.data.local.entity.ChatMessageEntity
import com.openfield.app.data.local.entity.ChatSessionEntity
import com.openfield.app.data.local.entity.CollectionSourceCrossRefEntity
import com.openfield.app.data.local.entity.KnowledgeCollectionEntity
import com.openfield.app.data.local.entity.LearningSessionEntity
import com.openfield.app.data.local.entity.SavedAnswerEntity
import com.openfield.app.data.local.entity.SettingEntity
import com.openfield.app.data.local.entity.TaskItemEntity
import com.openfield.app.data.local.entity.TaskSessionEntity
import com.openfield.app.data.local.entity.TroubleshootSessionEntity
import com.openfield.app.data.local.entity.WritingDraftEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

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
        val learningSessions: List<LearningSessionEntity> = emptyList(),
        val savedAnswers: List<SavedAnswerEntity> = emptyList(),
        val collections: List<KnowledgeCollectionEntity> = emptyList(),
        val collectionCrossRefs: List<CollectionSourceCrossRefEntity> = emptyList(),
        val taskItems: List<TaskItemEntity> = emptyList(),
        val taskSessions: List<TaskSessionEntity> = emptyList(),
        val settings: List<SettingEntity> = emptyList()
    ) {
        val totalRecords: Int
            get() = sessions.size +
                messages.size +
                writingDrafts.size +
                troubleshootSessions.size +
                learningSessions.size +
                savedAnswers.size +
                collections.size +
                collectionCrossRefs.size +
                taskItems.size +
                taskSessions.size +
                settings.size
    }

    suspend fun exportBackup(context: Context, destinationUri: Uri, passphrase: String? = null): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val payload = BackupPayload(
                sessions = database.chatDao().getAllSessions(),
                messages = database.chatDao().getAllMessages(),
                writingDrafts = database.modeSessionDao().getWritingDraftsList(),
                troubleshootSessions = database.modeSessionDao().getAllTroubleshootSessions(),
                learningSessions = database.modeSessionDao().getAllLearningSessions(),
                savedAnswers = database.savedAnswerDao().getSavedAnswers(),
                collections = database.collectionDao().getCollections(),
                collectionCrossRefs = database.collectionDao().getAllCrossRefs(),
                taskItems = database.taskDao().getAllTasks(),
                taskSessions = database.taskSessionDao().getAllSessions(),
                settings = database.settingsDao().getAllSettings()
            )

            val plainJson = serializeBackup(payload)
            val outputText = if (!passphrase.isNullOrEmpty()) {
                encryptBackupJson(plainJson, passphrase).getOrThrow()
            } else {
                plainJson
            }

            context.contentResolver.openOutputStream(destinationUri)?.use { outStream ->
                outStream.write(outputText.toByteArray(Charsets.UTF_8))
                outStream.flush()
            } ?: return@withContext Result.failure(Exception("Could not open destination file for writing"))

            Result.success(payload.totalRecords)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun readBackupText(context: Context, sourceUri: Uri): Result<String> = withContext(Dispatchers.IO) {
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
            Result.success(content.toString())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importBackup(context: Context, sourceUri: Uri, passphrase: String? = null): Result<Int> = withContext(Dispatchers.IO) {
        val rawText = readBackupText(context, sourceUri).getOrElse { return@withContext Result.failure(it) }
        importBackup(rawText, passphrase)
    }

    suspend fun importBackup(jsonString: String, passphrase: String? = null): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val plainJson = if (isEncryptedBackup(jsonString)) {
                if (passphrase.isNullOrEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("This backup is encrypted. Please enter its passphrase."))
                }
                decryptBackupJson(jsonString, passphrase).getOrThrow()
            } else {
                jsonString
            }
            val payload = parseBackup(plainJson).getOrThrow()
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
                payload.savedAnswers.forEach {
                    database.savedAnswerDao().insertSavedAnswer(it)
                    restoredCount++
                }
                payload.collections.forEach {
                    database.collectionDao().insertCollection(it)
                    restoredCount++
                }
                payload.collectionCrossRefs.forEach { ref ->
                    if (database.collectionDao().getCollectionById(ref.collectionId) != null) {
                        database.collectionDao().addSourceToCollection(ref)
                        restoredCount++
                    }
                }
                payload.taskItems.forEach {
                    database.taskDao().insertTask(it)
                    restoredCount++
                }
                payload.taskSessions.forEach {
                    database.taskSessionDao().insertSession(it)
                    restoredCount++
                }
                payload.settings.forEach {
                    database.settingsDao().setSetting(it)
                    restoredCount++
                }
            }
            Result.success(restoredCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val CURRENT_BACKUP_VERSION = 2
        const val ENCRYPTED_BACKUP_FORMAT = "crux_backup_encrypted"
        private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val DEFAULT_PBKDF2_ITERATIONS = 120_000
        private const val KEY_LENGTH_BITS = 256
        private const val SALT_BYTES = 16
        private const val IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        const val MIN_PASSPHRASE_LENGTH = 6

        fun isEncryptedBackup(jsonString: String): Boolean {
            return try {
                JSONObject(jsonString).optString("format") == ENCRYPTED_BACKUP_FORMAT
            } catch (_: Exception) {
                false
            }
        }

        fun encryptBackupJson(plainJson: String, passphrase: String): Result<String> {
            return try {
                require(passphrase.length >= MIN_PASSPHRASE_LENGTH) {
                    "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
                }
                val random = SecureRandom()
                val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
                val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }

                val keyBytes = deriveAesKey(passphrase, salt, DEFAULT_PBKDF2_ITERATIONS)
                val secretKey = SecretKeySpec(keyBytes, "AES")
                val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION).apply {
                    init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                }
                val ciphertext = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
                keyBytes.fill(0)

                val encoder = Base64.getEncoder()
                val envelope = JSONObject().apply {
                    put("format", ENCRYPTED_BACKUP_FORMAT)
                    put("version", 1)
                    put("kdf", KDF_ALGORITHM)
                    put("iterations", DEFAULT_PBKDF2_ITERATIONS)
                    put("salt", encoder.encodeToString(salt))
                    put("iv", encoder.encodeToString(iv))
                    put("ciphertext", encoder.encodeToString(ciphertext))
                }
                Result.success(envelope.toString(2))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        fun decryptBackupJson(encryptedJson: String, passphrase: String): Result<String> {
            return try {
                val envelope = JSONObject(encryptedJson)
                if (envelope.optString("format") != ENCRYPTED_BACKUP_FORMAT) {
                    return Result.failure(IllegalArgumentException("Not an encrypted CRUX backup."))
                }
                val version = envelope.optInt("version", -1)
                if (version != 1) {
                    return Result.failure(IllegalArgumentException("Unsupported encrypted backup version: $version"))
                }
                val iterations = envelope.optInt("iterations", DEFAULT_PBKDF2_ITERATIONS)
                if (iterations < 10_000 || iterations > 1_000_000) {
                    return Result.failure(IllegalArgumentException("Invalid encryption iteration count."))
                }
                val decoder = Base64.getDecoder()
                val salt = decoder.decode(envelope.getString("salt"))
                val iv = decoder.decode(envelope.getString("iv"))
                val ciphertext = decoder.decode(envelope.getString("ciphertext"))

                val keyBytes = deriveAesKey(passphrase, salt, iterations)
                val secretKey = SecretKeySpec(keyBytes, "AES")
                val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION).apply {
                    init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                }
                val plainBytes = try {
                    cipher.doFinal(ciphertext)
                } finally {
                    keyBytes.fill(0)
                }
                Result.success(String(plainBytes, Charsets.UTF_8))
            } catch (_: AEADBadTagException) {
                Result.failure(SecurityException("Incorrect passphrase or corrupted backup file."))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        private fun deriveAesKey(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
            val chars = passphrase.toCharArray()
            val spec = PBEKeySpec(chars, salt, iterations, KEY_LENGTH_BITS)
            return try {
                SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
                chars.fill('\u0000')
            }
        }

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

                // Saved Answers
                val savedAnswersArray = JSONArray()
                payload.savedAnswers.forEach { a ->
                    savedAnswersArray.put(JSONObject().apply {
                        put("id", a.id)
                        put("question", a.question)
                        put("answer", a.answer)
                        put("sourceTitle", a.sourceTitle)
                        put("sourceType", a.sourceType)
                        put("savedAt", a.savedAt)
                    })
                }
                put("savedAnswers", savedAnswersArray)

                // Knowledge Collections
                val collectionsArray = JSONArray()
                payload.collections.forEach { c ->
                    collectionsArray.put(JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("description", c.description)
                        put("colorHex", c.colorHex)
                        put("createdAt", c.createdAt)
                        put("updatedAt", c.updatedAt)
                    })
                }
                put("collections", collectionsArray)

                // Collection Cross-Refs
                val crossRefsArray = JSONArray()
                payload.collectionCrossRefs.forEach { r ->
                    crossRefsArray.put(JSONObject().apply {
                        put("collectionId", r.collectionId)
                        put("sourceId", r.sourceId)
                        put("sourceType", r.sourceType)
                        put("addedAt", r.addedAt)
                    })
                }
                put("collectionCrossRefs", crossRefsArray)

                // Task Items
                val taskItemsArray = JSONArray()
                payload.taskItems.forEach { t ->
                    taskItemsArray.put(JSONObject().apply {
                        put("id", t.id)
                        put("title", t.title)
                        put("description", t.description)
                        put("status", t.status)
                        put("priority", t.priority)
                        t.dueDate?.let { put("dueDate", it) }
                        put("createdAt", t.createdAt)
                        put("updatedAt", t.updatedAt)
                        put("subtasksJson", t.subtasksJson)
                        put("linkedSourceIdsJson", t.linkedSourceIdsJson)
                    })
                }
                put("taskItems", taskItemsArray)

                // Task Sessions
                val taskSessionsArray = JSONArray()
                payload.taskSessions.forEach { s ->
                    taskSessionsArray.put(JSONObject().apply {
                        put("id", s.id)
                        put("title", s.title)
                        put("createdAt", s.createdAt)
                        put("updatedAt", s.updatedAt)
                        put("status", s.status)
                        put("sourceWorkspace", s.sourceWorkspace)
                        put("targetWorkspace", s.targetWorkspace)
                        put("contextPayload", s.contextPayload)
                        put("tagsJson", s.tagsJson)
                    })
                }
                put("taskSessions", taskSessionsArray)

                // App Settings
                val settingsArray = JSONArray()
                payload.settings.forEach { s ->
                    settingsArray.put(JSONObject().apply {
                        put("key", s.key)
                        put("value", s.value)
                    })
                }
                put("settings", settingsArray)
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

                val savedAnswersList = mutableListOf<SavedAnswerEntity>()
                if (rootJson.has("savedAnswers")) {
                    val array = rootJson.getJSONArray("savedAnswers")
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        savedAnswersList.add(
                            SavedAnswerEntity(
                                id = obj.getString("id"),
                                question = obj.getString("question"),
                                answer = obj.getString("answer"),
                                sourceTitle = obj.optString("sourceTitle", ""),
                                sourceType = obj.optString("sourceType", "CHAT"),
                                savedAt = obj.optLong("savedAt", System.currentTimeMillis())
                            )
                        )
                    }
                }

                val collectionsList = mutableListOf<KnowledgeCollectionEntity>()
                if (rootJson.has("collections")) {
                    val array = rootJson.getJSONArray("collections")
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        collectionsList.add(
                            KnowledgeCollectionEntity(
                                id = obj.getString("id"),
                                name = obj.getString("name"),
                                description = obj.optString("description", ""),
                                colorHex = obj.optLong("colorHex", 0xFF1769E8L),
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                            )
                        )
                    }
                }

                val crossRefsList = mutableListOf<CollectionSourceCrossRefEntity>()
                if (rootJson.has("collectionCrossRefs")) {
                    val array = rootJson.getJSONArray("collectionCrossRefs")
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        crossRefsList.add(
                            CollectionSourceCrossRefEntity(
                                collectionId = obj.getString("collectionId"),
                                sourceId = obj.getString("sourceId"),
                                sourceType = obj.optString("sourceType", "DOCUMENT"),
                                addedAt = obj.optLong("addedAt", System.currentTimeMillis())
                            )
                        )
                    }
                }

                val taskItemsList = mutableListOf<TaskItemEntity>()
                if (rootJson.has("taskItems")) {
                    val array = rootJson.getJSONArray("taskItems")
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        taskItemsList.add(
                            TaskItemEntity(
                                id = obj.getString("id"),
                                title = obj.getString("title"),
                                description = obj.optString("description", ""),
                                status = obj.optString("status", "PENDING"),
                                priority = obj.optString("priority", "MEDIUM"),
                                dueDate = if (obj.has("dueDate") && !obj.isNull("dueDate")) obj.getLong("dueDate") else null,
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                                subtasksJson = obj.optString("subtasksJson", "[]"),
                                linkedSourceIdsJson = obj.optString("linkedSourceIdsJson", "[]")
                            )
                        )
                    }
                }

                val taskSessionsList = mutableListOf<TaskSessionEntity>()
                if (rootJson.has("taskSessions")) {
                    val array = rootJson.getJSONArray("taskSessions")
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        taskSessionsList.add(
                            TaskSessionEntity(
                                id = obj.getString("id"),
                                title = obj.getString("title"),
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                                status = obj.optString("status", "ACTIVE"),
                                sourceWorkspace = obj.optString("sourceWorkspace", ""),
                                targetWorkspace = obj.optString("targetWorkspace", ""),
                                contextPayload = obj.optString("contextPayload", "{}"),
                                tagsJson = obj.optString("tagsJson", "[]")
                            )
                        )
                    }
                }

                val settingsList = mutableListOf<SettingEntity>()
                if (rootJson.has("settings")) {
                    val array = rootJson.getJSONArray("settings")
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        settingsList.add(
                            SettingEntity(
                                key = obj.getString("key"),
                                value = obj.getString("value")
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
                        learningSessions = learningList,
                        savedAnswers = savedAnswersList,
                        collections = collectionsList,
                        collectionCrossRefs = crossRefsList,
                        taskItems = taskItemsList,
                        taskSessions = taskSessionsList,
                        settings = settingsList
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}
