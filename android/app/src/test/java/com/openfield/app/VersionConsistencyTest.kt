package com.openfield.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VersionConsistencyTest {

    @Test
    fun settingsScreen_displaysCurrentReleaseVersion() {
        val file = File("src/main/java/com/openfield/app/feature/settings/SettingsScreen.kt")
        val content = file.readText()
        assertFalse(
            "SettingsScreen must not hardcode obsolete version 1.0.1, 1.1.0, or 1.1.1",
            content.contains("v1.0.1") || content.contains("v1.1.0") || content.contains("v1.1.1")
        )
        assertTrue(
            "SettingsScreen must derive version dynamically from BuildConfig.VERSION_NAME",
            content.contains("BuildConfig.VERSION_NAME") && content.contains("Apache 2.0")
        )
    }

    @Test
    fun profileMenuSheet_displaysCurrentReleaseVersion() {
        val file = File("src/main/java/com/openfield/app/feature/settings/ProfileMenuSheet.kt")
        val content = file.readText()
        assertFalse(
            "ProfileMenuSheet must not hardcode obsolete version 1.0.1, 1.1.0, or 1.1.1",
            content.contains("Version 1.0.1") || content.contains("Version 1.1.0") || content.contains("Version 1.1.1")
        )
        assertTrue(
            "ProfileMenuSheet must derive version dynamically from BuildConfig.VERSION_NAME",
            content.contains("BuildConfig.VERSION_NAME")
        )
    }
}
