# CRUX Generative UI Learning Engine Audit Report

**Project:** CRUX (formerly OpenField)  
**Platform:** Native Android — Kotlin + Jetpack Compose + Material 3  
**AI Runtime:** LiteRT-LM 0.19.1  
**Model:** Gemma 4 E2B IT (On-device local inference)  
**Date:** 2026-11-22  
**Status:** Implemented, Tested, and Verified  

---

## 1. Executive Summary

Previously, CRUX's Learn & Explain screen and Home mode switch presented a mostly static layout. Crucially, a single visual schematic layout—specifically an electric battery cylinder with positive and negative terminals—was being rendered across diverse, unrelated topics (such as mechanical jet engines), merely changing text labels and colors. Furthermore, the Home screen mode switch operated independently from the dedicated learning parser, leading to inconsistent user experiences.

This milestone establishes a **content-aware Generative UI learning engine** governed by the core architectural tenet:
> **"The content determines the interface. The interface must not determine the content."**

Gemma 4 E2B IT determines the optimal pedagogical layout, diagram type, and visual blocks. Native Jetpack Compose components render the resulting structured specification dynamically.

---

## 2. Hardcoded Presentation Elimination Audit

Prior hardcoded and static presentation artifacts were audited and replaced:

1. **Eliminated Generic Cylinder Cap:** Previously, `VisualConceptDiagramBlock` rendered a fixed battery terminal nub (`Box(width(22.dp).height(7.dp))`) on every schematic. This caused jet engines, microprocessors, and network protocols to appear as batteries. Specialized schematics now render domain-specific graphics (`BatteryConceptSchematic`, `EngineConceptSchematic`, `CpuConceptSchematic`, `NetworkConceptSchematic`, `CycleConceptSchematic`, `GeneralSchematicDiagram`).
2. **Eliminated Rigid Block Sequence:** The Learn screen previously enforced a hardcoded column structure: Overview → Diagram → KeyPoints → Flow → Parts → Concept 1 → Concept 2 → Example → Quizzes. The new `DynamicLessonRenderer` renders polymorphic `DynamicLessonSection` instances in the exact sequence planned and emitted by Gemma 4 E2B IT.
3. **Eliminated Disconnected Home Mode Switch:** Previously, selecting "Explain" or "Learn" from the Home mode switch routed to generic plain text streaming. `ChatController` now routes to `PromptBuilder.buildLearningLessonPrompt`, and `ChatMessageBubble`'s `TutorLessonResultCard` parses and renders via `LessonMarkupParser` and `DynamicLessonRenderer`, unifying Home and Learn screen behaviors.
4. **No Fake AI / No Hardcoded Fallback Lessons:** When model inference encounters issues, clear system error states are displayed with retry actions. No hardcoded educational text or canned lessons are passed off as AI output.

---

## 3. Architecture & Specification

### 3.1 Line-Tagged Streaming Specification

Designed specifically for on-device inference with Gemma 4 E2B IT (2.58 GB), line-tagged tokens enable instantaneous token-by-token parsing and progressive rendering:

```
TITLE: How a Jet Engine Works
OVERVIEW: A jet engine produces thrust through suck, squeeze, burn, and blow.
DIAGRAM: Jet Engine Propulsion Architecture
DIAGRAM_TYPE: engine
DIAGRAM_LEFT: Air Intake | Ingestion of atmospheric airflow
DIAGRAM_CENTER: Compressor | blue | Squeezes air to high pressure
DIAGRAM_CENTER: Combustion Chamber | red | Ignites fuel-air mixture
DIAGRAM_RIGHT: Turbine & Nozzle | purple | Expels high-velocity gas providing thrust
KEY: Newton's third law of motion powers forward flight.
STEP: Air Ingestion | Atmospheric air enters the inlet fan at high subsonic speeds
STEP: Compression | Multi-stage axial blades compress incoming air up to 40x
STEP: Combustion | Kerosene fuel is injected and ignited at 2000°C
STEP: Expansion & Thrust | High-pressure gas drives the turbine and exits the nozzle
QUIZ: What stage ignites the fuel-air mixture?
A) Air Intake
B) Compressor
C) Combustion Chamber
D) Exhaust Nozzle
ANSWER: C
WHY: The combustion chamber injects and burns fuel with compressed air.
HINT: It is the hottest section of the engine core.
```

### 3.2 Polymorphic Dynamic Sections (`DynamicLessonSection`)

Defined in `ModeModels.kt` and consumed by `DynamicLessonRenderer`:

| Section Variant | Purpose | Visual Presentation |
|---|---|---|
| `DynamicLessonSection.Overview` | Concise 2-3 sentence introduction | Sub-header introductory lead paragraph |
| `DynamicLessonSection.Diagram` | Concept schematic / vector | Specialized domain schematic or vector |
| `DynamicLessonSection.KeyPoints` | High-yield revision facts | Checklist card with blue checkmark icons |
| `DynamicLessonSection.WorkflowSteps` | Multi-stage process | Numbered timeline with title and detailed description |
| `DynamicLessonSection.Flow` | Simple linear flow | Connected step pill badges with directional arrows |
| `DynamicLessonSection.Parts` | Anatomical / structural components | Grid cards with color accents and role descriptions |
| `DynamicLessonSection.ConceptCard` | Core concept exploration | Card with badge (`Concept N`), title, and markdown |
| `DynamicLessonSection.Timeline` | Chronological / historical events | Timestamp badge, milestone title, and event description |
| `DynamicLessonSection.Equation` | Quantitative laws & formulas | Dark code container with monospace formula and variables |
| `DynamicLessonSection.AlgorithmTrace` | Execution trace | Array cells with active pointer flags (`low`, `mid`, `high`) |
| `DynamicLessonSection.Code` | Code examples | Monospace dark editor with syntax label and copy button |
| `DynamicLessonSection.Compare` | Side-by-side comparison | 2-column comparison table with row headers |
| `DynamicLessonSection.Warning` | Critical caveats / misconceptions | Amber warning container with cautionary advice |
| `DynamicLessonSection.Terms` | Vocabulary & definitions | Glossary card with term badges and definitions |
| `DynamicLessonSection.Quiz` | Interactive knowledge checks | Multi-choice card with immediate answer validation and hints |

---

## 4. Specialized Domain Schematics

| Domain | Schematic Composable | Visual Layout |
|---|---|---|
| **Electrical / Storage** | `BatteryConceptSchematic` | Vertical battery cylinder with top positive terminal (+), bottom negative terminal (-), chemical reaction and electrical output split |
| **Mechanical / Aerospace** | `EngineConceptSchematic` | Horizontal aerodynamic propulsion cross-section: Air Intake (left), Compressor spool (cyan/blue), Combustor flame core (fiery orange-red), Turbine and Exhaust nozzle (purple/thrust expansion vectors) |
| **Computing Hardware** | `CpuConceptSchematic` | Silicon microprocessor die with gold contact pins, Control Unit (Instruction Fetch), Arithmetic Logic Unit (ALU Math), Registers/Cache, and System Interconnect Data Bus |
| **Networking & Protocols** | `NetworkConceptSchematic` | 3-node network topology: Client Device node (left), Router/IP Gateway (center), and Host Server (right) with directional packet stream indicators |
| **Biological / Natural Cycles** | `CycleConceptSchematic` | Cyclical transformation loop: Inputs (Sunlight, H2O, CO2), central catalytic matrix, and synthesized products (Glucose, O2) |
| **General Processes** | `HorizontalPipelineDiagram` | Multi-stage pipeline card flow with directional connectors |

---

## 5. Verification & Test Evidence

### 5.1 Unit Tests (JVM)
- **Suite:** `testDebugUnitTest`
- **Total Tests:** 251 passed, 0 failed.
- **Key Tests Added / Verified:**
  - `jetEngineTopic_derivesEngineDiagramAndNotBattery`: Verifies `diagram.type == "engine"`, ensures intake and nozzle stages are correctly classified, and confirms absence of battery artifacts.
  - `dynamicSections_parsesTimelineEquationTraceAndMisconceptions`: Validates parsing of `TIMELINE`, `EQUATION`, `TRACE` (with pointer map extraction), and `WARNING`.
  - `structuredParser_prefersMarkupAndRoundTripsWithProgress`: Verifies end-to-end JSON serialization and deserialization preserving dynamic section order and learner progress.
  - `learningLessonPrompt_hasCompleteSchemaWithinBudget`: Validates that all prompt tags remain within token-budget limits.

### 5.2 Build Artifact
- **APK Target:** `:app:assembleDebug`
- **Result:** `BUILD SUCCESSFUL` (outputs at `android/app/build/outputs/apk/debug/app-debug.apk`)
- **Runtime:** Tested against Google LiteRT-LM 0.19.1 with on-device Gemma 4 E2B IT model weights (`gemma-4-E2B-it.litertlm`, 2.58 GB).

---

## 6. Physical Device Live Test Results (LAVA LXX503 - Android 14)

### 6.1 Topic 1: "How a jet engine works"
- **Test Date:** 22-Nov-2026
- **Device ID:** `BL1XBV23EB028863`
- **Model Running On-Device:** Google Gemma 4 E2B IT via LiteRT-LM (100% offline, zero cloud calls)
- **Observations:**
  1. **Dynamic Aerodynamic Schematic:** Rendered `EngineConceptSchematic` displaying an aerodynamic propulsion cross-section: Air Intake (Cold Air), Compressor (High Pressure), Combustion Chamber (Fuel Burn), and Turbine/Exhaust Nozzle (Thrust Output). Zero battery or photosynthesis artifacts.
  2. **Workflow Progression:** 4 sequential stages (Intake, Compression, Combustion, Expansion).
  3. **Domain Analogy:** Garden hose nozzle pressure comparison.
  4. **Misconception Warning:** Clarified distinction between a jet turbine and a conventional fan.
  5. **Interactive Knowledge Checks:** 2 multiple-choice questions assessing the Brayton thermodynamic cycle and thrust mechanics.

### 6.2 Topic 2: "How a CPU works"
- **Test Date:** 22-Nov-2026
- **Device ID:** `BL1XBV23EB028863`
- **Model Running On-Device:** Google Gemma 4 E2B IT via LiteRT-LM (100% offline, zero cloud calls)
- **Observations:**
  1. **Dynamic Silicon Microarchitecture Schematic:** Rendered `CpuConceptSchematic` displaying an on-die microprocessor die with Control Unit (Fetch & Decode), Arithmetic Logic Unit (ALU Math/Logic), High-Speed Registers & Cache, and System Data Interconnect Bus.
  2. **Workflow Progression:** 4 execution stages (Fetch, Decode, Execute, Write Back).
  3. **Real Code Block:** Dynamic Python code example (`def add_numbers(a, b): return a + b`) with syntax-highlighted container, language pill, and one-tap copy button.
  4. **Key Terminology:** Clear definitions for Instruction, ALU, and Control Unit.
  5. **Interactive Knowledge Checks:** 2 multiple-choice questions testing ALU role and Control Unit orchestration.

---

## 7. Conclusion

CRUX has eliminated all rigid lesson templates and hardcoded educational placeholders. The on-device Gemma 4 E2B IT model dictates both the pedagogical sequence and the visual presentation schema based on the user's prompt. Content strictly determines the interface.
