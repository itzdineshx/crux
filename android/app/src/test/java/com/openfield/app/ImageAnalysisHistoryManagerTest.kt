package com.openfield.app

import com.openfield.app.core.model.ChatMessage
import com.openfield.app.data.local.dao.SettingsDao
import com.openfield.app.data.local.entity.SettingEntity
import com.openfield.app.feature.ai.mode.ImageAnalysisSections
import com.openfield.app.feature.ai.mode.VisionAnalysisMode
import com.openfield.app.feature.image.ImageAnalysisHistoryEntry
import com.openfield.app.feature.image.ImageAnalysisHistoryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ImageAnalysisHistoryManagerTest {

    private class FakeSettingsDao : SettingsDao {
        val data = mutableMapOf<String, String>()
        override suspend fun getSetting(key: String) = data[key]
        override suspend fun deleteSetting(key: String) { data.remove(key) }
        override suspend fun setSetting(entity: SettingEntity) { data[entity.key] = entity.value }
        override fun getAllSettingsFlow() = flowOf(emptyList<SettingEntity>())
        override suspend fun getAllSettings() = data.entries.map { SettingEntity(it.key, it.value) }
    }

    private fun sampleEntry(id: String, subject: String, updatedAt: Long, imagePath: String? = null) =
        ImageAnalysisHistoryEntry(
            id = id,
            subject = subject,
            question = "What is this?",
            visionMode = VisionAnalysisMode.DIAGNOSTICS,
            savedImagePath = imagePath,
            rawText = "Visible capacitor bulge.",
            sections = ImageAnalysisSections(
                subject = subject,
                whatISee = "A circuit board with a bulging capacitor.",
                importantDetails = listOf("Top vent bulging", "Brown residue nearby"),
                explanation = "Electrolytic capacitor degradation.",
                possibleIdentification = "Damaged PSU capacitor",
                suggestedNextSteps = listOf("Unplug power", "Replace capacitor"),
                uncertaintyAndLimitations = "Verify ESR with meter."
            ),
            followUps = listOf(
                ChatMessage(id = "f1", isUser = true, text = "Is it safe to plug in?", timestamp = "Now"),
                ChatMessage(id = "f2", isUser = false, text = "No, disconnect power first.", timestamp = "Now")
            ),
            updatedAt = updatedAt
        )

    @Test
    fun serializeAndParse_roundTripsAllFieldsAndFollowUps() {
        val entries = listOf(sampleEntry("img_1", "Motherboard Inspection", 1700000000000L))
        val json = ImageAnalysisHistoryManager.serializeEntries(entries)
        val parsed = ImageAnalysisHistoryManager.parseEntries(json)

        assertEquals(1, parsed.size)
        val item = parsed.single()
        assertEquals("img_1", item.id)
        assertEquals("Motherboard Inspection", item.subject)
        assertEquals(VisionAnalysisMode.DIAGNOSTICS, item.visionMode)
        assertEquals(2, item.sections.importantDetails.size)
        assertEquals("Damaged PSU capacitor", item.sections.possibleIdentification)
        assertEquals(2, item.followUps.size)
        assertEquals("No, disconnect power first.", item.followUps[1].text)
    }

    @Test
    fun saveDeleteAndClear_updatesStateAndDeletesImageFiles(): Unit = runBlocking {
        val tempDir = Files.createTempDirectory("img_hist_test").toFile()
        val fakeDao = FakeSettingsDao()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val manager = ImageAnalysisHistoryManager(fakeDao, tempDir, scope, Dispatchers.Unconfined)

        val imgFile = File(tempDir, "img_1.jpg").apply { writeText("fake-jpeg") }
        manager.saveOrUpdate(sampleEntry("img_1", "Scan 1", 1000L, imgFile.absolutePath))
        assertEquals(1, manager.entries.value.size)

        manager.deleteEntry("img_1")
        assertTrue(manager.entries.value.isEmpty())
        assertFalse("Deleting history entry must delete its JPEG file", imgFile.exists())

        val imgFile2 = File(tempDir, "img_2.jpg").apply { writeText("fake-jpeg-2") }
        manager.saveOrUpdate(sampleEntry("img_2", "Scan 2", 2000L, imgFile2.absolutePath))
        manager.clearAll()
        assertTrue(manager.entries.value.isEmpty())
        assertFalse(imgFile2.exists())
        tempDir.deleteRecursively()
    }
}
