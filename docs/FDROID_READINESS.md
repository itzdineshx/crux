# F-Droid submission readiness

Status: **blocked pending a free-software OCR implementation that preserves
Crux's OCR capability**. Do not submit the current APK or claim F-Droid
acceptance before this is resolved and the source build is verified.

## Confirmed inputs

- Public source repository: https://github.com/itzdineshx/crux
- Android application ID: `com.openfield.app`
- Latest inspected release: `v1.1.2`, versionCode `14`
- Android root: `android/`; Gradle task: `:app:assembleRelease`
- Project owner confirmed Apache 2.0 for the Crux source; see LICENSE and NOTICE.
- Gemma 4 E2B model and LiteRT-LM are available under Apache 2.0
  according to their upstream projects. Verify the exact model artifact.
- Fastlane English descriptions and a changelog live under
  `fastlane/metadata/android/en-US/`.

## Blocking dependency

`android/app/build.gradle.kts` includes
`com.google.mlkit:text-recognition:16.0.1`.
`LocalOcrEngine.kt` imports Google ML Kit and uses it for bitmap and
scanned-PDF OCR. ML Kit's terms restrict source extraction and Google
describes telemetry/metrics behavior. It is not an eligible free-software
dependency for F-Droid's main repository. The product owner requested
that OCR continue to work; removing OCR is not an acceptable solution.

A candidate free-software OCR engine needs assessment and device testing
before replacing the dependency or creating a separate build flavor.
Keep existing OCR behavior on the regular release until an alternative
meets functional requirements. Document any difference between variants
clearly.

## Remaining verification

1. Implement and test a free-software OCR engine with both PDF pages and
   bitmap inputs. Audit its model files, trained data, native libraries,
   licenses, and source availability.
2. Audit every release dependency and bundled asset for free-software
   licensing, including transitives from LiteRT-LM.
3. Verify the model download requires explicit user initiation and disclose
   that it downloads a large model outside F-Droid.
4. Verify the explicit unsigned release path in CI and F-Droid's environment:
   from `android/`, run `./gradlew :app:assembleRelease
   -PfdroidUnsignedBuild=true`. This flag omits release signing; default
   release builds still require developer signing credentials. F-Droid must
   sign the resulting APK itself.
5. Run `fdroid lint` and `fdroid build` against a proposed metadata YAML,
   and check the resulting APK on an ARM64 device.
6. Add storefront icon and real screenshots, then file a merge request
   in `fdroid/fdroiddata` or a request in `fdroid/rfp` once eligible.

References:
- https://f-droid.org/docs/Inclusion_Policy/
- https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/
- https://developers.google.com/ml-kit/terms
