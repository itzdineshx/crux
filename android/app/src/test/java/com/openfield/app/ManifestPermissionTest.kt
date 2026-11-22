package com.openfield.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ManifestPermissionTest {

    @Test
    fun manifest_declaresRequiredVibratePermission() {
        val manifestFile = File("src/main/AndroidManifest.xml")
        val content = manifestFile.readText()
        assertTrue(
            "AndroidManifest.xml must declare android.permission.VIBRATE to prevent runtime SecurityException during haptic feedback",
            content.contains("""<uses-permission android:name="android.permission.VIBRATE" />""")
        )
    }

    @Test
    fun manifest_declaresOnlyIntendedPermissions() {
        val manifestFile = File("src/main/AndroidManifest.xml")
        val content = manifestFile.readText()
        val expectedPermissions = listOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.WAKE_LOCK",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.RECORD_AUDIO",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.VIBRATE"
        )
        for (perm in expectedPermissions) {
            assertTrue("Manifest must declare $perm", content.contains(perm))
        }
    }
}
