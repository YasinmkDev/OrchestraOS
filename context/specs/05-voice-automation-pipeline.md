# Unit 5 Spec: C5 VoiceAutomationPipeline

Status: SPEC ONLY — no code written. Build as two sub-units, one at a time:
5a VoiceInputListener first, then 5b VertexAIRouter, then Unit 6 wires the
Action Bridge. Re-read all 6 context files before each sub-unit.

## Goal
Spoken command → clean transcript → two-tier hybrid model routing →
one validated structured action → C3 polling executor. Basic single-step
actions resolve on-device/offline where the device supports it; complex
intents fall back/escalate to cloud.

## Design (from user brief 2026-11-27, with verified corrections in file 02)
- Files: `VoiceAutomationPipeline.kt` (coordinator),
  `VoiceInputListener.kt` (C5a), `VertexAIRouter.kt` (C5b).
- C5a: `RecognitionListener` + `SpeechRecognizer`. On-device path is
  `createOnDeviceSpeechRecognizer()` (API 31+, availability-checked) —
  NOT plain `createSpeechRecognizer()` (default, may use network).
  `EXTRA_PREFER_OFFLINE=true` always, treated as best-effort.
- C5b: Firebase AI Logic hybrid inference — `firebase-ai` +
  `firebase-ai-ondevice`, cloud model name + `OnDeviceConfig(PREFER_ON_DEVICE)`.
  The brief's `firebase-vertexai` / `FirebaseVertexAI...generativeModel(
  "gemini-nano")` does not exist in that form; do not code it as written.
  Tier 2 backend: Vertex AI Gemini API via Firebase AI Logic, App Check on.
- Model JSON (exact, 5 fields — leadership-refined 2026-11-27, supersedes
  the 3-field schema): {"thought": string,
  "action": "CLICK|INPUT|SCROLL", "target_node_id": string|null,
  "direction": "FORWARD|BACKWARD"|null, "text_data": string|null} —
  requested via JSON response config, validated locally against the
  matrix in file 02, rejected wholesale if invalid.
  Matrix: CLICK = target REQUIRED, direction+text_data null ·
  INPUT = target+text_data REQUIRED, direction null ·
  SCROLL = direction REQUIRED, target optional (null = full screen),
  text_data null.

## Implementation areas (when build is approved)
1. Pipeline coordinator: owns listening state (StateFlow), transcript
   events (SharedFlow), tier state; lifecycle-bound scope.
2. C5a listener: permission gate, availability check, start/stop/destroy,
   partial → UI only, final → router.
3. C5b router: prompt = intent + masked Markdown ONLY (DataPurifier output);
   tier decision (PREFER_ON_DEVICE + explicit escalation for multi-step);
   JSON parse/validate; inferenceSource logging.
4. Action Bridge mapping (one place, `ModelAction.toActionSchema()`):
   CLICK→CLICK, INPUT→INPUT_TEXT (textData = text_data),
   SCROLL+FORWARD→SCROLL_FORWARD, SCROLL+BACKWARD→SCROLL_BACKWARD,
   target_node_id → ActionSchema.targetId → C3.
5. Parser layer (built 2026-11-27, ahead of 5a/5b per user order):
   `router/ModelAction.kt` — 5-field data class, strict validator,
   mapping; `router/ModelActionParser.kt` — serialize/deserialize with
   exact snake_case names, unknown fields rejected.

## Dependencies (aligned 2026-11-27)
- Firebase BoM 35.2.0+ (platform) — brings firebase-ai at the BoM version
- com.google.firebase:firebase-ai
- com.google.firebase:firebase-ai-ondevice (experimental/beta — Tier 1 only)
- com.google.firebase:firebase-appcheck + appcheck-playintegrity
  (release) + appcheck-debug (debug builds)
- org.jetbrains.kotlinx:kotlinx-coroutines-android +
  kotlinx-coroutines-play-services (required for Task.await() in App
  Check token fetch)
- User-owned: a Firebase project with AI Logic enabled + google-services.json
  (assumed configured, file 06; the Gradle build cannot sync without it).

## DECISIONS
1. **SCROLL direction:** RESOLVED 2026-11-27 by leadership schema —
   `direction` field added (FORWARD|BACKWARD|null), REQUIRED for SCROLL.
2. **INPUT text:** RESOLVED 2026-11-27 — `text_data` field added,
   REQUIRED for INPUT (exact text to inject).
3. **Cloud model name:** RESOLVED 2026-11-27 — leadership approved the
   realignment: `gemini-3.5-flash` on `GenerativeBackend.agentPlatform()`
   via `firebase-ai`, BoM >= 35.2.0. (The earlier gemini-2.5-flash /
   firebase-vertexai declaration was retired: shut down 2026-10-20 on
   this backend + deprecated SDK. Full detail in file 02, C5b section.)
   `VertexAIRouter.kt` BUILT 2026-11-27 from the user's secure template
   with 3 documented fixes (see tracker log): project package instead of
   the template's hackathon package, the template's mangled prompt
   interpolation fixed, and the return changed from raw String to a
   validated `ModelAction` (file 02 forbids free-form text reaching the
   executor). App Check fail-closed flow kept exactly as templated.
4. **Firebase project:** User instructed 2026-11-27: from the next block,
   ASSUME the Firebase project is configured — Vertex AI enabled, App
   Check tied to Play Integrity (release) / Debug provider (debug).
   Recorded as a user-stated assumption, NOT independently verified by
   Muse. All cloud/network calls in C5b must be wrapped in that App
   Check secure context; if App Check token fetch fails at runtime,
   Tier 2 fails closed (file 03).

## Verify when done (per sub-unit)
- [ ] Compiles, zero TODO stubs, standards in file 03 followed
- [ ] 5a: on a real device, on-device availability result matches UI claim
- [ ] 5a: final transcript only reaches router; partials trigger nothing
- [ ] 5b: airplane-mode single-step command resolves ON_DEVICE (Nano device)
- [ ] 5b: same command on non-Nano device completes via IN_CLOUD, logged
- [ ] 5b: malformed model JSON executes nothing and is logged
- [ ] Bridge: resolved target_node_id fires through C3's 150ms/3000ms guard
- [ ] File 06 updated after each sub-unit
