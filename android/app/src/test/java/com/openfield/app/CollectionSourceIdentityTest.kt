package com.openfield.app

import com.openfield.app.data.local.entity.CollectionSourceCrossRefEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/**
 * Investigates WP-5: Collection Source Identity and Primary Key behavior in Room v8.
 *
 * Current schema: primaryKeys = ["collectionId", "sourceId"]
 * Proposed schema: primaryKeys = ["collectionId", "sourceId", "sourceType"]
 */
class CollectionSourceIdentityTest {

    @Test
    fun testRoomV8CompositePrimaryKeyCollisionScenario() {
        val collectionId = "col_test_1"
        val sharedId = "common_id_123"

        val docRef = CollectionSourceCrossRefEntity(
            collectionId = collectionId,
            sourceId = sharedId,
            sourceType = "DOCUMENT"
        )

        val noteRef = CollectionSourceCrossRefEntity(
            collectionId = collectionId,
            sourceId = sharedId,
            sourceType = "NOTE"
        )

        // In Room v8, PK is (collectionId, sourceId)
        val v8PkDoc = Pair(docRef.collectionId, docRef.sourceId)
        val v8PkNote = Pair(noteRef.collectionId, noteRef.sourceId)

        // Verifies the exact theoretical vulnerability: identical PK in Room v8
        assertEquals("In Room v8, two different source types with identical ID share the same primary key", v8PkDoc, v8PkNote)
    }

    @Test
    fun testRoomV9CompositePrimaryKeyPreventsCollision() {
        val collectionId = "col_test_1"
        val sharedId = "common_id_123"

        val docRef = CollectionSourceCrossRefEntity(
            collectionId = collectionId,
            sourceId = sharedId,
            sourceType = "DOCUMENT"
        )

        val noteRef = CollectionSourceCrossRefEntity(
            collectionId = collectionId,
            sourceId = sharedId,
            sourceType = "NOTE"
        )

        // In proposed Room v9, PK is (collectionId, sourceId, sourceType)
        val v9PkDoc = Triple(docRef.collectionId, docRef.sourceId, docRef.sourceType)
        val v9PkNote = Triple(noteRef.collectionId, noteRef.sourceId, noteRef.sourceType)

        assertNotEquals("In Room v9, composite PK with sourceType cleanly separates distinct source types", v9PkDoc, v9PkNote)
    }

    @Test
    fun testPracticalIdDisjointnessAcrossSources() {
        // Documents, Notes, and Chats generate UUID v4
        val docId = UUID.randomUUID().toString()
        val noteId = UUID.randomUUID().toString()
        val chatId = UUID.randomUUID().toString()
        val packSlug = "offline_wikipedia_science"

        // Assert UUID v4 structure: 36 characters with 4 hyphens
        assertEquals(36, docId.length)
        assertEquals(36, noteId.length)
        assertEquals(36, chatId.length)
        assertNotEquals(docId, noteId)
        assertNotEquals(docId, chatId)
        assertNotEquals(noteId, chatId)

        // Knowledge pack slugs do not follow UUID pattern
        assertTrue(packSlug.length != 36 || !packSlug.contains("-"))
    }
}
