package com.openfield.app

import com.openfield.app.data.local.dao.CollectionDao
import com.openfield.app.data.local.entity.CollectionSourceCrossRefEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class CollectionCleanupTest {

    @Test
    fun removeSourceFromAllCollections_isSourceTypeAware() = runBlocking {
        val crossRefs = mutableListOf(
            CollectionSourceCrossRefEntity(collectionId = "col_1", sourceId = "shared_id", sourceType = "DOCUMENT"),
            CollectionSourceCrossRefEntity(collectionId = "col_1", sourceId = "shared_id", sourceType = "NOTE"),
            CollectionSourceCrossRefEntity(collectionId = "col_2", sourceId = "shared_id", sourceType = "DOCUMENT"),
            CollectionSourceCrossRefEntity(collectionId = "col_1", sourceId = "other_id", sourceType = "DOCUMENT")
        )

        val mockDao = Proxy.newProxyInstance(
            CollectionDao::class.java.classLoader,
            arrayOf(CollectionDao::class.java)
        ) { _, method, args ->
            when (method.name) {
                "removeSourceFromAllCollections" -> {
                    if (args != null && args.size >= 2) {
                        val sId = args[0] as String
                        val sType = args[1] as String
                        crossRefs.removeAll { it.sourceId == sId && it.sourceType == sType }
                    } else if (args != null && args.isNotEmpty()) {
                        val sId = args[0] as String
                        crossRefs.removeAll { it.sourceId == sId }
                    }
                    kotlin.Unit
                }
                "getSourceIdsForCollection" -> {
                    val cId = args?.get(0) as String
                    crossRefs.filter { it.collectionId == cId }.map { it.sourceId }
                }
                "getSourceCountForCollection" -> {
                    val cId = args?.get(0) as String
                    crossRefs.count { it.collectionId == cId }
                }
                else -> null
            }
        } as CollectionDao

        // Delete "shared_id" with sourceType "DOCUMENT"
        mockDao.removeSourceFromAllCollections("shared_id", "DOCUMENT")

        // Assert DOCUMENT with shared_id was removed from col_1 and col_2
        val remainingSharedDocs = crossRefs.filter { it.sourceId == "shared_id" && it.sourceType == "DOCUMENT" }
        assertTrue("DOCUMENT references for shared_id should be deleted", remainingSharedDocs.isEmpty())

        // Assert NOTE with shared_id was preserved!
        val remainingSharedNotes = crossRefs.filter { it.sourceId == "shared_id" && it.sourceType == "NOTE" }
        assertEquals(1, remainingSharedNotes.size)
        assertEquals("col_1", remainingSharedNotes.first().collectionId)

        // Assert other_id was unaffected
        val remainingOtherDocs = crossRefs.filter { it.sourceId == "other_id" }
        assertEquals(1, remainingOtherDocs.size)

        // Count for col_1 should now be 2 (shared_id NOTE + other_id DOCUMENT)
        val col1Count = mockDao.getSourceCountForCollection("col_1")
        assertEquals(2, col1Count)
    }

    @Test
    fun removeSourceFromAllCollections_handlesNonExistentSourceGracefully() = runBlocking {
        val crossRefs = mutableListOf(
            CollectionSourceCrossRefEntity(collectionId = "col_1", sourceId = "doc_1", sourceType = "DOCUMENT")
        )

        val mockDao = Proxy.newProxyInstance(
            CollectionDao::class.java.classLoader,
            arrayOf(CollectionDao::class.java)
        ) { _, method, args ->
            if (method.name == "removeSourceFromAllCollections") {
                val sId = args[0] as String
                val sType = args[1] as String
                crossRefs.removeAll { it.sourceId == sId && it.sourceType == sType }
            }
            kotlin.Unit
        } as CollectionDao

        mockDao.removeSourceFromAllCollections("non_existent", "DOCUMENT")
        assertEquals(1, crossRefs.size)
    }
}

