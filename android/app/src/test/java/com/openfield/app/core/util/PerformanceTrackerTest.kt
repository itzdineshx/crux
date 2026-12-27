package com.openfield.app.core.util

import com.openfield.app.feature.ai.engine.AiBackend
import com.openfield.app.feature.ai.engine.LiteRtLmEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceTrackerTest {

    @Test
    fun recordGenerationStats_roundsToOneDecimalPlace() {
        PerformanceTracker.recordGenerationStats(totalTokens = 33, durationMs = 2000L)
        assertEquals(16.5, PerformanceTracker.metrics.value.lastTokensPerSec, 0.01)
        assertEquals(2000L, PerformanceTracker.metrics.value.lastGenerationDurationMs)
    }

    @Test
    fun recordColdInit_updatesBackendAndDuration() {
        PerformanceTracker.recordColdInit(durationMs = 4250L, backend = "CPU (2T)")
        assertEquals(4250L, PerformanceTracker.metrics.value.coldInitTimeMs)
        assertEquals("CPU (2T)", PerformanceTracker.metrics.value.activeBackend)
    }

    @Test
    fun runtimePreferences_clampsThreadsAndNormalizesAutoToCpu() {
        val engine = LiteRtLmEngine()
        engine.setRuntimePreferences(AiBackend.AUTO, 99)
        val (backend, threads) = engine.getRuntimePreferences()
        assertEquals(AiBackend.CPU, backend)
        assertTrue(threads in 1..LiteRtLmEngine.MAX_CPU_THREADS)

        engine.setRuntimePreferences(AiBackend.GPU, 0)
        val (gpuBackend, clampedLow) = engine.getRuntimePreferences()
        assertEquals(AiBackend.GPU, gpuBackend)
        assertEquals(1, clampedLow)
    }
}
