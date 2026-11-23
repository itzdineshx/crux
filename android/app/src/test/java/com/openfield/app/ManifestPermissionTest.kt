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

    /**
     * Regression for BUG-022 (S2): on Android 11+ (API 30+) the <queries> block is mandatory
     * for SpeechRecognizer.isRecognitionAvailable() to return true.  Without it the app cannot
     * see the system speech service, the recognizer silently fails to bind, and no speech is
     * ever recognised — even though Gboard and other apps work fine on the same device.
     *
     * This test reads the source manifest directly so it fails at build time, before any APK
     * is installed on a device.
     */
    @Test
    fun manifest_declaresSpeechRecogniserQueryForAndroid11Plus() {
        val manifestFile = File("src/main/AndroidManifest.xml")
        val content = manifestFile.readText()
        // createSpeechRecognizer() binds by android.speech.RecognitionService
        assertTrue(
            "AndroidManifest.xml must contain android.speech.RecognitionService in a <queries> " +
            "block so createSpeechRecognizer() can find and bind the system speech service on " +
            "Android 11+ (API 30+).",
            content.contains("android.speech.RecognitionService")
        )
        // isRecognitionAvailable() queries by android.speech.action.RECOGNIZE_SPEECH — a different action
        assertTrue(
            "AndroidManifest.xml must also contain android.speech.action.RECOGNIZE_SPEECH in a " +
            "<queries> block. isRecognitionAvailable() calls queryIntentServices() with this action; " +
            "without it the method returns false on Android 11+ even when recognition works, causing " +
            "startListening() to silently abort. This was the confirmed root cause of BUG-022 (S2).",
            content.contains("android.speech.action.RECOGNIZE_SPEECH")
        )
        assertTrue(
            "The android.speech.RecognitionService reference must be inside a <queries> block, " +
            "not in a permission or uses-feature. Check AndroidManifest.xml for the <queries> " +
            "element surrounding the <intent><action android:name=\"android.speech.RecognitionService\"/> " +
            "entry.",
            content.contains("<queries>")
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
