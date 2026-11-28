# 02 — Architecture

## Principle: Strict layered separation
Data flows in one direction. A layer never reaches past its neighbour.

```
[INPUT]        VoiceInputListener (C5a) / typed command
                    │  final transcript = root user intent
                    ▼
[CORE ENGINE]  OSActionAgentService (C1) — AccessibilityService
                    │  rootInActiveWindow, window events
                    ▼
[PARSER]       UICompiler (C2) → Markdown layout tree
                    │  passes through ▼ (mandatory, no bypass)
[INTEGRITY]    DataPurifier (C4) — PII mask + timing telemetry
                    │  masked Markdown + intent ONLY
                    ▼
[ROUTER]       VertexAIRouter (C5b) — VoiceAutomationPipeline
                    │  Tier 1: Gemini Nano on-device (hybrid, offline)
                    │  Tier 2: cloud Flash model (App Check) if Tier 1
                    │          unavailable / intent needs orchestration
                    │  validated structured JSON → mapped ActionSchema
                    ▼
[EXECUTOR]     ActionRouter (C3) = ActionExecutor — poll/retry guard
                    │  Action Bridge: target_node_id → C3 polling loop
                    └─→ back to CORE ENGINE for next perception cycle
```

## Layer contracts

### C1 — OSActionAgentService.kt (Core Engine)
- Extends `AccessibilityService`.
- Configured **in code** in `onServiceConnected()` — not XML only:
  `AccessibilityServiceInfo` with `FLAG_REPORT_VIEW_IDS`,
  `FLAG_RETRIEVE_INTERACTIVE_WINDOWS`, `FEEDBACK_GENERIC`.
- Listens for `TYPE_WINDOW_STATE_CHANGED` and
  `TYPE_WINDOW_CONTENT_CHANGED`.
- Owns a custom `CoroutineScope` bound to the service lifecycle
  (`SupervisorJob` + dispatcher, cancelled in `onDestroy`).
- Hands `rootInActiveWindow` to the parser on an isolated processing
  thread/flow; never blocks the accessibility callback thread.
- Log tag: `[PERCEPTION]`.

### C2 — UICompiler.kt (Parser / Compiler)
- Input: `AccessibilityNodeInfo` tree. Output: flat Markdown string.
- Recursive traversal; strips silent layouts, spacers, and non-interactive
  structural ViewGroups.
- Keeps per node: `resourceId`, `text`, `contentDescription`, `className`,
  `boundsInScreen`.
- Rendering rules: inputs → `[Input: id]`, buttons → `[Button: text/id]`,
  scrollables → `[Scrollable: id]`.
- Every node null-checked; child nodes recycled after use (see file 03).

### C4 — DataPurifier.kt (Integrity boundary — sits between C2 and Router)
- Regex masks in the Markdown *before* it leaves the system boundary:
  credit-card patterns, SSN patterns, common API-key structures.
- Timing: `System.nanoTime()` around tree parsing; `Log.e` warning if
  parsing exceeds **16 ms** (1 frame budget).
- Pure, high-throughput string functions — no I/O, no allocations in hot loop
  beyond the masked output.

### Model Interface Router — now C5b `VertexAIRouter` (see C5 below)
- Input: root user intent (from C5a) + **masked** Markdown layout only.
- Output: exactly one validated structured action, mapped to `ActionSchema`.
  No free-form text reaches the executor.
- Log tag: `[REASONING]`, including `inferenceSource` (ON_DEVICE/IN_CLOUD).

### C3 — ActionRouter.kt (Executor)
- Schema (exact):
  `ActionSchema(val executionType: String, val targetId: String?,
  val x: Int?, val y: Int?, val textData: String?)`
- Types: `CLICK`, `INPUT_TEXT`, `SCROLL_FORWARD`, `SCROLL_BACKWARD`.
- **Polling & Retry Guard:** node lookup by `targetId` polls the active
  window every **150 ms**, max **3,000 ms**, before failing — tolerates
  app load time and animations.
- `INPUT_TEXT`: `Bundle` with
  `AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE` —
  no forced soft-keyboard.
- Coordinate fallback uses `x`/`y` only when no node match is possible.
- Log tag: `[ACTION]`.

### C5 — VoiceAutomationPipeline.kt (Hybrid Voice-to-Action — REVISED 2026-11-27)
Pipeline coordinator owning two files. Supersedes `VoiceCommandListener.kt`.

#### C5a — VoiceInputListener.kt
- Implements `RecognitionListener` with a local `SpeechRecognizer`.
- **Verified correction (do not revert):** plain
  `SpeechRecognizer.createSpeechRecognizer(context)` is the *default*
  recognizer and is NOT guaranteed local — it may stream to a server.
  On-device path (API 31+): if `isOnDeviceRecognitionAvailable()` then
  `createOnDeviceSpeechRecognizer()`; on all versions set
  `RecognizerIntent.EXTRA_PREFER_OFFLINE = true` as best-effort only
  (documented as ignorable). If no on-device recognizer exists, log it
  and state it in the UI (file 05) — never claim "on-device" falsely.
- Trigger: persistent floating mic overlay or Compose boundary → listening.
- Emits partials via SharedFlow for UI only; the **final** clean transcript
  only enters the router as root intent — partials never trigger actions.
- Lifecycle: main-thread creation, `destroy()` always called, mic
  permission checked before every start, `onError` mapped/logged.

#### C5b — VertexAIRouter.kt
- **Verified SDK correction (do not revert):** the user's named artifact
  `com.google.firebase:firebase-vertexai` + `FirebaseVertexAI.getInstance()
  .generativeModel("gemini-nano")` is the *old* "Vertex AI in Firebase"
  API. That SDK was renamed/repackaged as **Firebase AI Logic**. Gemini
  Nano is not a cloud model name: on-device inference runs through
  AICore / ML Kit Prompt API, exposed by the hybrid SDK as
  `firebase-ai` + `firebase-ai-ondevice` with a `GenerativeModel` built
  with a **cloud** model name and
  `OnDeviceConfig(mode = InferenceMode.PREFER_ON_DEVICE)`.
  Exact artifact versions and cloud model names MUST be re-verified
  against Firebase's current supported-models list at build time —
  model names retire (1.x/2.x Flash names in the original brief are not
  assumed live).
- Tier 1 (Local): intent + masked Markdown → hybrid model with
  PREFER_ON_DEVICE. Single-step layout actions resolved offline when
  Nano is present/downloaded and the request fits on-device limits.
- Tier 2 (Cloud fallback): automatic fallback when Nano is unavailable,
  AND explicit escalation when the intent needs multi-step / multi-app
  orchestration. Cloud calls go through Firebase AI Logic (Vertex AI
  Gemini API backend) protected by **Firebase App Check**. Complex
  queries push the compiled **masked** Markdown tree directly to this
  cloud model instance (never unmasked — C4 is a hard boundary), and its
  output is enforced against the 5-field schema by `ModelActionParser`.
- **Cloud model — RESOLVED 2026-11-27 (supersedes the conflicted
  gemini-2.5-flash / firebase-vertexai declaration, which is retired and
  must not be used):** leadership approved the Firebase AI Logic
  realignment after Muse's deprecation findings:
  - Dependency: `com.google.firebase:firebase-ai` (NOT firebase-vertexai),
    Firebase BoM **35.2.0 or higher**.
  - Production cloud model: **`gemini-3.5-flash`**.
  - Backend: **`GenerativeBackend.agentPlatform()`**.
  - Init (exact, verified against the official Android Developers
    Agent Platform guide, which uses this same model + backend):
    `Firebase.ai(backend = GenerativeBackend.agentPlatform())
    .generativeModel("gemini-3.5-flash")`
  - **SUPERSEDED 2026-11-28 (user decision):** the user chose the FREE
    Gemini Developer API over the paid Agent Platform (Blaze) backend.
    Live configuration is now: backend
    **`GenerativeBackend.googleAI()`**, model **`gemini-3.8-flash`**
    (current Flash on the Developer API, no shutdown date announced;
    gemini-3.5-flash is silently rerouted to 3.6 there and
    gemini-2.5-flash is existing-projects-only). The agentPlatform
    block above is retained as history only — do not build to it
    unless the user re-approves Blaze. Also verified 2026-11-28:
    Firebase has enforced App Check for AI Logic since 2026-11-02, so
    the fail-closed App Check gate is now a platform requirement, not
    just a design choice; sideloaded test builds pass via a registered
    debug token.
  - Every cloud call is wrapped in App Check verification first
    (Play Integrity release / Debug provider debug) and **fails closed**
    on a missing/blank/failed token — see `VertexAIRouter.kt`.
- Every response's `inferenceSource` is logged at `[REASONING]`.
- **Strict structured output — 5-field schema, EXACT (leadership-refined
  2026-11-27, supersedes the 3-field schema; use this everywhere):**
  ```json
  {
    "thought": "string — step-by-step reasoning / intent",
    "action": "CLICK | INPUT | SCROLL",
    "target_node_id": "string | null — resource ID of target element",
    "direction": "FORWARD | BACKWARD | null",
    "text_data": "string | null — exact text to inject"
  }
  ```
  Response must be requested as JSON (responseMimeType / responseSchema)
  and parsed + validated locally by `ModelActionParser` (see file 03).
- **Validation matrix (strict — any violation rejects the whole output,
  executes nothing, logs at `[REASONING]`):**
  | action | target_node_id | direction | text_data |
  |--------|----------------|-----------|-----------|
  | CLICK  | REQUIRED | must be null | must be null |
  | INPUT  | REQUIRED | must be null | REQUIRED |
  | SCROLL | optional (null = full screen, non-null = that container) | REQUIRED (FORWARD/BACKWARD) | must be null |
  Plus: unknown action/direction, missing/extra-typed fields, or a
  non-null `target_node_id` not present in the current masked Markdown
  → reject.
- **Schema mapping to C3 (Action Bridge — mandatory translation, in
  `ModelAction.toActionSchema()` only):**
  `CLICK` → `CLICK` (targetId = target_node_id);
  `INPUT` → `INPUT_TEXT` (targetId, textData = text_data);
  `SCROLL` + FORWARD → `SCROLL_FORWARD`, + BACKWARD → `SCROLL_BACKWARD`
  (targetId = target_node_id, may be null = full screen).
  `thought` is diagnostic only: never executed, never logged as text
  (log its length only — it can contain user content).
- Action Bridge: validated `target_node_id` → C3 `ActionRouter` polling
  loop (150 ms / 3,000 ms) → `AccessibilityNodeInfo` click / text
  injection via C3's existing contracts. C5 never touches nodes itself.

## Threading & resource rules (apply to every layer)
- Coroutines only; scopes tied to owner lifecycle; no `GlobalScope`.
- Event-driven wake — no busy polling except C3's bounded 150 ms guard.
- Bitmaps recycled; nodes recycled; recognizer destroyed — zero-leak rule.

## Stack
- Language: Kotlin (100%). Min SDK 29, target/compile up to API 35.
- Async: Kotlin Coroutines, `StateFlow` / `SharedFlow`.
- UI: Jetpack Compose (config activity), XML-based service overlay.
