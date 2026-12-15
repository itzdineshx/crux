package com.openfield.app.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageCalculatorTest {

    @Test
    fun parseFormattedSize_handlesVariousUnits() {
        assertEquals(1024L * 1024L * 1024L, StorageCalculator.parseFormattedSize("1.0 GB"))
        assertEquals(2L * 1024L * 1024L * 1024L, StorageCalculator.parseFormattedSize("2 GB"))
        assertEquals(500L * 1024L * 1024L, StorageCalculator.parseFormattedSize("500 MB"))
        assertEquals(25L * 1024L, StorageCalculator.parseFormattedSize("25 KB"))
        assertEquals(0L, StorageCalculator.parseFormattedSize(""))
        assertEquals(0L, StorageCalculator.parseFormattedSize("invalid"))
    }

    @Test
    fun formatBytes_formatsCorrectly() {
        assertEquals("0 MB", StorageCalculator.formatBytes(0L))
        assertEquals("0 MB", StorageCalculator.formatBytes(-50L))
        assertEquals("500 KB", StorageCalculator.formatBytes(500L * 1024L))
        assertEquals("15.0 MB", StorageCalculator.formatBytes(15L * 1024L * 1024L))
        assertEquals("2.5 GB", StorageCalculator.formatBytes((2.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun calculateBreakdown_whenNoModelInstalled_modelWeightIsZero() {
        val breakdown = StorageCalculator.calculateBreakdown(
            modelBytes = 0L,
            packsDocsBytes = 10L * 1024L * 1024L,
            cacheBytes = 2L * 1024L * 1024L
        )

        assertEquals(0f, breakdown.modelWeight, 0.001f)
        assertEquals("Not downloaded", breakdown.formattedModelSize)
        assertTrue(breakdown.packsDocsWeight > 0.7f)
        assertTrue(breakdown.cacheWeight > 0.1f)
    }

    @Test
    fun calculateBreakdown_whenModelInstalled_reflectsRealProportions() {
        val modelBytes = (2.5 * 1024 * 1024 * 1024).toLong()
        val packsDocsBytes = 25L * 1024L * 1024L
        val cacheBytes = 5L * 1024L * 1024L

        val breakdown = StorageCalculator.calculateBreakdown(
            modelBytes = modelBytes,
            packsDocsBytes = packsDocsBytes,
            cacheBytes = cacheBytes
        )

        assertEquals("2.5 GB", breakdown.formattedModelSize)
        assertTrue(breakdown.modelWeight > 0.95f)
        assertTrue(breakdown.packsDocsWeight < 0.05f)
        assertTrue(breakdown.cacheWeight < 0.02f)
    }

    @Test
    fun calculateBreakdown_allZero_doesNotCrashOrDivideByZero() {
        val breakdown = StorageCalculator.calculateBreakdown(0L, 0L, 0L)
        assertEquals(0L, breakdown.totalBytes)
        assertEquals(0f, breakdown.modelWeight, 0.001f)
        assertEquals(0f, breakdown.packsDocsWeight, 0.001f)
        assertEquals(0f, breakdown.cacheWeight, 0.001f)
        assertEquals("Not downloaded", breakdown.formattedModelSize)
    }
}
