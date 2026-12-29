# CRUX Release Notes

The next build keeps the First Aid and Wilderness Survival packs out of new official distribution while their scope and source metadata are under review. Existing user-installed copies stay in the local library. Publisher and license fields may be unavailable for older packs.

## Version 1.2.2 — Experience Polish, App Lock & Voice Language Improvements

**Release Date:** December 2026

CRUX v1.2.2 builds on the v1.2.1 F-Droid/FOSS OCR baseline with context-window visibility, biometric security, unified history, free-form image cropping, and real-time voice language pack improvements.

### Highlights & Key Improvements

1. **Chat & Inference Experience:**
   - Added a live **4,096-token Context Budget** bar/counter in Chat and Document Q&A.
   - Added a direct **Reload Model** action inside Settings so backend and CPU thread changes apply immediately without restarting the app.
   - Unified **Recent Activity Timeline** across Chat, Image, Document, Learn, Problem Solver, Write, and Tools.
2. **Multimodal, Security & Localization:**
   - Added **free-form image crop** alongside 90° rotation before image analysis.
   - Added optional **Biometric App Lock** (`androidx.biometric.BiometricPrompt`).
   - Completed string extraction (`strings.xml`) and OpenField/CRUX brand naming unification across Compose screens.
3. **Voice Languages & Real-Time Pack Status:**
   - Kept download polling active when **Download Now** is chosen on mobile data (`forceOnMetered`).
   - Added automatic `ON_RESUME` status refresh when returning from Google's speech downloader or system settings.
   - Added **Google Settings** and **Check** actions plus clearer guidance for languages without a Google offline pack (such as Tamil).

---

## Version 1.2.1 — FOSS OCR (Tesseract4Android) & F-Droid Packaging Release

**Release Date:** December 2026

CRUX v1.2.1 removes the proprietary Google ML Kit text-recognition dependency and replaces it with **Tesseract4Android** (`4.9.0`, Apache-2.0) and an optional, explicitly downloaded, SHA-256 verified English traineddata pack from `tesseract-ocr/tessdata_fast` (Apache-2.0).

### Highlights & Key Improvements

1. **FOSS Offline OCR Migration:**
   - Removed `com.google.mlkit:text-recognition:16.0.1` and all Play Services / Firebase / DataTransport transitive dependencies (`0` matches in `releaseRuntimeClasspath` and inside the unsigned release APK).
   - Added `cz.adaptech.tesseract4android:tesseract4android:4.9.0` (Apache-2.0, single transitive dep `androidx.annotation:annotation:1.9.1`).
   - Added `OcrDataManager` and an explicit **Offline OCR Data (English)** dialog in Settings (`tesseract-ocr/tessdata_fast` commit `87416418657359cb625c412a48b6e1d6d41c29bd`, `eng.traineddata`, `3.9 MB`, Apache-2.0, SHA-256 verified).
   - Rewrote `LocalOcrEngine` with thread-safe `TessBaseAPI`, bounded PDF page rendering, and EXIF rotation handling for camera/gallery images.
2. **Gradle Wrapper Integrity & F-Droid Metadata:**
   - Replaced the stale `gradle-wrapper.jar` with the verified official Gradle `9.7.1` wrapper jar (`7a9ce74cff467ca1bf60a4fcd9f05185acceda4d0f382434d393e17864262c5d`).
   - Added `distributionSha256Sum=acd53f1edaf02f1a8ff99879f8a34b302661a057d9b063ae9e35b552f804d20a` to `gradle-wrapper.properties` and removed obsolete `8.10.2` backup files.
   - Added proposed F-Droid metadata YAML (`docs/fdroid/com.openfield.app.yml`) and updated `docs/FDROID_READINESS.md`.
   - Verified unsigned release APK (`43.17 MB`, `arm64-v8a`), **381/381** JVM unit tests (64 suites), and `lintDebug` (0 errors).

---

## Version 1.2.0 — Multi-Model Switcher, Encrypted Backups, Real-Time History & Performance Release

**Release Date:** December 2026

CRUX v1.2.0 introduces a 3-tier local `.litertlm` model catalog with a ChatGPT-style in-chat model switcher, optional AES-256-GCM encrypted v2 backups, persistent history across all modes, inline multi-mode Chat routing fixes, new document formats, widgets, flashcards, offline task reminders, and engine runtime/performance tuning.

### Highlights & Key Improvements

1. **Multi-Model Catalog & ChatGPT-Style Switcher:**
   - Added optional **Gemma 4 E4B IT** (Flagship, 8 GB+ RAM, Vision + Text) and **Qwen3 0.6B (INT8)** (Lite · Text-only, 3–4 GB RAM) alongside the default **Gemma 4 E2B IT** (`ModelCatalog`, `ModelSwitcherSheet`).
   - Fixed `ModelStorageManager` and `ModelRepository` so all catalog models are properly recognized when installed, verified by exact size/SHA-256, switched, and locally imported.
   - `LiteRtLmEngine` disables vision adapter/image slots for text-only models; `ImageAnalysisScreen` shows a clear notice when vision is unavailable.
2. **Inference & Performance Enhancements:**
   - Added safe Java-side `GPU` → `CPU` fallback in `LiteRtLmEngine` with cleanup of failed GPU instances.
   - Added **Inference Backend** (`CPU (Recommended)` / `GPU (Experimental)`) and **CPU Threads** pickers in Settings, persisted and applied on model load.
   - Synchronized conversation cache access, deduplicated streaming logic, fixed decode tok/s tracking to exclude prefill/TTFT latency, and added `onTrimMemory` idle KV-cache eviction.
   - Expanded **Inference Diagnostics** in Settings with active backend and cold load time.
3. **Chat Multi-Mode Routing & Productivity:**
   - Routed inline chat modes through `ChatModeRouter`, preserving settings/memory on regenerate, keeping multi-turn modes sticky, preserving `imageUri` on edit/branch, and replacing blank error bubbles with clear system messages.
   - Added **inline citation preview** in Document Q&A and a **10-step undo stack** in Create & Write.
4. **Encrypted Backups & Real-Time History:**
   - Upgraded `BackupManager` to **v2** (backwards-compatible with v1) covering saved answers, collections, tasks, task sessions, and settings, with optional **AES-256-GCM + PBKDF2** passphrase encryption.
   - Added real-time persistent history sheets for Image Analysis (with local thumbnails), Learn, Problem Solver, Create & Write, AI Tools, Document Q&A, Cross-Source Q&A, and Calculator.
   - Added **Share as Markdown** exports (Home, Chat, Learn, Problem Solver), conversation pinning, and **Verify Model Integrity** in Settings.
5. **New Formats, Widgets & Study Tools:**
   - Added `.docx`, `.html`, `.htm`, `.csv`, `.tsv`, `.md`, and `.txt` document import alongside PDF.
   - Added 90° image rotation, home-screen **Quick Actions widget**, offline **WorkManager** task due-date reminders, and **Flashcards** review mode in Learn.
6. **Hardening & Release Fixes:**
   - Canonical `itzdineshx/crux` catalog URLs, HTTPS-enforced release checks, Android 15 `ModelDownloadService` `onTimeout` handling, redirect/retry download resumption, streaming SHA-256 pack verification, and release v2/v3 signing parity.
   - Removed unsafe `!!` assertions in `SpeechToTextEngine`, `PdfTextExtractor`, `ImageAnalysisScreen`, `ProblemSolverScreen`, and `TaskAutomationScreen`, and guarded `CitationValidator` JSON decoding.

---

## Version 1.1.2 — Chat UX, Security, Voice Call & Stability Release

**Release Date:** December 2026

CRUX v1.1.2 hardens security, concurrency, cancellation, and persistence across the app, fixes automatic mode hijacking and Markdown/syntax rendering bugs, improves offline Voice Call latency and response depth, and polishes core screens.

### Highlights & Key Improvements

1. **Chat, Markdown & Learning Mode Fixes:**
   - Eliminated unwanted automatic mode switching during plain chat (`ChatController`, `ChatMessageBubble`).
   - Upgraded `SyntaxHighlighter` (exact-case keywords, language-aware `#` comments, `0x` hex parsing, `/* */` and triple-quoted strings) and `Markdown` (preserve `<br/>` in code blocks, decode HTML entities in prose).
   - Removed duplicate `Flow`/`Parts` and concept/code blocks in `DynamicLessonRenderer` and upgraded in-chat `TutorLessonResultCard` with multi-quiz tracking, hints, and score summaries.
   - Added live engine-status pill in `HomeScreen`, O(1) `savedAnswers` lookup, and real camera capture in `MessageComposer`.
2. **Voice Call Latency & Quality:**
   - Reused LiteRT-LM warm conversation KV cache via `sessionId` in `AiOrchestrator.streamVoiceCompanion`, raised `maxTokens` (`170 → 420`) and `temperature` (`0.5 → 0.65`) for fuller natural replies, expanded context to 8 turns, reduced recognizer restart delays, and surfaced a visible note when offline TTS voice is unavailable.
   - Fixed `VoiceCallManager` session reuse and scope leak; resolved Android Lint `[SwitchIntDef]` warning in `SpeechToTextEngine`.
3. **Security, Persistence & Stability Hardening:**
   - Locked down `SvgDiagramView` `WebView` (`allowContentAccess = false`, `blockNetworkLoads = true`, `blockNetworkImage = true`, blocking `WebViewClient`, `onRelease { destroy() }`).
   - Enforced bounded `32 MB` PDF streaming limit, validated sideloaded pack IDs and prevented official-pack overwrites, escaped `topics` with `JSONArray`, and fixed `LocalOcrEngine` downscale cap.
   - Persisted all `AppSettings` fields, preserved `SharedContextManager` refs/image paths, preserved `ChatMessageEntity` metadata + added `32 MB` cap in `BackupManager`, wrapped document/draft deletes in Room transactions, and made `SimpleDateFormat` thread-safe.
   - Fixed `SettingsScreen` TTS leak and main-thread `cacheDir` walk, `GlobalSearchDialog` stuck-spinner risk, camera URI `rememberSaveable` retention, `CreateWriteScreen` clear confirmation, `ToolDetailScreen` cancellation/empty guard, and `CalculatorConverterScreen` dark-mode contrast.
   - Verified **352 Android JVM unit tests**, **9 backend API tests**, `:app:assembleDebugAndroidTest`, and **0 Android Lint errors**.

---

## Version 1.1.1 — Voice Companion, RAG Citation & Build Hardening Release

**Release Date:** December 2026

CRUX v1.1.1 builds on the v1.1.0 hardening baseline with multilingual voice companion fixes, stricter RAG/citation validation, and release CI/signing improvements.

### Highlights & Key Improvements

1. **Voice Companion & Multilingual Speech Recognition (BUG-022):**
   - Multi-select voice language support (`VoiceLanguageManager`) with transparent offline English fallback and speech-recognizer fallback chain hardening.
   - Resolved error-13 repeated model download prompts, TTS/call-loop race conditions, and download spinner state issues.
2. **Document & AI Orchestration Reliability (BUG-020 / BUG-021):**
   - Fixed `PdfTextExtractor` file URI and size resolution and cleanly rejected empty documents.
   - Handled generating and error states in `AiOrchestrator.awaitReady` and refreshed model readiness on screen entry.
   - Strengthened `CitationValidator` and Room v9 schema migration coverage.
3. **CI/CD & Release Pipeline Hardening:**
   - Enabled `abortOnError = true` for Android Lint (`lintDebug`) and added `assembleDebugAndroidTest lintDebug` to Android CI.
   - Updated GitHub Release workflow to stage only published knowledge packs, verify SHA-256 digests, and publish `checksums.txt`.
   - Verified **352 Android JVM unit tests** across **54 test suites** and **9 backend API tests**.

---

## Version 1.1.0 — Production Hardening & Black-Box Quality Release

**Release Date:** November 2026

CRUX v1.1.0 is a comprehensive stabilization, security hardening, and performance optimization release following extensive black-box audit and real-device testing.

> **Important Upgrade Notice (Signing Key Transition):**  
> Starting in v1.1.0, official release builds are signed with a dedicated production release key (`CN=CRUX Release`). Devices with prior development builds signed with the Android debug certificate cannot be upgraded in-place due to signature mismatch (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Please uninstall the previous debug version before installing this production build (or back up chats and drafts via Settings → Export Backup prior to upgrade). Subsequent production releases will maintain uninterrupted in-place upgrades using this release key.

### Highlights & Key Improvements

1. **Native Architecture & Size Optimization (55% Size Drop):**
   - Release APK stripped down to pure `arm64-v8a` ABI, eliminating unused 32-bit and x86 libraries.
   - APK size dropped from 108.1 MB to **48.84 MB**.
2. **Security & Data Integrity Hardening:**
   - **Atomic Backup Transactions (BUG-012):** Wrapped database restore operations in Room transactions to prevent orphaned data on interruption.
   - **Zip Bomb & Path Traversal Protection (BUG-009):** Enforced 50 MB archive limits, 100 MB decompressed limits, and path normalization on knowledge pack installations.
   - **Complete Data Deletion (BUG-008):** "Clear All Data" in Settings now cleanly purges structured local memory facts alongside conversations and document indices.
3. **Performance & Stability Fixes:**
   - **Catastrophic Regex Backtracking Elimination (BUG-013):** Eliminated a 55.8-second UI freeze in Mermaid diagram rendering by implementing fast-path arrow matching.
   - **Intent Detector Routing (BUG-011):** Corrected intent detection precedence so specific workflows (Translate, Summarize, Write, Solve) are not misrouted by general question prefixes.
   - **Multilingual Search (BUG-010):** Updated search sanitization to preserve Unicode Combining Marks (`\p{M}`) for full fidelity in Hindi matras and Tamil scripts.
4. **Offline Knowledge Pack Infrastructure:**
   - Synchronized offline catalog metadata with physical archive digests.
   - Deterministic knowledge pack zip creation for reproducible builds.
5. **Quality Verification:**
   - 311 Android JVM unit tests across 50 test suites (100% green across 3 consecutive runs).
   - 9 FastAPI backend integration tests.

---

## Version 1.0.1 — Hands-Free Offline Voice Companion Release

**Release Date:** November 2026

CRUX v1.0.1 introduces the **Hands-Free Offline Voice Companion**—a continuous, real-time voice call experience powered 100% locally by Google Gemma 4 E2B IT and LiteRT-LM. Users can engage in continuous spoken dialogue with the on-device AI without pressing buttons between turns, backed by low-latency sentence-pipelined audio playback and an interactive tri-color fluid waveform visualizer:

---

### Highlights & Key Features

#### 1. Continuous Hands-Free Voice Call Loop (`VoiceCallManager`)
- **Autonomous Turn-Taking:** Operates like a real phone call with an uninterrupted finite state loop:
  `LISTENING` $\rightarrow$ `THINKING` $\rightarrow$ `SPEAKING` $\rightarrow$ `LISTENING`.
- **Instant "Barge-in" Interruption:** Seamlessly stops AI speech and cancels active token generation the moment the user taps the waveform or starts speaking.
- **Hands-Free Call Dock:** On-screen controls for Mic Mute/Unmute, Call Pause/Resume, Speakerphone Toggle, and End Call with duration timer.
- **Turn-by-Turn Transcript Sheet:** Slide-up transcript drawer recording timestamps, turn roles, dialogue text, and 1-tap clipboard copying.

#### 2. Ultra-Low-Latency Sentence-Pipelined TTS (< 1.8s Response)
- **Sentence-Boundary Token Streaming (`SentenceStreamingBuffer`):** Buffers incoming token streams and dispatches complete sentences on punctuation boundaries (`.`, `!`, `?`, `\n`) with decimal and abbreviation protection (`Dr.`, `e.g.`, `3.14`).
- **Immediate Playback:** Plays the first sentence aloud while subsequent sentences continue generating on CPU, dropping perceived voice latency from 8–10s down to ~1.2s–1.8s.
- **Voice Prompt Contract (`PromptBuilder.buildVoiceCompanionPrompt`):** Directs Gemma 4 to answer conversationally in 1 to 3 short sentences without markdown clutter or conversational filler.

#### 3. ChatGPT-Style Adaptive Orb Visualizer (`CruxAdaptiveOrb`)
- **Living Centerpiece Sphere:** Centerpiece living sphere reacting with spring physics to vocal amplitude and agent states (`Idle`, `Listening`, `Thinking`, `Speaking`).
- **ChatGPT Voice Mode Aesthetic:**
  - **Light Mode (`drawLightSkyCloudsOrb`):** Sky blue and drifting cloud swells with ice-blue depth and edge specular rim.
  - **Dark Mode (`drawDarkSapphireWavesOrb`):** Deep obsidian/sapphire glass sphere with glowing cyan internal aura, silk energy ribbons, and specular crescent highlight.
- **Ergonomic Call Dock with Far-Right End Call:** Controls organized as `[Mute]` `[Speakerphone]` `[Pause]` `[End Call]`, placing the prominent circular red termination button on the far right for safe, intuitive operation.
- **Barge-in by Touch:** Tap the living Orb or speak to interrupt Gemma 4 at any moment.

#### 4. Verification & Release Artifacts
- **Automated Test Suite:** **272/272 unit tests passing (100% green)** including `SentenceStreamingBufferTest` and `VoiceCallLifecycleTest`.
- **R8 Minified Signed Production Release APK:**
  - File: `android/app/build/outputs/apk/release/app-release.apk`
  - Size: `108,090,797 bytes` (~103.08 MB)
  - SHA-256: `68701B688595C44F999A650429D28BAC90EBDF59C044C47BE800B664EA8296A6`
  - Target: Android 8.0+ (API 26–35) / ARM64, Unisoc T616 / Snapdragon CPU local execution.
  - Hardware Verified: Physically tested on LAVA LXX503 (Android 14) in both connected and airplane modes.

---

## Version 1.0.0 — Phase 3 Final Stable Release

**Release Date:** November 2026

CRUX v1.0.0 marks the completion of Phase 3, transforming CRUX from an offline AI application into a complete, unified personal intelligence platform. It provides everyday understanding, grounded multi-source research, structured problem solving, continuous task workflows, and high-precision deterministic tools—all operating 100% locally on Android devices without internet connectivity, cloud inference, or private data exposure:

---

### Highlights & Key Features

#### 1. Unified Personal Knowledge Base (Gate 1 & Gate 2)
- **Knowledge Center:** A single, cohesive command center managing personal documents, custom notes, saved AI conversations, and installable offline knowledge packs.
- **Knowledge Collections:** Flexible, user-curated groupings of heterogeneous knowledge sources with customizable labels and palette colors.
- **Unified Knowledge Search:** Instant local search across source titles, extracted PDF text, OCR scans, notes, and pack content with query highlighting and source filtering.

#### 2. Cross-Source Multi-Document Reasoning (Gate 3)
- **Multi-Document Evidence Synthesis:** Pose complex queries across multiple local documents simultaneously using the on-device Gemma 4 E2B IT model.
- **Grounded Verification & Strict Citations:** Evidence references are matched to retrieved passages. The app flags missing or unknown references. Review the displayed passages to assess whether a claim is supported.
- **Evidence Explorer:** Interactive bottom sheet allowing users to inspect exact passages, page numbers, and relevance rankings backing every generated answer.

#### 3. Context-Aware Assistant & Workspace Continuity (Gate 4)
- **Shared Context Handoffs (`SharedContextManager`):** Seamless, user-controlled transitions between specialized workspaces (Document Q&A → Writer, Image Analysis → Problem Solver, Knowledge Center → Chat).
- **Persistent Task Sessions:** Full lifecycle management (create, rename, resume, delete) with Room SQLite v6 persistence across process recreations.

#### 4. Practical Deterministic Offline Intelligence (Gate 5)
- **High-Precision Expression Evaluator (`DeterministicMathEngine`):** Zero-LLM mathematical computation supporting operator precedence, scientific functions, trigonometry, and error handling.
- **Multi-Category Unit Converter (`UnitConverter`):** Instant bidirectional conversions across Length, Mass, Temperature, Area, Volume, Speed, Time, and Digital Storage.
- **Date & Calendar Calculator (`DateTimeCalculator`):** Accurate day differences, business-day intervals, duration arithmetic, and deadline resolutions.
- **Structured Data Inspector (`StructuredDataInspector`):** Bounded-memory CSV parsing with automated numeric column detection and statistical analysis.

#### 5. Personal Task & Workflow Automation (Gate 6)
- **Action-Oriented Goal Breakdown:** Decomposes natural-language requests into structured, prioritized action plans.
- **Workflow Templates:** One-tap templates for Exam Preparation, Technology Learning, Troubleshooting, and Research Reviews.
- **Room SQLite v7 Persistence (`TaskItemEntity`):** Interactive checklist execution with subtask progress tracking and state preservation.

#### 6. Advanced Retrieval Optimization & Local Memory (Gate 7)
- **Domain Query Expansion:** Rule-based technical and academic acronym expansion with zero external embeddings.
- **Heading-Aware Relevance & Fair-Share Interleaving:** Context budgeting (~1,200 tokens) with balanced multi-source passage representation.
- **Structured Local Memory:** Explicit taxonomy (`PREFERENCES`, `LEARNING_GOALS`, `DOMAIN_CONTEXT`) providing transparent inspection, editing, and deletion.

#### 7. Integrated Productivity Workflows (Gate 8)
- Complete end-to-end integration across Research, Learning, Writing, Troubleshooting, and Knowledge workflows with one-tap action transfers.

#### 8. Advanced Multimodal Vision Analysis Pipeline
- **Specialized Vision Analysis Modes:** 4 dedicated inference pipelines (`General Observation`, `Text & OCR Scan`, `Diagram & Architecture`, and `Diagnostic & Inspection`) adapting reasoning to the visual subject matter.
- **Orientation & EXIF Auto-Correction:** Uses `ExifInterface` and `Matrix.postRotate` to eliminate rotated camera captures before LiteRT-LM processing.
- **Dynamic Question Chips:** Mode-adaptive suggestion chips helping users quickly probe specific visual details (e.g., text transcription, block extraction, failure point analysis).
- **Cross-Workspace Continuity:** Direct 1-tap export from vision findings into Document Studio (`Create & Write`) or Troubleshooter (`Problem Solver`).

#### 9. Verification & Release Artifacts (Gate 12)
- **Automated Test Suite:** **266/266 unit tests passing (100% green)** across all components.
- **R8 Minified Signed Production Release APK:**
  - File: `android/app/build/outputs/apk/release/app-release.apk`
  - Size: 108,058,029 bytes (~103.05 MB)
  - SHA-256: `22F6655513686F7629570B634D31B86850E68B359D21B2F777D60B9A0EEAC151`
  - Target: Android 8.0+ (API 26–35) / ARM64, Unisoc T616 / Snapdragon CPU local execution.
  - Physical Device Verification: Verified on LAVA LXX503 (Android 14) in both connected and airplane modes.
- **Debug APK:**
  - File: `android/app/build/outputs/apk/debug/app-debug.apk`
  - Size: 125,769,432 bytes (~119.94 MB)
  - SHA-256: `8BF1E67E2E1DA8D227A205F48B7FD63288D5E372585800AD26FBA1D4F8B48282`

---

## Version 0.9.0 — Phase 3 Release Candidate (RC)

**Release Date:** November 2026

CRUX v0.9.0 represents the feature-complete Release Candidate for Phase 3. It freezes all major feature developments, completes system-wide navigation and accessibility audits, hardens on-device security and data privacy boundaries, and verifies seamless end-to-end workflows on physical hardware:

---

### Highlights & Key Features

#### 1. Navigation, Accessibility & UI Consistency (Gate 9)
- **Unified Navigation Hierarchy:** Structured navigation across all 15 application screens (Home, Ask AI Chat, Image Analysis, Document Q&A, Document Detail, Problem Solver, Learn & Explain, AI Tools, Calculator & Units, Workflows & Checklists, Create & Write, Knowledge Center, Cross-Source Q&A, Settings, About).
- **Reliable Back-Stack Navigation:** Clean back navigation and state retention across every detail screen and bottom sheet.
- **Accessibility & Contrast Compliance:** Complies with WCAG AAA contrast guidelines (>12:1 for body text `#0F172A` on `#F8FAFC`). Minimum 48dp touch targets on all interactive components.

#### 2. Performance, Security, Privacy & Reliability (Gate 10)
- **100% Local On-Device AI:** Gemma 4 E2B IT (`gemma-4-E2B-it.litertlm`) executes exclusively on-device via LiteRT-LM CPU. Zero cloud inference, zero external APIs, zero mock responses.
- **Privacy First by Design:** No telemetry, no prompt logging, no automatic cloud uploads, no background microphone listeners.
- **Non-Destructive Room SQLite Migrations:** Room v8 maintains 100% backward compatibility for all user conversations, documents, collections, task checklists, and cross-workspace handoffs.

#### 3. Verification & Release Artifacts (Gate 11)
- **Automated Test Suite:** **263/263 unit tests passing (100% green)** across all data layer, business logic, math engine, retrieval optimizer, task automation, and migration components.
- **R8 Minified Release Candidate APK:**
  - File: `android/app/build/outputs/apk/release/app-release.apk`
  - Size: 108,058,029 bytes (~103.05 MB)
  - SHA-256: `6CCDA1734ED933C6F4E0363684078B272BDEDECCCAC158F26851E70FC6BB3B18`
  - Target: Android 14+ / ARM64, Unisoc T616 / Snapdragon CPU local execution.
  - Physical Device: Verified and tested on LAVA LXX503 (Android 14) in both connected and airplane modes.

---

## Version 0.6.0 — Phase 3 Advanced Personalization, Intelligence Quality & Integrated Productivity Workflows

**Release Date:** November 2026

CRUX v0.6.0 completes the integration of on-device personal memory, advanced retrieval optimization, and end-to-end productivity workflows. Users now experience seamless synergy across learning, diagnostic troubleshooting, research synthesis, and task management, backed by strict offline privacy and zero cloud dependence:

---

### Highlights & Key Features

#### 1. Structured Local Memory & Transparency (`LocalMemoryManager`)
- **Explicit Memory Taxonomy:** Categorizes user-retained preferences across three discrete boundaries:
  - **User Preferences:** Communication style, brevity, tone, and formatting.
  - **Learning Goals:** Active subjects, exam targets, and skill progression.
  - **Domain Context:** Technical specializations, professional focus, and project domains.
- **Full User Sovereignty:** Inspect, edit, filter by category, and delete local memories at any time with immediate effect on derived prompts.
- **Safe Context Injection:** Bounded to prevent CPU prompt bloat while ensuring personalized conversational responses.

#### 2. Advanced Retrieval Optimization (`RetrievalOptimizer`)
- **Offline Query Expansion:** Built-in domain dictionary expands technical, academic, and practical acronyms ("ai", "db", "carb", "ml", "calc") without external embedding models.
- **Heading-Aware Relevance Scoring:** Boosts evidence passages matching section headings (`#`, `##`, `###`) for sharper semantic alignment.
- **Fair-Share Multi-Source Interleaving:** Round-robin interleaving ensures balanced multi-document representation within the ~1,200 token budget, preventing single dense documents from starving the context window.
- **Drafts Ingestion in Unified Search:** Writing drafts and personal notes are now searchable alongside documents and packs in `UnifiedSearchEngine`.

#### 3. Integrated Productivity Workflows (Gate 8)
- **Learning → Task Automation:** One-tap action from any lesson ("Add to Study Tasks") converts structured concepts into an actionable review checklist.
- **Troubleshooting → Maintenance Tasks:** One-tap action from diagnostic resolutions ("Add to Maintenance Tasks") creates actionable repair checklists with safety notices attached.
- **Research → Writer:** Unified citation retention allows cross-source query findings to flow straight into drafting canvas.

#### 4. Extended Personalization Controls
- **Preferred Measurement Units:** Direct toggle between Metric (km, kg, °C) and Imperial (miles, lbs, °F) in Settings with automatic prompt directive injection.
- **Preferred Formatting Style:** Options for Standard, Bullet Points, and Markdown with Headings.
- **Bounded Context Safety (`PromptBuilder.boundContext`):** Automatically limits excessive context payloads to protect mobile CPUs from thermal throttling.

#### 5. Verification & Release Artifacts
- **Automated Test Suite:** **186/186 unit tests passing (100% green)** including retrieval optimization, memory lifecycle, personalized prompt directives, and context bounding.
- **Signed Release APK:**
  - File: `android/app/build/outputs/apk/release/app-release.apk`
  - Size: 115,003,298 bytes (~109.67 MB)
  - SHA-256: `8A3E56124D369A66473D4D62008E708F3736C81E017E60C0544CA1CB411B3854`
  - Target: Android 14+ / ARM64, Unisoc T616 / Snapdragon CPU local execution.

---

## Version 0.5.0 — Phase 3 Practical Offline Intelligence & Task Workflows

**Release Date:** November 2026

CRUX v0.5.0 introduces automated personal task planning, structured workflow execution, and deterministic offline date and data calculation tools. Users can now convert natural-language goals into structured, actionable checklists with progress tracking, while accessing high-reliability offline utilities without internet connectivity or cloud inference:

---

### Highlights & Key Features

#### 1. Personal Task & Workflow Automation (`TaskAutomationScreen` & `TaskDao`)
- **Action-Oriented Goal Breakdown:** Converts high-level user goals into structured, editable action checklists.
- **Natural-Language Task Planning (`PromptBuilder.buildTaskPlanningPrompt`):** Directs the local Gemma 4 model to decompose complex tasks into concrete, prioritized subtasks with categories.
- **Structured Plan Validation (`StructuredOutputParser.parseTaskPlan`):** Validates generated plan schemas, guaranteeing valid titles, descriptions, priorities, and subtask arrays.
- **Interactive Checklist Execution:** Real-time completion toggling, progress bars, task expansion, and deletion controls.
- **Workflow Templates:** One-tap templates for Exam Preparation, Technology Learning, Device Maintenance, and Research Projects.
- **Local Persistence (`TaskItemEntity`):** Persistent task storage in Room SQLite with full offline reliability.

#### 2. Deterministic Date, Time & Calendar Calculator (`DateTimeCalculator`)
- **Zero-LLM Accuracy:** Uses Android `java.time` APIs for deterministic date and calendar arithmetic.
- **Calendar & Business Days:** Calculates exact day differences and excludes weekends for accurate work/business day schedules.
- **Duration Arithmetic:** Precision addition and subtraction of days, months, and years.
- **Future Day-of-Week Resolution:** Deterministic calculations for recurring schedules and upcoming milestones.

#### 3. Structured Data & CSV Table Inspector (`StructuredDataInspector`)
- **Bounded-Memory Offline Parsing:** Robust CSV parsing handling nested quotes, commas, and escaped characters.
- **Statistical Column Analysis:** Automatically detects numeric columns and computes min, max, sum, and average metrics.

#### 4. Room Database v7 Non-Destructive Migration (`MIGRATION_6_7`)
- **Automated Tasks Schema:** Adds `task_items` table with indices on `updatedAt`, `status`, and `priority`.
- **100% Non-Destructive:** Retains all existing conversations, documents, collections, and drafts without data loss.

#### 5. Verification & Release Artifacts
- **Automated Test Suite:** **173/173 unit tests passing (100% green)** including date arithmetic, CSV statistics, task schema parsing, and migration DDL.
- **Signed Release APK:**
  - File: `android/app/build/outputs/apk/release/app-release.apk`
  - Size: 115,003,298 bytes (~109.67 MB)
  - SHA-256: `82764A0E664C7B492228C2360B2E0001594A2DDE10F1CA921DA3C2B8EFD4E621`
  - Target: Android 14+ / ARM64, Unisoc T616 / Snapdragon CPU local execution.

---

## Version 0.4.0 — Phase 3 Context-Aware Personal Assistant & Practical Offline Intelligence

**Release Date:** November 2026

CRUX v0.4.0 delivers seamless cross-workspace continuity and deterministic offline utilities, allowing ongoing user tasks to flow naturally between features without manual re-entry, while introducing high-precision offline calculation and unit conversion tools:

---

### Highlights & Key Features

#### 1. Cross-Workspace Shared Context & Task Sessions (`SharedContextManager`)
- **Seamless Task Handoffs:** Move smoothly across specialized workspaces with pre-loaded context:
  - **Document Q&A → Create & Write:** One tap on "Draft Note" transfers active document citations and summaries into the writing canvas with source references attached.
  - **Image Analysis → Problem Solver:** One tap on "Troubleshoot" transfers visual inspection findings and the captured equipment photo directly into guided diagnostics.
  - **Knowledge Center → Ask AI:** Send multi-source search results and passages into conversational chat.
- **Task Sessions Persistence (`TaskSessionEntity`):** Tracks ongoing multi-step user engagements with Room SQLite persistence, surviving process termination.

#### 2. Deterministic Offline Math Engine & Expression Evaluator (`DeterministicMathEngine`)
- **Zero-LLM Fast Arithmetic:** Standard mathematical expression evaluator built using the Shunting-yard algorithm and Reverse Polish Notation (RPN).
- **Rich Operator & Function Support:** Evaluates addition, subtraction, multiplication, division, exponents (`^`), modulo (`%`), unary negative, parentheses, and functions (`sqrt`, `abs`, `round`).
- **Zero Hallucination Guarantee:** Guaranteed mathematical precision without relying on LLM guesses, network calls, or external dependencies.

#### 3. Deterministic Offline Unit Converter (`UnitConverter`)
- **Multi-Category Conversion:** Offline formulas across 5 key categories:
  - **Length:** Meters, Kilometers, Centimeters, Millimeters, Miles, Yards, Feet, Inches.
  - **Mass & Weight:** Kilograms, Grams, Milligrams, Pounds, Ounces.
  - **Temperature:** Celsius, Fahrenheit, Kelvin.
  - **Digital Storage:** Bytes, KB, MB, GB, TB.
  - **Speed:** m/s, km/h, mph, knots.
- **Instant Two-Way Conversion:** Dynamic swap and real-time formatting.

#### 4. Dedicated Offline Calculator & Units Screen (`CalculatorConverterScreen`)
- **Interactive Keypad & Display:** Clean Material 3 split interface featuring an expression calculator with a physical keypad and a unit converter with category tabs and dropdown pickers.
- **Direct Access from AI Tools:** Prominently featured in the Tools gallery and accessible directly via `AppRoutes.CALCULATOR`.

#### 5. Room Database v6 Non-Destructive Migration (`MIGRATION_5_6`)
- **Task Sessions Schema:** Automatically creates `task_sessions` table with indices on `updatedAt` and `status`.
- **100% Data Integrity:** Non-destructive migration preserving all user documents, collections, conversations, and drafts.

#### 6. Verification & Release Artifacts
- **Automated Test Suite:** **141/141 unit tests passing (100% green)** including math precedence, unit conversions, task handoffs, and migration DDL.
- **Signed Release APK:**
  - File: `android/app/build/outputs/apk/release/app-release.apk`
  - Size: 114,921,382 bytes (~109.6 MB)
  - SHA-256: `BE5A5765939EDD8A01F1B708149171EBCCCDCB384DB177284C0E7A8761F47F29`
  - Target: Android 14+ / ARM64, Unisoc T616 / Snapdragon CPU local execution.

---

## Version 0.3.0 — Phase 3 Unified Personal Knowledge

**Release Date:** November 2026

CRUX v0.3.0 transforms the application from independent specialized workspaces into a unified personal knowledge platform. Users can now organize, discover, and reason across their documents, notes, conversations, and installed knowledge packs with cross-source synthesis, strict evidence verification, and interactive inspection.

---

### Highlights & Key Features

#### 1. Unified Knowledge Center (`KnowledgeCenterScreen`)
- **Complete Library Overhaul:** Replaces the legacy tabbed library with a modern high-density Knowledge Hub featuring:
  - **Metrics Overview:** Real-time visibility into total indexed sources, document count, saved notes, chat sessions, and installed packs.
  - **Semantic Collections Shelf:** Organize related items into user-defined collections with custom titles and color accents.
  - **Multi-Source Selection & Batch Actions:** Select any combination of documents, notes, and packs to launch cross-source queries or batch-manage items.
  - **Quick Ingestion Floating Actions:** 1-tap import for PDFs and text documents.

#### 2. Cross-Source Multi-Document Q&A (`CrossSourceQaScreen` & `CrossSourceRetriever`)
- **Reasoning Across Disparate Sources:** Enables synthesis, comparison, and contrast across multiple documents and knowledge packs simultaneously (e.g. comparing repair guidelines in a pack with error codes in a user manual).
- **Fair-Share Context Budgeting:** Bounded to ~1,200 tokens across sources, guaranteeing fast Time to First Token (< 6s) on mobile CPUs without single-source starvation.
- **Source Attribution Tags:** Enforces precise provenance tags formatted as `[Source: <Title> (Page <P>)]` or `[Source: <Title>]` directly in model generation instructions.
- **Conflict Identification:** Directs Gemma to explicitly call out conflicting recommendations between different sources.

#### 3. Post-Generation Citation Verification (`CitationValidator`)
- **Zero-Tolerance Hallucination Check:** Deterministically verifies that all inline citations in model responses strictly correspond to actual retrieved evidence passages and valid page numbers.
- **Hallucination Flagging:** Flags fabricated sources or non-existent page numbers in the UI, preserving user trust.

#### 4. Evidence Explorer (`EvidenceExplorerSheet`)
- **Radical Transparency:** Expandable Material 3 bottom sheet accessible directly from the Cross-Source Q&A screen.
- **Grounding Passages Inspector:** Lists every exact passage, page number, section, and relevance score supplied to Gemma for the active response.

#### 5. High-Speed Unified Local Search (`UnifiedSearchEngine`)
- **Sub-80ms Lexical Retrieval:** Parallel asynchronous search across SQLite FTS4 document chunks, chat history, writing drafts, and installed knowledge packs.
- **Highlighted Excerpts:** Dynamic snippet generation centered around query match terms with contextual boundary clipping.

#### 6. Room Database v5 Non-Destructive Migration (`MIGRATION_4_5`)
- **Schema Evolution:** Introduces `knowledge_collections` and `collection_source_cross_ref` tables with foreign key cascades and composite primary keys.
- **100% Data Preservation:** Fully automated migration preserves all pre-existing user documents, conversations, notes, packs, and learning sessions without data loss.

#### 7. Verification & Release Artifacts
- **Automated Test Suite:** **126/126 unit tests passing (100% green)** including migration DDL, search ranking, prompt formatting, and citation validation suites.
- **Signed Release APK:**
  - File: `android/app/build/outputs/apk/release/app-release.apk`
  - Size: 114,888,610 bytes (~109.5 MB)
  - SHA-256: `67127CB0B59B4660870E3E5C3C4B45148F281F509DB266FEFFC3B9FF42A2E2D3`
  - Target: Android 14+ / ARM64, Unisoc T616 / Snapdragon / Tensor CPU execution.

---

## Version 0.2.1 — Phase 2.1 Offline Intelligence, Reliable OCR & Real Catalog

**Release Date:** November 2026

CRUX Phase 2.1 hardens the offline-first capabilities of the application by introducing bundled on-device OCR, an extensible local speech recognition abstraction, real knowledge-pack catalog synchronization via FastAPI, and streamlined prompt budgeting:

---

### Highlights & Key Features

#### 1. Fully Offline On-Device OCR (`LocalOcrEngine`)
- **Bundled ML Kit Latin Recognition:** Integrates `com.google.mlkit:text-recognition:16.0.1` containing bundled recognition models directly inside the APK. Requires zero network access, zero Google Play Services, and zero cloud calls.
- **Selective Scanned Page Processing:** Digital text pages are extracted instantly via PDFBox. Scanned pages or pages with `< 30` characters are rendered via Android `PdfRenderer` into memory-bounded bitmaps (max 1600px dimension) and processed by `LocalOcrEngine`.
- **Immediate Resource Cleanup:** Native Bitmaps are explicitly recycled immediately after recognition, preventing heap bloat and Out-Of-Memory errors on 4–6 GB devices.
- **Knowledge Engine Integration:** OCR extracted text preserves exact 1-based page numbers and is chunked into SQLite FTS4, enabling full grounded Q&A with clickable citation cards (`Page X >`).

#### 2. Guaranteed Local Speech Recognition Architecture (`SpeechToTextEngine`)
- **Dedicated Engine Abstraction:** Decoupled speech recognition from the generative LLM pipeline (`AiOrchestrator`).
- **Priority Fallback Chain:** Automatically leverages locally installed acoustic models via `LocalModelSpeechToTextEngine` if present, with seamless fallback to `SystemSpeechToTextEngine` configured with `android.speech.extra.PREFER_OFFLINE = true`.
- **Strict Privacy Lifecycle:** Recording begins only on explicit user tap; mic permission requested lazily; immediate release of audio buffers upon cancellation or completion; zero background listening.

#### 3. Real Knowledge-Pack Catalog & Remote Synchronization
- **FastAPI Backend Integration (`backend/app/main.py`):** Fully implemented REST catalog service exposing `GET /health`, `GET /api/v1/packs`, `GET /api/v1/packs/{pack_id}`, and `POST /v1/downloads/{pack_version_id}/url`.
- **Remote Client (`CatalogApiClient.kt`):** User-initiated catalog refresh with HTTP error handling, connection timeout management, and offline detection.
- **Offline Cache Preservation:** Downloaded and cached catalog entries in Room are preserved during network outages; a failed refresh never wipes the local database.
- **Integrity Validation:** Enforces semantic versioning, SHA-256 checksum verification, and provenance checks.

#### 4. Prompt Optimization & Token Budgeting
- **Streamlined System Directives:** Removed redundant prompt instructions across `PromptBuilder.kt`, reducing template overhead and lowering Time to First Token (TTFT).
- **Quality & Contract Invariants:** Maintained strict JSON contracts for troubleshooting and interactive tutoring while ensuring Ask AI remains purely conversational.

#### 5. Verification & Test Evidence
- **Automated Test Suite:** **110/110 unit tests passing (100% green)** across 16 test suites.
- **Release APK:** `app-release.apk` (114.79 MB, SHA-256: `7AB56552E3078B83DEB93FBFDA57F67200D9384377BCEB9318519FA00D37A190`).
- **Physical Device:** Installed and verified in offline mode on Lava LXX503 (Android 14, 6 GB RAM).

---

## Version 0.2.0 — Phase 2 Mode-Based AI Architecture & Deepened Offline Workspaces

**Release Date:** November 2026

CRUX Phase 2 delivers a complete, task-specific offline AI experience across all application modes, powered exclusively by the on-device Gemma 4 E2B IT model and LiteRT-LM runtime:

---

### Highlights & Key Features

#### 1. Mode-Based Architecture & AI Orchestrator
- **Shared Inference Orchestrator (`AiOrchestrator`):** Central coordinator routing requests to `LocalAiEngine` / `LiteRtLmEngine` with zero duplicate engines and zero cloud dependencies.
- **Typed Mode Configurations (`ModeConfiguration`):** Strongly typed registry (`OpenFieldMode`) configuring system prompts, generation parameters, input requirements, and output formats per mode.
- **Prompt Separation (`PromptBuilder`):** Prompt templates decoupled from presentation composables.
- **Structured Output Parsing & Resilient Validation (`StructuredOutputParser`, `OutputValidator`):** Safe JSON extraction from code fences and raw braces with markdown fallback recovery, preventing crashes or infinite loops.

#### 2. Distinct Mode Workspaces
- **Mode A: Ask AI (Normal Chat):** Natural conversational chat with token streaming, clipboard copy, response regeneration, cooperative stop, and conversation history. Does not emit quizzes or forms.
- **Mode B: Analyze Image:** Vision workspace featuring image preview, replace/remove controls, quick-prompt filters (*Screenshot / Error*, *Diagram*, *Hardware*, *Nature*), downsampling memory safety checks, 6 structured sections (*What I see*, *Important details*, *Explanation*, *Possible identification*, *Suggested next steps*, *Uncertainty & limitations*), and interactive follow-up Q&A on the same image.
- **Mode C: Ask Document (Advanced Knowledge Engine):** Grounded document Q&A backed by heading-aware chunking preserving section context, SQLite FTS4 retrieval, multi-document search scope, document comparison, executive summarization, and verifiable source-page citations.
- **Mode D: Solve a Problem (Intelligent Diagnostics):** Multi-step diagnostic state machine with contextual equipment photo attachment, category classification, safety hazard alerts, selectable observation options (A/B/C/D), diagnostic history, alternative root-cause branching, escalation warnings for high-risk hazards, and fix verification.
- **Mode E: Learn & Explain (Interactive Tutoring):** Level selection (*Beginner*, *Intermediate*, *Advanced*), structured lesson breakdown, intuitive analogies, interactive actions (*Explain More Simply*, *Show Another Example*, *Summarize Topic*), interactive multiple-choice quiz with hints, free-response concept evaluation with constructive AI feedback, and lesson persistence.
- **Mode F: Create & Write (Document Studio):** Dedicated document workspace with intent selectors (*Email*, *Report*, *Assignment*, *Summary*, *Message*, *Rewrite*, *Grammar*, *Tone*), tone chips, editable document canvas, live word/character count, quick refinement actions (*Shorter*, *Professional*, *Fix Grammar*), local export to Markdown (`.md`) and Plain text (`.txt`), and Android System Share (`Intent.ACTION_SEND`).
- **Mode G: AI Tools & Mode H: My Library:** Dedicated tools and library navigation preserved and routed to their respective dedicated experiences.

#### 3. Personalization & Local Memory (Gate 7)
- **User-Controlled Preferences:** Custom explanation levels (Beginner, Intermediate, Advanced), response length preferences (Concise, Balanced, Detailed), and writing tones.
- **Transparent Local Memory:** Dedicated memory inspection sheet allowing users to view, edit, or wipe custom background context and preferences with zero telemetry.

#### 4. Room Database Migration (v3 -> v4)
- **Zero Data Loss:** Clean SQLite migration adding `troubleshoot_sessions`, `learning_sessions`, and `writing_drafts` without modifying existing chat sessions, messages, or documents.

#### 5. Physical Hardware Verification & Edge Performance Metrics
- **Test Device:** Lava LXX503 (Android 14, `arm64-v8a`, Unisoc T616 8-core CPU, Mali-G57 GPU, 6 GB RAM, 128 GB Storage).
- **Model Loading:** Cold model initialization completed in **2,121 ms (2.12 s)** directly from flash storage into system memory on CPU.
- **Inference Latency & Throughput:**
  - Standard Chat TTFT: **4,288 ms**; Generation Speed: **4.8 tok/s**.
  - Multimodal Vision Preprocessing: **93 ms**; Vision Generation Speed: **3.8 tok/s**.
- **Memory & Resource Efficiency:**
  - Sustained app runtime heap: **12 MB – 26 MB / 512 MB** maximum allocation.
  - Available system memory throughout all multi-turn sessions: **>1.3 GB free**.
  - Battery & Thermal stability: Only **3% battery consumed** across the entire 6-mode evaluation suite; peak battery temperature remained steady at **40.2°C** with zero thermal throttling or crashes.
- **Zero Cloud & Strict Privacy:** Verified 100% on-device operation with zero cloud telemetry or external network calls.
- **Automated Test Suite:** 68/68 unit tests passing across JVM and Android target runners.

---

## Version 0.1.0-alpha — Phase 1 High-Fidelity Prototype & Local AI Engine

**Release Date:** November 2026

We are excited to deliver the first functional release of **CRUX**, the open-source, offline-first Android companion for questions, document understanding, and problem solving.

---

### Highlights & Key Features

#### 1. Official Google LiteRT-LM & Gemma 4 E2B IT Integration
- **100% On-Device AI:** Runs natural language and multimodal inference locally without requiring internet connectivity or cloud servers.
- **Exclusive Model Baseline:** Powered exclusively by `gemma-4-E2B-it.litertlm` from the official `litert-community/gemma-4-E2B-it-litert-lm` repository (~2.58 GB).
- **Flexible Hardware Acceleration:** Supports GPU (OpenCL/Vulkan) acceleration with automatic fallback to high-performance multi-threaded CPU execution.
- **Streaming Responses:** Real-time token streaming with cooperative user cancellation.

#### 2. Local Document Intelligence & RAG
- **Offline Document Q&A:** Import PDF or text files via Android Storage Access Framework (SAF).
- **Embedded Text Extraction:** Extracts document contents and segments them into semantic chunks with overlapping boundaries.
- **SQLite FTS Search:** Fast local retrieval referencing specific document pages without cloud vector databases.

#### 3. Guided Problem Solving & Concept Learning
- **Step-by-Step Troubleshooting:** Structured diagnostic flows for hardware, device, and everyday issues.
- **Learn & Explain:** Breaks down complex science and technology concepts into intuitive explanations.
- **AI Utility Suite:** Quick action tools for Summarizing, Explaining, Translating, Rewriting, Extracting Key Points, and Writing/Drafting.

#### 4. Complete 12-Screen Jetpack Compose UI
- **Pixel-Accurate Interface:** Built with Jetpack Compose and Material 3 adhering strictly to the design reference:
  - Splash Screen
  - 3-Step Onboarding Flow
  - Home Dashboard & Quick Prompts
  - AI Chat with streaming text bubbles
  - Image Analysis preview and findings
  - Document Q&A with page reference cards
  - Problem Solver diagnostic sequence
  - Learn & Explain concept view
  - AI Tools catalog
  - My Library and Knowledge Packs
- **Clean Light Palette:** Pure white surfaces, soft slate-blue accents, and dark navy typography.

#### 5. Resilient Build Toolchain
- **Upgraded Stack:** Built with Gradle 9.7.1, Android Gradle Plugin 9.3.1, Kotlin 2.4.21, KSP 2.3.14, and Room 2.7.2.
- **Java 25+ Compatible:** Seamlessly compiles with modern Android Studio JBR.
- **Comprehensive Unit Testing:** Integrated test coverage for Document Chunking and Model Catalog constraints.

---

### Known Limitations in Phase 1
- **Scanned PDFs:** Pure image PDFs require an OCR pre-pass, which is slated for a future milestone.
- **Minimum RAM:** Requires a 64-bit ARM device with at least 4 GB RAM. Devices with 3 GB or less RAM cannot sustain 2B-class local LLM weights.
