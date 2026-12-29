package com.openfield.app

import com.openfield.app.feature.ai.model.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {

    @Test
    fun catalog_containsRecommendedFlagshipAndLiteModels() {
        assertEquals(4, ModelCatalog.ALL_MODELS.size)
        assertEquals("gemma-4-e2b-it", ModelCatalog.GEMMA_4_E2B.id)
        assertEquals("gemma-4-e4b-it", ModelCatalog.GEMMA_4_E4B.id)
        assertEquals("qwen3-0.6b", ModelCatalog.QWEN_3_0_6B.id)
        assertEquals("functiongemma-270m", ModelCatalog.FUNCTION_GEMMA_270M.id)
        assertTrue(ModelCatalog.GEMMA_4_E2B.isRecommended)
        assertFalse(ModelCatalog.GEMMA_4_E4B.isRecommended)
        assertFalse(ModelCatalog.QWEN_3_0_6B.isRecommended)
        assertFalse(ModelCatalog.FUNCTION_GEMMA_270M.isRecommended)
    }

    @Test
    fun allModels_haveValidLitertlmArtifactHashesAndPinnedUrls() {
        for (model in ModelCatalog.ALL_MODELS) {
            assertTrue("${model.id} must end with .litertlm", model.fileName.endsWith(".litertlm"))
            assertTrue("${model.id} must have positive size", model.sizeBytes > 0L)
            assertTrue("${model.id} must have 64-char hex sha256", model.sha256?.matches(Regex("[a-f0-9]{64}")) == true)
            assertTrue("${model.id} must point to litert-community HF", model.downloadUrl.contains("huggingface.co/litert-community"))
            assertTrue("${model.id} must be pinned to 40-char commit SHA", Regex("/resolve/[a-f0-9]{40}/").containsMatchIn(model.downloadUrl))
        }
    }

    @Test
    fun modelCapabilities_reflectMultimodalVsTextOnly() {
        assertTrue(ModelCatalog.GEMMA_4_E2B.supportsVision)
        assertTrue(ModelCatalog.GEMMA_4_E4B.supportsVision)
        assertFalse(ModelCatalog.QWEN_3_0_6B.supportsVision)
        assertFalse(ModelCatalog.FUNCTION_GEMMA_270M.supportsVision)
        assertEquals(1024, ModelCatalog.FUNCTION_GEMMA_270M.contextLength)
        assertEquals(4096, ModelCatalog.GEMMA_4_E2B.contextLength)
    }

    @Test
    fun findByFileName_matchesAllCatalogArtifacts() {
        assertNotNull(ModelCatalog.findByFileName("gemma-4-E2B-it.litertlm"))
        assertNotNull(ModelCatalog.findByFileName("GEMMA-4-E2B-it.litertlm"))
        assertNotNull(ModelCatalog.findByFileName("gemma-4-E4B-it.litertlm"))
        assertNotNull(ModelCatalog.findByFileName("Qwen3-0.6B.litertlm"))
        assertNotNull(ModelCatalog.findByFileName("mobile_actions_q8_ekv1024.litertlm"))
    }
}
