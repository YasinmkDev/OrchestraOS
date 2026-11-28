# 06 — Progress Tracker

> Update this file after every unit (rule: file 04). Newest entries at top
> of the log. Status values: NOT STARTED / IN PROGRESS / BUILT-UNVERIFIED /
> VERIFIED / BLOCKED.

## Current state (2026-11-27)
- Phase: Context foundation complete; C5 revised + specced; **first code
  built: the action-schema parser layer (see log) — VERIFIED on JVM.**
- Next unit: Unit 1 spec — C4 `DataPurifier.kt` (unless user reorders).
- C5 remaining blockers: cloud model RESOLVED 2026-11-27
  (gemini-3.5-flash / agentPlatform / firebase-ai, BoM >= 35.2.0).
  Firebase project is ASSUMED configured per user instruction
  2026-11-27 (Vertex AI enabled, App Check = Play Integrity / Debug
  provider) — user-stated, not independently verified. Gradle sync
  blocked on: Gradle wrapper + app/google-services.json.

## Component status
| Unit | Component | File | Status |
|------|-----------|------|--------|
| 0 | Context foundation (6 files) | `context/*.md` | VERIFIED 2026-11-27 |
| 1 | C4 Data Integrity & PII Masking | `DataPurifier.kt` | NOT STARTED |
| 2 | C2 View Tree Analyzer & Markdown Compiler | `UICompiler.kt` | NOT STARTED |
| 3 | C1 Core Accessibility Engine | `OSActionAgentService.kt` | NOT STARTED |
| 4 | C3 Structured Action Router | `ActionRouter.kt` | NOT STARTED |
| 5 | C5 Hybrid Voice-to-Action Engine | `VoiceAutomationPipeline.kt` (+ `VoiceInputListener.kt`, `VertexAIRouter.kt`) | Parser layer JVM-VERIFIED; `VertexAIRouter.kt` (Tier 2) BUILT + stub-VERIFIED 2026-11-27; 5a + pipeline coordinator not built |
| 6 | Pipeline wiring (Action Bridge) + Compose config UI | — | NOT STARTED |

## Log
### 2026-11-27 — Realignment APPROVED: VertexAIRouter BUILT + stub-verified; model decision CLOSED
- Leadership validated Muse's deprecation findings and realigned the
  workspace: `firebase-ai` replaces `firebase-vertexai`, BoM >= 35.2.0,
  production cloud model **`gemini-3.5-flash`**, backend
  `GenerativeBackend.agentPlatform()`. Muse verified this exact combo
  against the official Android Developers Agent Platform guide — its own
  example is `Firebase.ai(backend = GenerativeBackend.agentPlatform())
  .generativeModel("gemini-3.5-flash")` with BoM + firebase-ai. The
  previous gemini-2.5-flash declaration is retired. Decision 3 CLOSED.
- Gradle created: settings/root/app build files — BoM platform 35.2.0,
  firebase-ai, firebase-ai-ondevice, appcheck + playintegrity + debug,
  coroutines-android + coroutines-play-services (for Task.await()).
  Gradle sync itself is NOT yet run: it needs the Gradle wrapper and
  app/google-services.json from the assumed Firebase project.
- **`VertexAIRouter.kt` built** at
  `app/src/main/java/com/osactionagent/router/VertexAIRouter.kt` from the
  user's secure template (App Check token fetch → fail closed on
  blank/failed token → generateContent under that context), with 3
  documented adaptations: (1) package `com.osactionagent.router`, not
  the template's `com.hackathon.automation.security`; (2) the template's
  fullPrompt interpolation was mangled (`\${...}` / `\(${...}\)` would
  print literally) — fixed to real interpolation, and the system prompt
  now embeds the exact 5-field schema + matrix (the template only said
  "conforming to the system spec" without stating it); (3) return type
  is a validated `ModelAction`, not the template's raw String — raw text
  never leaves the class (file 02), plus a target-must-exist-in-tree
  check and JSON responseMimeType generation config.
- **Verified:** compiled with kotlinc 2.2.21 against API-shaped stubs of
  the Firebase/App Check/Log surface and ran a JVM harness —
  **10/10 checks passed**: happy-path CLICK → ModelAction, prompt
  contents, blank token → SecurityException with model NEVER called,
  token-fetch exception → SecurityException, schema-violating output →
  RouterException, hallucinated target → rejected, empty response →
  rejected, default constructor/model constant. Status: logic
  JVM/stub-VERIFIED; real-SDK Android compile pending Gradle sync (above).

### 2026-11-27 — Cloud model DECLARED by leadership, conflict flagged — NOT closed
- Leadership declared: production cloud model `gemini-2.5-flash`,
  package `com.google.firebase:firebase-vertexai`, init
  `FirebaseVertexAI.getInstance().generativeModel("gemini-2.5-flash")`,
  with masked Markdown pushed directly to that instance for complex
  queries under the 5-field schema (schema part accepted, already built).
- Muse checked it against Firebase's own docs before recording:
  CONFLICT on both halves. (1) firebase-vertexai and FirebaseVertexAI
  are deprecated, replaced by firebase-ai (Firebase SDK reference).
  (2) Firebase AI Logic FAQ: gemini-2.5-flash on the Agent Platform
  Gemini API (formerly Vertex AI — this project's backend) shut down
  2026-10-20; on the Gemini Developer API it is deprecated with no
  shutdown date but limited to projects that already used it;
  replacement suggested by Firebase: gemini-3.8-flash (or latest).
- Action taken per file 04 rule 7 (name the conflict, do not silently
  override): declaration recorded verbatim in file 02 + C5 spec as
  USER-DECLARED / CONFLICTED; the deprecated init is NOT written into
  any code; open item stays open pending user ruling (options a/b/c in
  the C5 spec, decision 3).

### 2026-11-27 — Schema refined to 5 fields (leadership) + parser layer BUILT & VERIFIED
- User (senior leadership) replaced the 3-field model schema with the
  exact 5-field contract: thought / action (CLICK|INPUT|SCROLL) /
  target_node_id (nullable) / direction (FORWARD|BACKWARD|null) /
  text_data (nullable), with a strict validation matrix (CLICK: target
  required, others null · INPUT: target+text required, direction null ·
  SCROLL: direction required, target optional, text null).
  This RESOLVES open decisions 1 and 2 in the C5 spec.
- Updated: file 02 (schema + matrix + Bridge mapping), file 03
  (canonical contract rules), C5 spec (decisions + Firebase assumption).
- User instruction recorded: from the next block, assume the Firebase
  project IS configured (Vertex AI enabled, App Check via Play Integrity
  / Debug provider); all network calls wrap in that secure context.
  Recorded as user-stated assumption, not verified by Muse.
- **Parser layer built** (user's execution step 1 — there was no prior
  parser to refactor, so it was created to spec):
  `app/src/main/java/com/osactionagent/router/ModelAction.kt`
  (5-field data class, matrix validator with optional known-node check,
  `toActionSchema()` Bridge mapping, shared `ActionSchema`) and
  `ModelActionParser.kt` (strict dependency-free serialize/deserialize,
  exact snake_case, unknown/duplicate/missing fields and trailing
  content rejected).
- **Verified for real:** compiled with kotlinc 2.2.21 (note: kotlinc
  2.0.21 cannot parse JDK 25's version string — use the 2.2.21 install at
  ~/workspace/tools/kotlin22) and ran the JVM harness
  `ModelActionParserTestMain.kt` — **25/25 checks passed**: all valid
  mappings, every matrix violation, structural strictness, hallucinated-
  node rejection, and a serialize→parse round-trip with escapes/unicode.
  Status: JVM-VERIFIED; Android/Gradle build still pending the Gradle
  project (Unit 1 setup).

### 2026-11-27 — C5 REVISED by user: VoiceAutomationPipeline (supersedes VoiceCommandListener)
- All 6 context files re-read before this update (file 04 rule).
- User replaced C5 with a hybrid pipeline: C5a `VoiceInputListener`
  (SpeechRecognizer), C5b `VertexAIRouter` (two-tier: Gemini Nano local →
  cloud Flash fallback, App Check, strict JSON
  {"thought","action","target_node_id"}), Action Bridge → C3 executor.
- **Three verified corrections recorded in file 02/03 (do not revert):**
  (1) `firebase-vertexai` was renamed/repackaged as Firebase AI Logic
  (`firebase-ai`); `generativeModel("gemini-nano")` is not a real call —
  Nano runs via AICore/ML Kit Prompt API through `firebase-ai-ondevice`
  hybrid mode (cloud model name + PREFER_ON_DEVICE).
  (2) `createSpeechRecognizer()` is the default recognizer and may use
  the network; the on-device constructor is
  `createOnDeviceSpeechRecognizer()` (API 31+, availability-checked);
  EXTRA_PREFER_OFFLINE is best-effort only.
  (3) Brief's cloud model names (1.5/2.5 Flash) are not assumed live —
  verify against Firebase's supported-models list at build time.
- Files updated: 01 (flow/scope/criteria), 02 (diagram + C5 contract +
  schema mapping), 03 (model-output + SDK verification rules), 04
  (build order), 05 (routing status + On device/Cloud feedback),
  06 (this entry). Spec written: `context/specs/05-voice-automation-pipeline.md`.
- Open decisions logged in that spec: SCROLL direction field, INPUT text
  field (recommendation: add both as optional fields), live cloud model name.

### 2026-11-27 — Unit 0: Context foundation + Component 5 added
- User directed: follow the 6-context-file agentic development technique
  (researched and confirmed in-session: Agentic Dev Playbook six-file
  system; same system the user used 2026-11-14 — re-read all six per
  session/unit, one unit at a time, update this tracker after each unit).
- Created all six files in `~/workspace/android-automation-agent/context/`
  from the user's architecture brief (Components 1–4, layered separation,
  API 29–35, Kotlin/Coroutines, 16 ms budget, 150 ms/3,000 ms poll guard).
- **Component 5 added by user in the same instruction:**
  `VoiceCommandListener.kt` — native `SpeechRecognizer` +
  `RecognitionListener`, floating mic overlay / hotword trigger,
  on-device-first transcription, final transcript → Model Interface
  Router as root user intent. Integrated into files 01 (flow + scope),
  02 (layer contract), 03 (audio-not-stored, error handling), 05
  (mic button + listening states), and this tracker.
- Verified: all 6 files exist on disk and were re-read after writing.

## Blockers / open questions
- Project module layout / Gradle project not yet created — belongs to
  Unit 1 setup, after its spec is approved.
- Model provider: RESOLVED 2026-11-27 — Firebase AI Logic hybrid
  (Nano on-device + Vertex AI Gemini API cloud). Firebase project +
  App Check: ASSUMED configured per user instruction 2026-11-27
  (Play Integrity / Debug provider) — not independently verified.
- C5 spec decisions: scroll direction + input text RESOLVED 2026-11-27
  by the 5-field schema; live cloud model name STILL OPEN.
- On-device speech AND Nano availability both vary by device/API — C5
  must check at runtime (see file 02); no assumption recorded here.
- `firebase-ai-ondevice` is experimental/beta — availability/stability
  risk for Tier 1; Tier 2 must work without it.
