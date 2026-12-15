package com.openfield.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UserAgentTest {

    @Test
    fun networkClients_useCruxUserAgent() {
        val catalogClientFile = File("src/main/java/com/openfield/app/data/remote/CatalogApiClient.kt")
        val modelDownloadFile = File("src/main/java/com/openfield/app/feature/ai/model/ModelDownloadManager.kt")

        val catalogText = catalogClientFile.readText()
        val downloadText = modelDownloadFile.readText()

        assertFalse("CatalogApiClient must not use OpenField User-Agent", catalogText.contains("\"OpenField-Android\""))
        assertFalse("ModelDownloadManager must not use OpenField User-Agent", downloadText.contains("\"OpenField-Android/1.0\""))

        assertTrue("CatalogApiClient must use CRUX User-Agent", catalogText.contains("\"CRUX-Android"))
        assertTrue("ModelDownloadManager must use CRUX User-Agent", downloadText.contains("\"CRUX-Android"))
    }
}
