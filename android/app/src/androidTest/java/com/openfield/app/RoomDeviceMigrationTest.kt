package com.openfield.app

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.openfield.app.data.local.OpenFieldDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class RoomDeviceMigrationTest {

    private val testDbName = "crux_device_migration_test.db"

    @Before
    fun cleanDatabase() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testMigrations_stepByStep_from3To8_onDevice() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbFile = context.getDatabasePath(testDbName)
        dbFile.parentFile?.mkdirs()

        // 1. Create a raw SQLite DB at Version 3 with initial tables
        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.version = 3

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
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `chat_messages` (
                `id` TEXT NOT NULL,
                `sessionId` TEXT NOT NULL,
                `text` TEXT NOT NULL,
                `isUser` INTEGER NOT NULL,
                `timestamp` INTEGER NOT NULL,
                `isComplete` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )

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
        rawDb.close()

        // 2. Open via Room on device executing migrations 3->4, 4->5, 5->6, 6->7, 7->8
        val roomDb = Room.databaseBuilder(context, OpenFieldDatabase::class.java, testDbName)
            .addMigrations(
                OpenFieldDatabase.MIGRATION_3_4,
                OpenFieldDatabase.MIGRATION_4_5,
                OpenFieldDatabase.MIGRATION_5_6,
                OpenFieldDatabase.MIGRATION_6_7,
                OpenFieldDatabase.MIGRATION_7_8
            )
            .build()

        val openHelper = roomDb.openHelper.writableDatabase
        assertEquals(8, openHelper.version)

        // 3. Verify seeded data survived all migrations intact
        val cursor = openHelper.query("SELECT title, isPinned FROM chat_sessions WHERE id = 'sess_mig_01'")
        assertTrue("Seeded session should exist after migrations", cursor.moveToFirst())
        assertEquals("Migration Pre-Test Session", cursor.getString(0))
        assertEquals(1, cursor.getInt(1))
        cursor.close()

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
    fun testMigrations_jumpFrom3To8_inOneGo_onDevice() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbFile = context.getDatabasePath(testDbName)
        dbFile.parentFile?.mkdirs()

        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.version = 3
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
                OpenFieldDatabase.MIGRATION_7_8
            )
            .build()

        val openHelper = roomDb.openHelper.writableDatabase
        assertEquals(8, openHelper.version)

        val cursor = openHelper.query("SELECT title FROM chat_sessions WHERE id = 'jump_sess_01'")
        assertTrue(cursor.moveToFirst())
        assertEquals("Jump Migration Session", cursor.getString(0))
        cursor.close()

        roomDb.close()
    }
}
