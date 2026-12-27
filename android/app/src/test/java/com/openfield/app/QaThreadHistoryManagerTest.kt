package com.openfield.app

import com.openfield.app.core.model.ChatMessage
import com.openfield.app.data.local.dao.SettingsDao
import com.openfield.app.data.local.entity.SettingEntity
import com.openfield.app.feature.document.QaThreadEntry
import com.openfield.app.feature.document.QaThreadHistoryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QaThreadHistoryManagerTest {

    private class FakeSettingsDao : SettingsDao {
        val data = mutableMapOf<String, String>()
        override suspend fun getSetting(key: String) = data[key]
        override suspend fun deleteSetting(key: String) { data.remove(key) }
        override suspend fun setSetting(entity: SettingEntity) { data[entity.key] = entity.value }
        override fun getAllSettingsFlow() = flowOf(emptyList<SettingEntity>())
        override suspend fun getAllSettings() = data.entries.map { SettingEntity(it.key, it.value) }
    }

    @Test
    fun saveUpdateDeleteAndClear_roundTripsMessagesAndSources(): Unit = runBlocking {
        val dao = FakeSettingsDao()
        val manager = QaThreadHistoryManager(
            dao,
            QaThreadHistoryManager.DOC_QA_KEY,
            CoroutineScope(Dispatchers.Unconfined),
            ioDispatcher = Dispatchers.Unconfined
        )
        val entry = QaThreadEntry(
            id = "thread_1",
            title = "What is the warranty period?",
            scopeLabel = "Manual.pdf",
            scopeIds = listOf("doc_1"),
            messages = listOf(
                ChatMessage(id = "m1", isUser = true, text = "What is the warranty period?", timestamp = "Now"),
                ChatMessage(id = "m2", isUser = false, text = "Two years from purchase.", timestamp = "Now", sourcePage = "Page 12")
            ),
            updatedAt = 1700000000000L
        )
        manager.saveOrUpdate(entry)
        assertEquals(1, manager.entries.value.size)

        val parsed = QaThreadHistoryManager.parseEntries(dao.getSetting(QaThreadHistoryManager.DOC_QA_KEY))
        assertEquals(1, parsed.size)
        assertEquals("Manual.pdf", parsed.single().scopeLabel)
        assertEquals("Page 12", parsed.single().messages[1].sourcePage)

        manager.deleteEntry("thread_1")
        assertTrue(manager.entries.value.isEmpty())

        manager.saveOrUpdate(entry)
        manager.clearAll()
        assertTrue(manager.entries.value.isEmpty())
    }
}
