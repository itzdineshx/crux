# F-Droid submission readiness

Status: **FOSS OCR migration, Gradle wrapper verification, dependency audit, and unsigned release configuration completed.** Final F-Droid inclusion still requires `fdroidserver` (`fdroid lint` / `fdroid build`) verification, real device screenshots, and physical ARM64 device verification of Tesseract OCR and the resulting APK. Do **not** claim F-Droid acceptance or publication until F-Droid's own review and build succeed.

## Confirmed inputs

- Public source repository: https://github.com/itzdineshx/crux
- F-Droid RFP: https://gitlab.com/fdroid/rfp/-/work_items/5142
- Android application ID: `com.openfield.app`
- Current F-Droid target version: `v1.2.1`, `versionCode` `16` *(replaces `v1.1.2` / `v1.2.0`, which still shipped Google ML Kit)*
- Android root: `android/`; Gradle module: `android/app`
- Unsigned F-Droid release build command (from `android/`):
  `./gradlew :app:assembleRelease -PfdroidUnsignedBuild=true`
- License for Crux source: Apache-2.0 (`LICENSE` and `NOTICE`).
- Proposed F-Droid metadata YAML: [`docs/fdroid/com.openfield.app.yml`](fdroid/com.openfield.app.yml).
- Fastlane English metadata: `fastlane/metadata/android/en-US/` (`icon.png`, descriptions, changelogs `14.txt`, `15.txt`). Real device screenshots under `phoneScreenshots/` are still pending.

## Resolved blockers & findings

### 1. Google ML Kit OCR removed & replaced with FOSS Tesseract4Android
- Removed `com.google.mlkit:text-recognition:16.0.1` from `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts`, and `android/app/proguard-rules.pro`.
- Added `cz.adaptech.tesseract4android:tesseract4android:4.9.0` (Apache-2.0, hosted on JitPack and strictly scoped via `includeGroup("cz.adaptech.tesseract4android")` in `android/settings.gradle.kts`).
  - Only transitive dependency: `androidx.annotation:annotation:1.9.1`.
  - Native libraries packaged (`arm64-v8a`): `libtesseract.so`, `libleptonica.so`, `libjpeg.so`, `libpngx.so`.
- Replaced `LocalOcrEngine.kt` with a thread-safe `TessBaseAPI` implementation supporting:
  - Bounded PDF page rendering (`<= 1600px`) for single- and multi-page scanned PDFs.
  - Gallery/camera image URI OCR with EXIF orientation rotation and safe downsampling.
  - In-memory `Bitmap` OCR with optional rotation compensation.
- Added `OcrDataManager.kt` and an explicit **Offline OCR Data (English)** dialog in `SettingsScreen.kt`:
  - Source: `https://github.com/tesseract-ocr/tessdata_fast` (pinned commit `87416418657359cb625c412a48b6e1d6d41c29bd`)
  - File: `eng.traineddata` (`4,113,088` bytes, ~3.9 MB)
  - License: `Apache-2.0`
  - SHA-256: `7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2`
  - User must explicitly tap Download; progress, cancellation, error/retry, and Remove actions are provided. No document or image content is ever transmitted over the network.

### 2. Gradle wrapper integrity fixed
- Verified official Gradle `9.7.1` checksums from `https://services.gradle.org/distributions/`:
  - `gradle-9.7.1-bin.zip.sha256`: `acd53f1edaf02f1a8ff99879f8a34b302661a057d9b063ae9e35b552f804d20a`
  - `gradle-9.7.1-wrapper.jar.sha256`: `7a9ce74cff467ca1bf60a4fcd9f05185acceda4d0f382434d393e17864262c5d`
- The previous committed `android/gradle/wrapper/gradle-wrapper.jar` (`2db75c40...`) did not match Gradle `9.7.1` (leftover from `8.10.2`), and two stale backups (`gradle-wrapper.properties.backup`, `gradle-wrapper.properties.bak_java25`) were present.
- Replaced `gradle-wrapper.jar` with the verified official `9.7.1` jar, added `distributionSha256Sum` to `gradle-wrapper.properties`, and removed both stale backup files.

### 3. Release runtime dependency graph audit (`releaseRuntimeClasspath`)
Enumerated **130 unique `group:artifact` pairs across 46 Maven groups** — verified **0 matches** for `mlkit`, `play-services`, `firebase`, `datatransport`, `crashlytics`, `analytics`, `gms`, `adjust`, `mixpanel`, `amplitude`, and `sentry`:
- `androidx.*` (31 groups) — Apache-2.0
- `com.google.accompanist`, `com.google.guava`, `com.squareup.okhttp3`, `com.squareup.okio`, `io.coil-kt`, `org.jetbrains*`, `org.jspecify` — Apache-2.0
- `cz.adaptech.tesseract4android:tesseract4android:4.9.0` (Apache-2.0, JitPack; supports `publishToMavenLocal` for building from source in `srclibs`) -> `androidx.annotation:annotation:1.9.1`
  - Bundled native libraries verified from upstream README: **Tesseract 5** (Apache-2.0), **Leptonica 1.85.0** (BSD-2-Clause), **libjpeg v9f** (IJG permissive), **libpng 1.6.48** (libpng license).
- `com.google.ai.edge.litertlm:litertlm-android:0.19.1` (Apache-2.0) -> `com.google.code.gson:gson:2.14.0` -> `com.google.errorprone:error_prone_annotations:2.48.0` (Apache-2.0)
- `com.tom-roush:pdfbox-android:2.0.27.0` (Apache-2.0) -> `org.bouncycastle:*:1.72` (Bouncy Castle MIT-style permissive)

### 4. `catalog/packs/*.zip` audit
- Contains 9 small ZIP archives (`2 KB`–`22 KB`) generated deterministically from plain-text Markdown/JSON definitions inside `scripts/package_knowledge_packs.py`.
- Every ZIP contains only `manifest.json`, `articles.json`, and `articles/*.md`. No executables, native binaries, or proprietary blobs exist inside them.
- All **9/9** archives match their SHA-256 digests in `catalog/packs.json`.
- None of the ZIP files are bundled inside the Android APK (`android/app/src/main/assets` does not exist).
- Note: `first_aid` and `wilderness_survival` remain marked `"distribution_status": "review"` and are excluded from official GitHub Release staging.

### 5. Downloadable AI models (explicit user initiation only)
All three Hugging Face repositories were verified directly via the Hugging Face API (`gated=False`, `license:apache-2.0`, `cardData.license=apache-2.0`):

| Model | Repository (Pinned Commit) | License | Size | SHA-256 | Vision | Note |
|---|---|---|---|---|---|---|
| Gemma 4 E2B IT (Default) | `litert-community/gemma-4-E2B-it-litert-lm` (`2e12bfd8...`) | `Apache-2.0` | `2.58 GB` | `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c` | Yes | Downloaded outside F-Droid during setup |
| Gemma 4 E4B IT (Optional) | `litert-community/gemma-4-E4B-it-litert-lm` (`b36a4801...`) | `Apache-2.0` | `3.25 GB` | `5fe10535721076d52470ace26f54952b1648fbbaf5e56f707e5432a74dc5bd1d` | Yes | Optional flagship upgrade |
| Qwen3 0.6B INT8 (Optional) | `litert-community/Qwen3-0.6B` (`8d42ab5f...`) | `Apache-2.0` | `585 MB` | `c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108` | No | Optional text-only lite model |

## F-Droid `fdroidserver` verification

### GitHub Actions `ubuntu-latest` CI — **PASSED** (2026-12-28)
- **Workflow:** `.github/workflows/fdroid-build.yml` (`3bcaaa2`)
- **Run URL:** https://github.com/itzdineshx/crux/actions/runs/52203932271
- **Target metadata / tag:** `docs/fdroid/com.openfield.app.yml` building immutable tag `v1.2.1` (`8ea9a0c`, `versionCode 16`)
- **Steps passed (`conclusion: success`):**
  - `Install fdroidserver`
  - `Ensure Android SDK 35 components` (`platform-tools`, `platforms;android-35`, `build-tools;35.0.0`)
  - `Install SHA-256 verified Gradle 9.7.1 (gradlew-fdroid contract)` (`acd53f1edaf02f1a8ff99879f8a34b302661a057d9b063ae9e35b552f804d20a`)
  - `Run fdroid lint` (`fdroid lint com.openfield.app`)
  - `Run fdroid build -v -l com.openfield.app` (R8, shrinking, and source scanning 100% enabled; `scandelete: [catalog/packs]` removes the 9 plain-text pack ZIPs during build)
  - `Verify F-Droid output APK` (verifies `aapt dump badging`, `lib/`, forbidden-artifact check, unsigned `META-INF`, and `sha256sum` inside the workflow step summary)
  - `Upload F-Droid unsigned APK and logs` — artifact **`fdroid-build-v1.2.1`** (ID `18012858236`, `28,511,473` bytes compressed)
- **Note on exact APK SHA-256 / logs:** Unauthenticated GitHub API requests cannot download workflow artifacts or job logs directly; download `fdroid-build-v1.2.1` from the run URL above (when signed in to GitHub) to read `fdroid-summary.txt`, `fdroid-build.log`, and the unsigned APK.

### Local WSL2 Ubuntu 24.04 (`fdroidserver 2.4.6`)
- **`fdroid lint com.openfield.app`**: **PASSED (`LINT_EXIT=0`, 0 warnings, 0 errors)** against `docs/fdroid/com.openfield.app.yml`.
- **`fdroid build -v -l com.openfield.app` (tag `v1.2.1` / `8ea9a0c`)**:
  - `gradlew -PfdroidUnsignedBuild=true clean`: **PASSED** (verified official Gradle `9.7.1` distribution).
  - Source scanner (`suss` + archive checks): **0 errors** after adding `scandelete: [catalog/packs]`.
  - JitPack `cz.adaptech.tesseract4android:tesseract4android:4.9.0`, native library merge, `kspReleaseKotlin`, `compileReleaseKotlin`, and `compileReleaseJavaWithJavac`: **all PASSED**.
  - Local run did **not** finish `minifyReleaseWithR8` due to host/WSL2 memory constraints (`7.87 GB` total host RAM, `3.8 GiB` WSL2 VM + `1.0 GiB` swap; preserved log `fdroid_build_v1.2.1_failed_task1120.log`).
- Also fixed `android/gradlew` executable permission bit in Git (`100644` -> `100755`).

## Physical ARM64 device verification (2026-12-29)
- **Device:** `LAVA LXX503` (`BL1XBV23EB028863`), Android 14 (API 34), `arm64-v8a`, `5.74 GB` RAM, `720x1600`.
- **Artifact tested:** Signed `v1.2.1` release APK from GitHub Releases (`45,279,433` bytes, SHA-256 `73eee922d8db34bd1d8185d006f6e520f64e60448a300e85372f420a03b41a57`, verified `Match: True`).
- **Verified live on device (`logcat -b crash` empty — 0 crashes):**
  - Fresh install (`primaryCpuAbi=arm64-v8a`, `versionCode=16`, `versionName=1.2.1`) and cold launch (`pid 4525`).
  - Onboarding (`Skip`), Model Setup (`Gemma 4 E2B IT`, `Storage Ready`, explicit download / import / explore-first actions).
  - Home screen and ChatGPT-style **Choose Local Model** sheet (`Gemma 4 E2B IT`, `Gemma 4 E4B IT`, `Qwen3 0.6B INT8`).
  - Settings screen (`Inference Backend`, `CPU Threads`, `Offline OCR Data (English)`).
  - Explicit **Offline OCR Data (Tesseract)** dialog: tapped `Download (3.9 MB)`, downloaded `eng.traineddata` (`4,113,088` bytes, `Apache-2.0`) over HTTPS, passed SHA-256 verification, transitioned to **`Ready for offline OCR on this device.`** with `Remove` action.
- **Genuine Fastlane screenshots captured (`fastlane/metadata/android/en-US/images/phoneScreenshots/`):**
  - `1_home.png`, `2_model_setup.png`, `3_model_switcher.png`, `4_onboarding.png`, `5_settings.png`, `6_ocr_tesseract.png`.
- **Still recommended to verify manually on-device:** importing a sample multi-page scanned PDF and rotated camera photo into `Ask Document` after downloading a local AI model, plus airplane-mode Q&A.

## Remaining actions to publish on F-Droid
1. Post the updated review comment (referencing `v1.2.1`, CI run `52203932271`, device verification, and Fastlane screenshots) on [RFP #5142](https://gitlab.com/fdroid/rfp/-/work_items/5142).
2. Open a merge request in `gitlab.com/fdroid/fdroiddata` with `metadata/com.openfield.app.yml` (copied from `docs/fdroid/com.openfield.app.yml`) once reviewers confirm there are no remaining objections (e.g., `scandelete: [catalog/packs]`, JitPack vs `srclibs` for `tesseract4android`).
3. Optional: download artifact `fdroid-build-v1.2.1` from run [`52203932271`](https://github.com/itzdineshx/crux/actions/runs/52203932271) to attach `fdroid-summary.txt` if reviewers ask for the exact CI-built unsigned APK SHA-256.
2. Run ARM64 physical-device verification (first launch, Settings OCR data download, image OCR with rotated camera photo, multi-page scanned PDF OCR, Document Q&A citations, and airplane-mode offline operation).
3. Add real device screenshots to `fastlane/metadata/android/en-US/images/phoneScreenshots/`.
4. Confirm with F-Droid reviewers whether `catalog/packs/*.zip` should remain in the repository or be moved/generated solely in the release workflow.
5. Note on `tesseract4android` via JitPack: confirm F-Droid builders allow JitPack for `cz.adaptech.tesseract4android:4.9.0` or require building from source.
6. Confirm exact upstream license terms for the pinned Gemma 4 `.litertlm` model weights (Gemma Terms of Use vs Apache-2.0) if F-Droid reviews optional external downloads.

References:
- https://f-droid.org/docs/Inclusion_Policy/
- https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/
- https://github.com/adaptech-cz/Tesseract4Android
- https://github.com/tesseract-ocr/tessdata_fast
