package com.openfield.app

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.openfield.app.data.local.OpenFieldDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomDeviceMigrationTest {

    private val testDbName = "crux_device_migration_test.db"

    @Before
    fun cleanDatabase() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase(testDbName)
    }

    private fun createSchema3Baseline(rawDb: SQLiteDatabase) {
        rawDb.version = 3

        // 1. chat_sessions
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `chat_sessions` (
                `id` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `preview` TEXT NOT NULL,
                `lastUpdated` INTEGER NOT NULL,
                `messageCount` INTEGER NOT NULL,
                `isPinned` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_sessions_lastUpdated` ON `chat_sessions` (`lastUpdated`)")

        // 2. chat_messages
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `chat_messages` (
                `id` TEXT NOT NULL,
                `sessionId` TEXT NOT NULL,
                `isUser` INTEGER NOT NULL,
                `text` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL,
                `stepsJson` TEXT,
                `imageUri` TEXT,
                `sourcePage` TEXT,
                `isComplete` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_messages_sessionId` ON `chat_messages` (`sessionId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_messages_timestamp` ON `chat_messages` (`timestamp`)")

        // 3. documents
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `documents` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `uriString` TEXT NOT NULL,
                `sizeBytes` INTEGER NOT NULL,
                `formattedSize` TEXT NOT NULL,
                `pageCount` INTEGER NOT NULL,
                `summary` TEXT NOT NULL,
                `isScanned` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )

        // 4. document_chunks
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `document_chunks` (
                `rowid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `documentId` TEXT NOT NULL,
                `pageNumber` INTEGER NOT NULL,
                `chunkIndex` INTEGER NOT NULL,
                `text` TEXT NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_document_chunks_documentId` ON `document_chunks` (`documentId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_document_chunks_pageNumber` ON `document_chunks` (`pageNumber`)")

        // 5. document_chunks_fts
        rawDb.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `document_chunks_fts` USING FTS4(`text` TEXT NOT NULL, content=`document_chunks`)")

        // 6. knowledge_packs
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `knowledge_packs` (
                `id` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `size` TEXT NOT NULL,
                `isInstalled` INTEGER NOT NULL,
                `category` TEXT NOT NULL,
                `iconColorHex` INTEGER NOT NULL,
                `topicsJson` TEXT NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )

        // 7. app_settings
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `app_settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
    }

    @Test
    fun testMigrations_stepByStep_from3To9_onDevice() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbFile = context.getDatabasePath(testDbName)
        dbFile.parentFile?.mkdirs()

        // 1. Create a raw SQLite DB at Version 3 with full baseline tables
        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        createSchema3Baseline(rawDb)

        // Seed initial session and message
        val sessionValues = ContentValues().apply {
            put("id", "sess_mig_01")
            put("title", "Migration Pre-Test Session")
            put("preview", "Initial message content")
            put("lastUpdated", 1700000000000L)
            put("messageCount", 1)
            put("isPinned", 1)
        }
        rawDb.insert("chat_sessions", null, sessionValues)

        val messageValues = ContentValues().apply {
            put("id", "msg_mig_01")
            put("sessionId", "sess_mig_01")
            put("text", "Initial message content")
            put("isUser", 1)
            put("timestamp", 1700000000000L)
            put("isComplete", 1)
        }
        rawDb.insert("chat_messages", null, messageValues)

        val docValues = ContentValues().apply {
            put("id", "doc_mig_01")
            put("name", "Legacy Document.pdf")
            put("uriString", "content://test/doc.pdf")
            put("sizeBytes", 1024)
            put("formattedSize", "1 KB")
            put("pageCount", 1)
            put("summary", "Legacy summary")
            put("isScanned", 0)
            put("createdAt", 1700000000000L)
        }
        rawDb.insert("documents", null, docValues)
        rawDb.close()

        // 2. Open via Room on device executing migrations 3->4, 4->5, 5->6, 6->7, 7->8
        val roomDb = Room.databaseBuilder(context, OpenFieldDatabase::class.java, testDbName)
            .addMigrations(
                OpenFieldDatabase.MIGRATION_3_4,
                OpenFieldDatabase.MIGRATION_4_5,
                OpenFieldDatabase.MIGRATION_5_6,
                OpenFieldDatabase.MIGRATION_6_7,
                OpenFieldDatabase.MIGRATION_7_8,
                OpenFieldDatabase.MIGRATION_8_9
            )
            .build()

        val openHelper = roomDb.openHelper.writableDatabase
        assertEquals(9, openHelper.version)

        // 3. Verify seeded data survived all migrations intact
        val cursor = openHelper.query("SELECT title, isPinned FROM chat_sessions WHERE id = 'sess_mig_01'")
        assertTrue("Seeded session should exist after migrations", cursor.moveToFirst())
        assertEquals("Migration Pre-Test Session", cursor.getString(0))
        assertEquals(1, cursor.getInt(1))
        cursor.close()

        val docCursor = openHelper.query("SELECT name FROM documents WHERE id = 'doc_mig_01'")
        assertTrue("Seeded document should survive migrations", docCursor.moveToFirst())
        assertEquals("Legacy Document.pdf", docCursor.getString(0))
        docCursor.close()

        // 4. Verify v8 tables exist and are queryable
        val v8ArticlesCursor = openHelper.query("SELECT COUNT(*) FROM knowledge_pack_articles")
        assertTrue(v8ArticlesCursor.moveToFirst())
        assertEquals(0, v8ArticlesCursor.getInt(0))
        v8ArticlesCursor.close()

        val v8SavedAnswersCursor = openHelper.query("SELECT COUNT(*) FROM saved_answers")
        assertTrue(v8SavedAnswersCursor.moveToFirst())
        assertEquals(0, v8SavedAnswersCursor.getInt(0))
        v8SavedAnswersCursor.close()

        val v4DraftsCursor = openHelper.query("SELECT COUNT(*) FROM writing_drafts")
        assertTrue(v4DraftsCursor.moveToFirst())
        assertEquals(0, v4DraftsCursor.getInt(0))
        v4DraftsCursor.close()

        roomDb.close()
    }

    @Test
    fun testMigrations_jumpFrom3To9_inOneGo_onDevice() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbFile = context.getDatabasePath(testDbName)
        dbFile.parentFile?.mkdirs()

        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        createSchema3Baseline(rawDb)

        val sessionValues = ContentValues().apply {
            put("id", "jump_sess_01")
            put("title", "Jump Migration Session")
            put("preview", "Jump test")
            put("lastUpdated", 1700000005000L)
            put("messageCount", 1)
            put("isPinned", 0)
        }
        rawDb.insert("chat_sessions", null, sessionValues)
        rawDb.close()

        val roomDb = Room.databaseBuilder(context, OpenFieldDatabase::class.java, testDbName)
            .addMigrations(
                OpenFieldDatabase.MIGRATION_3_4,
                OpenFieldDatabase.MIGRATION_4_5,
                OpenFieldDatabase.MIGRATION_5_6,
                OpenFieldDatabase.MIGRATION_6_7,
                OpenFieldDatabase.MIGRATION_7_8,
                OpenFieldDatabase.MIGRATION_8_9
            )
            .build()

        val openHelper = roomDb.openHelper.writableDatabase
        assertEquals(9, openHelper.version)

        val cursor = openHelper.query("SELECT title FROM chat_sessions WHERE id = 'jump_sess_01'")
        assertTrue(cursor.moveToFirst())
        assertEquals("Jump Migration Session", cursor.getString(0))
        cursor.close()

        roomDb.close()
    }
}
