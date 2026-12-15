package com.openfield.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PackagingConfigTest {

    @Test
    fun buildGradle_restrictsAbiFiltersToArm64() {
        val gradleFile = File("build.gradle.kts")
        val content = gradleFile.readText()
        assertTrue(
            "app/build.gradle.kts must explicitly configure ndk.abiFilters to arm64-v8a to prevent bundling incompatible 32-bit binaries",
            content.contains("""abiFilters += listOf("arm64-v8a")""") || content.contains("""abiFilters += setOf("arm64-v8a")""")
        )
    }

    @Test
    fun buildGradle_configuresReleaseSigning() {
        val gradleFile = File("build.gradle.kts")
        val content = gradleFile.readText()
        assertTrue(
            "app/build.gradle.kts must configure release signingConfig from keystore.properties",
            content.contains("signingConfigs.getByName(\"release\")") && content.contains("keystore.properties")
        )
    }
}
