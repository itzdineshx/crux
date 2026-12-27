package com.openfield.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AboutScreenVersionTest {

    @Test
    fun aboutScreen_displaysCurrentReleaseVersion() {
        val file = File("src/main/java/com/openfield/app/feature/settings/AboutScreen.kt")
        val content = file.readText()
        assertFalse(
            "AboutScreen must not hardcode obsolete version 1.0.1, 1.1.0, or 1.1.1",
            content.contains("Version 1.0.1") || content.contains("Version 1.1.0") || content.contains("Version 1.1.1")
        )
        assertTrue(
            "AboutScreen must derive version dynamically from BuildConfig.VERSION_NAME",
            content.contains("BuildConfig.VERSION_NAME")
        )
    }
}
