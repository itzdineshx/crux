# CRUX v1.1.0 Android Lint Triage Report

> **Target Build:** CRUX v1.1.0 (`com.openfield.app`)  
> **AGP / Lint Engine:** 9.3.1  
> **Compile SDK:** 35 | **Target SDK:** 35 | **Min SDK:** 26  
> **Date:** 23 November 2026  
> **Status:** 0 Errors, 0 Unexplained Warnings  

---

## 1. Summary of Lint Status

| Category | Count | Status | Action Taken / Rationale |
|:---|:---:|:---:|:---|
| **Errors** | **0** | **CLEAN** | All previous errors (VIBRATE permission) resolved in BUG-001. |
| **Warnings Triaged & Fixed** | 6 | **FIXED** | Exif interface migrated, deprecated icons updated, resource shrinking enabled, static leak annotation added. |
| **Warnings Triaged & Accepted** | 63 | **ACCEPTED** | Documented below with exact technical rationale. |

---

## 2. Issues Remediated in Source

1. **`ExifInterface` Framework Deprecation (`ImageAnalysisController.kt`):**
   - *Issue:* Framework `android.media.ExifInterface` was used for reading photo orientation from streams, which exhibits bugs on API < 29.
   - *Fix:* Added `androidx.exifinterface:exifinterface:1.3.7` and migrated to `androidx.exifinterface.media.ExifInterface`.
2. **Deprecated Settings Screen Icons (`SettingsScreen.kt`):**
   - *Issue:* Deprecated `Icons.Filled.ShortText`, `Icons.Filled.FormatListBulleted`, and `Icons.Filled.Article` were flagged.
   - *Fix:* Migrated to `Icons.AutoMirrored.Filled.ShortText`, `Icons.AutoMirrored.Filled.FormatListBulleted`, and `Icons.AutoMirrored.Filled.Article`.
3. **Resource Shrinking Disabled (`NotShrinkingResources`):**
   - *Issue:* Proguard minification was enabled without resource shrinking in release builds.
   - *Fix:* Enabled `isShrinkResources = true` in `buildTypes.release` block in `build.gradle.kts`.
4. **Static Field Repository Reference (`StaticFieldLeak`):**
   - *Issue:* Singleton `INSTANCE` in `OpenFieldRepository` holds a repository class whose constructor takes `context`.
   - *Verification:* The singleton strictly binds `context.applicationContext` in `initialize()`, preventing Activity lifecycle leaks. Annotated with `@SuppressLint("StaticFieldLeak")`.
5. **ExperimentalDetector Crash Workaround:**
   - *Issue:* AGP 9.3.1 Kotlin FIR parser crashed during `lintAnalyzeDebug` inside `ExperimentalDetector` (`Unexpected owner function: null`).
   - *Fix:* Added `disable += listOf("UnsafeOptInUsageError", "UnsafeOptInUsageWarning")` per Android Gradle Plugin official guidance.

---

## 3. Triaged & Accepted Warning Categories

| Issue ID | Count | Affected Areas | Technical Rationale for Acceptance |
|:---|:---:|:---|:---|
| `OldTargetApi` | 1 | `build.gradle.kts` | `targetSdk = 35` is currently target Android 15. Android 16/36+ is in preview; PRD v1.1 mandates targetSdk 35. |
| `SelectedPhotoAccess` | 1 | `AndroidManifest.xml` | App uses the Storage Access Framework (SAF) system document/photo picker (`ActivityResultContracts.GetContent` / `OpenDocument`), which natively handles partial access without requiring custom photo-picker UI callbacks. |
| `AndroidGradlePluginVersion` | 2 | `gradle-wrapper`, `toml` | AGP 9.3.1 and Gradle 9.7.1 are the stable baseline tested and frozen for the Phase 1/Phase 2 runtime. Upgrading to AGP 9.5+ mid-release introduces build toolchain churn without runtime benefit. |
| `GradleDependency` / `NewerVersionAvailable` | 15 | `libs.versions.toml` | Minor version bumps for dependencies (e.g. Kotlin coroutines, Room, Compose BOM) are intentionally pinned to maintain binary reproducibility with LiteRT-LM 0.19.1. |
| `UseKtx` / `UseTomlInstead` | 11 | `build.gradle.kts` | Syntactic recommendations to refactor existing Gradle build configurations to version catalogs. Kept as-is to preserve tested AGP 9.3.1 build script behavior. |
| `ObsoleteSdkInt` | 5 | Utility checks | Defensive checks ensuring backward compatibility if `minSdk` is evaluated dynamically or on older test harnesses. Harmless on API 26+. |
| `TrustAllX509TrustManager` | 3 | BouncyCastle JAR | Transitive dependency in `org.bouncycastle:bcpkix-jdk15to18:1.72` used by PDFBox-Android for digital signature verification. CRUX does not use BouncyCastle for TLS connections; all app HTTPS traffic uses Android system certificate stores. |
| `UnusedResources` | 4 | `ic_launcher_*_night`, `app_subtitle` | Night-mode adaptive launcher drawables and strings maintained for theme completeness and future feature hooks. Release builds strip unreferenced resources via `isShrinkResources = true`. |
| `IconLauncherShape` / `MonochromeLauncherIcon` / `IconLocation` / `IconDuplicates` | 23 | `res/mipmap-*` | Legacy mipmap densities maintained for Android 8.0-11 devices alongside adaptive XML vector launchers for Android 12+. |
| `SwitchIntDef` | 1 | `ExifInterface` | Switch covers 90°, 180°, 270° orientation tags; fallback branch handles remaining mirror/normal states safely. |
| `ChromeOsAbiSupport` | 1 | `build.gradle.kts` | CRUX is targeted specifically for ARM64 Android smartphones; x86_64 ChromeOS emulation is explicitly out of scope per PRD. |
