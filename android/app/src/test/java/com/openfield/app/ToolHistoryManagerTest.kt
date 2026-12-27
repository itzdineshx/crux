package com.openfield.app

import com.openfield.app.data.local.dao.SettingsDao
import com.openfield.app.data.local.entity.SettingEntity
import com.openfield.app.feature.tools.ToolHistoryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolHistoryManagerTest {

    private class FakeSettingsDao : SettingsDao {
        val data = mutableMapOf<String, String>()
        override suspend fun getSetting(key: String) = data[key]
        override suspend fun deleteSetting(key: String) { data.remove(key) }
        override suspend fun setSetting(entity: SettingEntity) { data[entity.key] = entity.value }
        override fun getAllSettingsFlow() = flowOf(emptyList<SettingEntity>())
        override suspend fun getAllSettings() = data.entries.map { SettingEntity(it.key, it.value) }
    }

    @Test
    fun recordDeleteAndClear_persistsAndEnforcesCap(): Unit = runBlocking {
        val dao = FakeSettingsDao()
        val manager = ToolHistoryManager(dao, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)

        manager.recordRun("translate", "Translate", "Hello", "Hola", "Spanish")
        assertEquals(1, manager.entries.value.size)
        assertEquals("Hola", manager.entries.value.first().outputText)

        // Verify JSON round-trip
        val parsed = ToolHistoryManager.parseEntries(dao.getSetting(ToolHistoryManager.SETTINGS_KEY))
        assertEquals(1, parsed.size)
        assertEquals("Spanish", parsed.single().targetLanguage)

        val id = manager.entries.value.first().id
        manager.deleteEntry(id)
        assertTrue(manager.entries.value.isEmpty())

        repeat(45) { i ->
            manager.recordRun("summarize", "Summarize", "Input $i", "Output $i")
        }
        assertEquals(ToolHistoryManager.MAX_ENTRIES, manager.entries.value.size)
        assertEquals("Input 44", manager.entries.value.first().inputText)

        manager.clearAll()
        assertTrue(manager.entries.value.isEmpty())
    }
}
