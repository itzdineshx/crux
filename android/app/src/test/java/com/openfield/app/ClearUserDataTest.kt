package com.openfield.app

import com.openfield.app.data.local.dao.SettingsDao
import com.openfield.app.data.local.entity.SettingEntity
import com.openfield.app.feature.ai.context.LocalMemoryExtractor
import com.openfield.app.feature.ai.memory.LocalMemoryManager
import com.openfield.app.feature.ai.memory.MemoryCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClearUserDataTest {
    @Test
    fun resetClearsPersistedAndInMemoryFacts() = runBlocking {
        val data = mutableMapOf<String, String>()
        val dao = object : SettingsDao {
            override suspend fun getSetting(key: String) = data[key]
            override suspend fun setSetting(entity: SettingEntity) { data[entity.key] = entity.value }
            override suspend fun deleteSetting(key: String) { data.remove(key) }
            override fun getAllSettingsFlow() = flowOf(emptyList<SettingEntity>())
            override suspend fun getAllSettings() = data.entries.map { SettingEntity(it.key, it.value) }
        }
        val scope = kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined)
        val manager = LocalMemoryManager(dao, scope)
        manager.addMemory(MemoryCategory.PREFERENCES, "Prefer short answers")
        LocalMemoryExtractor.saveFacts(dao, listOf("I study geography"))
        assertTrue(data.size == 2)

        manager.clearForReset {
            dao.deleteSetting(LocalMemoryManager.SETTINGS_KEY)
            dao.deleteSetting(LocalMemoryExtractor.KEY_MEMORIES)
        }

        assertNull(dao.getSetting(LocalMemoryManager.SETTINGS_KEY))
        assertNull(dao.getSetting(LocalMemoryExtractor.KEY_MEMORIES))
        assertTrue(manager.memories.value.isEmpty())
        assertTrue(LocalMemoryManager(dao, scope).memories.value.isEmpty())
    }
}
