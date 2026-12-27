package com.openfield.app

import com.openfield.app.data.local.BackupManager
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupManagerTest {

    @Test
    fun roundTrip_emptyPayload_serializesAndParsesSuccessfully() {
        val payload = BackupManager.BackupPayload()
        val json = BackupManager.serializeBackup(payload, timestamp = 1700000000000L)
        val parseResult = BackupManager.parseBackup(json)

        assertTrue(parseResult.isSuccess)
        val restored = parseResult.getOrThrow()
        assertEquals(0, restored.totalRecords)
        assertTrue(restored.sessions.isEmpty())
        assertTrue(restored.messages.isEmpty())
        assertTrue(restored.writingDrafts.isEmpty())
        assertTrue(restored.troubleshootSessions.isEmpty())
        assertTrue(restored.learningSessions.isEmpty())
    }

    @Test
    fun roundTrip_fullData_preservesAllEntityFields() {
        val original = BackupManager.BackupPayload(
            sessions = listOf(
                ChatSessionEntity(
                    id = "session_1",
                    title = "Quantum Physics",
                    preview = "Tell me about quarks",
                    lastUpdated = 1700000001000L,
                    messageCount = 2,
                    isPinned = true
                )
            ),
            messages = listOf(
                ChatMessageEntity(
                    id = "msg_1",
                    sessionId = "session_1",
                    text = "Tell me about quarks",
                    isUser = true,
                    timestamp = 1700000001500L,
                    isComplete = true
                ),
                ChatMessageEntity(
                    id = "msg_2",
                    sessionId = "session_1",
                    text = "Quarks are elementary particles...",
                    isUser = false,
                    timestamp = 1700000002000L,
                    isComplete = true
                )
            ),
            writingDrafts = listOf(
                WritingDraftEntity(
                    id = "draft_1",
                    title = "Research Proposal",
                    intent = "academic",
                    tone = "formal",
                    content = "This proposal outlines...",
                    wordCount = 250,
                    updatedAt = 1700000003000L
                )
            ),
            troubleshootSessions = listOf(
                TroubleshootSessionEntity(
                    id = "trouble_1",
                    problem = "Water pump failure",
                    category = "Mechanical",
                    currentStepNumber = 3,
                    isResolved = false,
                    assessmentJson = "{\"symptom\":\"vibration\"}",
                    historyJson = "[{\"step\":1}]",
                    updatedAt = 1700000004000L
                )
            ),
            learningSessions = listOf(
                LearningSessionEntity(
                    id = "learn_1",
                    topic = "Fluid Dynamics",
                    level = "ADVANCED",
                    lessonTitle = "Navier-Stokes Equations",
                    lessonJson = "{\"sections\":[]}",
                    isQuizCompleted = true,
                    updatedAt = 1700000005000L
                )
            )
        )

        assertEquals(6, original.totalRecords)

        val json = BackupManager.serializeBackup(original, timestamp = 1700000006000L)
        val parseResult = BackupManager.parseBackup(json)

        assertTrue(parseResult.isSuccess)
        val restored = parseResult.getOrThrow()
        assertEquals(6, restored.totalRecords)

        // Verify session fields
        val session = restored.sessions.first()
        assertEquals("session_1", session.id)
        assertEquals("Quantum Physics", session.title)
        assertEquals("Tell me about quarks", session.preview)
        assertEquals(1700000001000L, session.lastUpdated)
        assertEquals(2, session.messageCount)
        assertTrue(session.isPinned)

        // Verify message fields
        assertEquals(2, restored.messages.size)
        val m1 = restored.messages[0]
        assertEquals("msg_1", m1.id)
        assertEquals("session_1", m1.sessionId)
        assertEquals("Tell me about quarks", m1.text)
        assertTrue(m1.isUser)
        assertTrue(m1.isComplete)

        // Verify draft fields
        val draft = restored.writingDrafts.first()
        assertEquals("draft_1", draft.id)
        assertEquals("Research Proposal", draft.title)
        assertEquals("academic", draft.intent)
        assertEquals("formal", draft.tone)
        assertEquals("This proposal outlines...", draft.content)
        assertEquals(250, draft.wordCount)

        // Verify troubleshoot fields
        val trouble = restored.troubleshootSessions.first()
        assertEquals("trouble_1", trouble.id)
        assertEquals("Water pump failure", trouble.problem)
        assertEquals("Mechanical", trouble.category)
        assertEquals(3, trouble.currentStepNumber)
        assertFalse(trouble.isResolved)
        assertEquals("{\"symptom\":\"vibration\"}", trouble.assessmentJson)

        // Verify learning fields
        val learn = restored.learningSessions.first()
        assertEquals("learn_1", learn.id)
        assertEquals("Fluid Dynamics", learn.topic)
        assertEquals("ADVANCED", learn.level)
        assertEquals("Navier-Stokes Equations", learn.lessonTitle)
        assertTrue(learn.isQuizCompleted)
    }

    @Test
    fun parseBackup_acceptsLegacyOpenFieldBackupFormat() {
        val legacyJson = """
            {
                "format": "openfield_backup",
                "version": 1,
                "exportedAt": 1690000000000,
                "sessions": [
                    {
                        "id": "legacy_s1",
                        "title": "Legacy Chat",
                        "preview": "Hello legacy",
                        "lastUpdated": 1690000000000,
                        "messageCount": 1,
                        "isPinned": false
                    }
                ],
                "messages": []
            }
        """.trimIndent()

        val result = BackupManager.parseBackup(legacyJson)
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertEquals(1, payload.sessions.size)
        assertEquals("legacy_s1", payload.sessions.first().id)
        assertEquals("Legacy Chat", payload.sessions.first().title)
    }

    @Test
    fun parseBackup_rejectsInvalidFormat() {
        val invalidFormatJson = """
            {
                "format": "unauthorized_export",
                "version": 1,
                "sessions": []
            }
        """.trimIndent()

        val result = BackupManager.parseBackup(invalidFormatJson)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Invalid file format") == true)
    }

    @Test
    fun parseBackup_rejectsUnsupportedVersion() {
        val futureVersionJson = """
            {
                "format": "crux_backup",
                "version": 99,
                "sessions": []
            }
        """.trimIndent()

        val result = BackupManager.parseBackup(futureVersionJson)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Unsupported backup version") == true)
    }

    @Test
    fun parseBackup_handlesCorruptOrTruncatedJson() {
        val corruptJson = """{"format": "crux_backup", "version": 1, "sessions": ["""
        val result = BackupManager.parseBackup(corruptJson)
        assertTrue(result.isFailure)
    }

    @Test
    fun parseBackup_handlesLargeDatasetStressTest() {
        val largeMessages = (1..1000).map { i ->
            ChatMessageEntity(
                id = "msg_$i",
                sessionId = "stress_session",
                text = "Synthetic benchmark message content $i with some padding text to simulate a realistic conversation turn.",
                isUser = (i % 2 == 1),
                timestamp = 1700000000000L + i,
                isComplete = true
            )
        }
        val payload = BackupManager.BackupPayload(
            sessions = listOf(
                ChatSessionEntity(
                    id = "stress_session",
                    title = "Stress Test",
                    preview = "Synthetic benchmark",
                    lastUpdated = 1700000001000L,
                    messageCount = 1000,
                    isPinned = false
                )
            ),
            messages = largeMessages
        )

        val json = BackupManager.serializeBackup(payload)
        val parseResult = BackupManager.parseBackup(json)

        assertTrue(parseResult.isSuccess)
        val restored = parseResult.getOrThrow()
        assertEquals(1001, restored.totalRecords)
        assertEquals(1000, restored.messages.size)
        assertEquals("msg_1000", restored.messages.last().id)
    }

    @Test
    fun serializeAndParseBackup_v2ExtendedTablesRoundTrip() {
        val payload = BackupManager.BackupPayload(
            savedAnswers = listOf(
                SavedAnswerEntity(
                    id = "sa_1",
                    question = "What is Ohms law?",
                    answer = "V = I * R",
                    sourceTitle = "Electronics",
                    sourceType = "CHAT",
                    savedAt = 1700000000000L
                )
            ),
            collections = listOf(
                KnowledgeCollectionEntity(
                    id = "col_1",
                    name = "Study",
                    description = "Exam prep",
                    colorHex = 0xFF1769E8L,
                    createdAt = 1700000000000L,
                    updatedAt = 1700000000001L
                )
            ),
            collectionCrossRefs = listOf(
                CollectionSourceCrossRefEntity(
                    collectionId = "col_1",
                    sourceId = "doc_1",
                    sourceType = "DOCUMENT",
                    addedAt = 1700000000002L
                )
            ),
            taskItems = listOf(
                TaskItemEntity(
                    id = "task_1",
                    title = "Review notes",
                    description = "Chapter 3",
                    status = "PENDING",
                    priority = "HIGH",
                    dueDate = 1700086400000L,
                    createdAt = 1700000000000L,
                    updatedAt = 1700000000003L,
                    subtasksJson = "[]",
                    linkedSourceIdsJson = "[]"
                )
            ),
            taskSessions = listOf(
                TaskSessionEntity(
                    id = "ts_1",
                    title = "Research flow",
                    createdAt = 1700000000000L,
                    updatedAt = 1700000000004L,
                    status = "ACTIVE",
                    sourceWorkspace = "DOCUMENT",
                    targetWorkspace = "WRITER",
                    contextPayload = "{}",
                    tagsJson = "[]"
                )
            ),
            settings = listOf(
                SettingEntity(key = "theme_mode", value = "Dark")
            )
        )

        val json = BackupManager.serializeBackup(payload)
        val result = BackupManager.parseBackup(json)
        assertTrue(result.isSuccess)
        val restored = result.getOrThrow()
        assertEquals(6, restored.totalRecords)
        assertEquals("sa_1", restored.savedAnswers.single().id)
        assertEquals("col_1", restored.collections.single().id)
        assertEquals("doc_1", restored.collectionCrossRefs.single().sourceId)
        assertEquals(1700086400000L, restored.taskItems.single().dueDate)
        assertEquals("ts_1", restored.taskSessions.single().id)
        assertEquals("Dark", restored.settings.single().value)
    }

    @Test
    fun encryptAndDecryptBackup_roundTripSucceeds() {
        val original = BackupManager.serializeBackup(
            BackupManager.BackupPayload(
                savedAnswers = listOf(
                    SavedAnswerEntity(
                        id = "enc_1",
                        question = "Secret Q",
                        answer = "Secret A",
                        sourceTitle = "Private",
                        sourceType = "CHAT",
                        savedAt = 1700000000000L
                    )
                )
            )
        )
        val encrypted = BackupManager.encryptBackupJson(original, "correct-horse-99").getOrThrow()
        assertTrue(BackupManager.isEncryptedBackup(encrypted))

        val decrypted = BackupManager.decryptBackupJson(encrypted, "correct-horse-99").getOrThrow()
        val parsed = BackupManager.parseBackup(decrypted).getOrThrow()
        assertEquals("Secret A", parsed.savedAnswers.single().answer)
    }

    @Test
    fun decryptBackup_wrongPassphraseFails() {
        val original = BackupManager.serializeBackup(BackupManager.BackupPayload())
        val encrypted = BackupManager.encryptBackupJson(original, "my-secret-pass").getOrThrow()
        val result = BackupManager.decryptBackupJson(encrypted, "wrong-passphrase")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
    }

    @Test
    fun encryptBackup_rejectsShortPassphrase() {
        val original = BackupManager.serializeBackup(BackupManager.BackupPayload())
        val result = BackupManager.encryptBackupJson(original, "123")
        assertTrue(result.isFailure)
    }

    @Test
    fun decryptBackup_tamperedCiphertextFails() {
        val original = BackupManager.serializeBackup(BackupManager.BackupPayload())
        val encrypted = BackupManager.encryptBackupJson(original, "strong-passphrase").getOrThrow()
        val obj = org.json.JSONObject(encrypted)
        val bytes = java.util.Base64.getDecoder().decode(obj.getString("ciphertext"))
        bytes[0] = (bytes[0].toInt() xor 0xFF).toByte()
        obj.put("ciphertext", java.util.Base64.getEncoder().encodeToString(bytes))
        val result = BackupManager.decryptBackupJson(obj.toString(), "strong-passphrase")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
    }
}
