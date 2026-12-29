import java.util.Properties
import java.io.FileInputStream

// F-Droid signs its own APK. Opt in explicitly; normal release builds still require our key.
val fdroidUnsignedBuild = providers.gradleProperty("fdroidUnsignedBuild").orNull == "true"

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.openfield.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.openfield.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 17
        versionName = "1.2.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("release") {
            val keystoreConfigFile = rootProject.file("keystore.properties")
            if (keystoreConfigFile.exists()) {
                val props = Properties().apply {
                    FileInputStream(keystoreConfigFile).use { load(it) }
                }
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            } else if (System.getenv("CRUX_KEYSTORE_FILE") != null) {
                storeFile = file(System.getenv("CRUX_KEYSTORE_FILE"))
                storePassword = System.getenv("CRUX_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CRUX_KEY_ALIAS")
                keyPassword = System.getenv("CRUX_KEY_PASSWORD")
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            } else {
                val isReleaseTask = gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }
                if (isReleaseTask && !fdroidUnsignedBuild) {
                    throw GradleException("Release build requires a configured release keystore via keystore.properties or environment variables (CRUX_KEYSTORE_FILE). Release builds must never use the debug key.")
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (!fdroidUnsignedBuild) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = true
        disable += listOf("UnsafeOptInUsageError", "UnsafeOptInUsageWarning")
    }
}

dependencies {
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)

    // Room Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Background WorkManager for durable downloads
    implementation(libs.androidx.work.runtime.ktx)

    // Optional Biometric App Lock (Apache-2.0 AndroidX)
    implementation(libs.androidx.biometric)

    // LiteRT-LM Local AI Engine (exclude experimental 2.4.0 transitive artifacts from Google internal pom)
    implementation(libs.litertlm.android) {
        exclude(group = "org.jetbrains.kotlin")
        exclude(group = "org.jetbrains.kotlinx")
    }

    // PDFBox Android for real document text extraction
    implementation(libs.pdfbox.android)

    // Tesseract4Android (Apache-2.0) for 100% FOSS offline OCR; traineddata downloaded explicitly by user
    implementation(libs.tesseract4android)

    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
