# 03 — Code Standards

## Language & platform
- 100% modern Kotlin. No Java files in new code.
- Min SDK 29 (Android 10), target latest API 35.
- Public Android APIs only. **Never** raw reflection tricks or hidden-API
  access that compromises modern Android runtime rules.

## Completeness rule
- No placeholders, no pseudocode, no `// TODO` stubs in delivered code.
  Every function fully realised with defensive error handling.
- If a device/API capability is genuinely unavailable, code must check for
  it, log it, and degrade — not stub it silently.

## Null-safety & node lifecycle (hard rules)
- Explicit null check on **every** `AccessibilityNodeInfo` reference.
- Recycle nodes: use modern node lifecycle tracking / `.recycle()` for
  every node obtained during traversal that is not retained, in
  `try/finally` where an exception can interrupt traversal.
- Never retain a node beyond the perception cycle that produced it.
- `rootInActiveWindow` may be null — all callers must handle it.

## Concurrency
- Kotlin Coroutines only. Each component owns a scope bound to its
  lifecycle (service/activity), `SupervisorJob`, cancelled on destroy.
- No `GlobalScope`, no raw threads for component work, no blocking calls
  on the main/accessibility callback thread.
- Cross-layer streams: `StateFlow` for state (current layout, listening
  state), `SharedFlow` for one-shot events (final transcript, actions).
- C3 polling guard is cancellable and bounded: 150 ms interval, 3,000 ms cap.

## Performance & battery
- Perception parse budget: **16 ms**; over-budget is logged via C4 telemetry.
- Event-driven wake only — the service idles between window events.
- Aggressive bitmap recycling wherever bitmaps are used.
- Keep allocations out of hot loops (tree traversal, PII masking).

## Error handling
- No empty catch blocks. Every failure path logs with its layer tag and
  either retries within its guard, degrades, or fails the current command
  safely — it never crashes the service.
- Speech errors (`RecognitionListener.onError`), missing nodes, and
  timed-out polls are expected states, not exceptions to swallow.

## Logging (mandatory audit tags)
- `[PERCEPTION]` — window events, tree capture, parse duration.
- `[REASONING]` — intent received, ActionSchema produced.
- `[ACTION]` — dispatch, poll attempts, success/timeout per action.
- Never log unmasked PII, raw transcripts containing secrets, or unmasked
  screen text at any tag. When in doubt, log the masked form only.

## Privacy
- `DataPurifier` masking is not optional and cannot be bypassed by any
  layer, flag, or debug mode in delivered code.
- Voice audio is not stored or transmitted by C5; only the final text
  intent leaves the voice layer.

## Action schema (canonical contract — all layers)
- The ONLY model-output contract is the 5-field schema in file 02:
  `thought / action / target_node_id / direction / text_data`, enforced
  by `ModelAction` + `ModelActionParser` (router package). Serialisation
  uses the exact snake_case field names above — no renames, no extra
  fields emitted, unknown fields on parse are rejected.
- Validation follows the file 02 matrix exactly. There is no "lenient"
  mode, no defaulting a missing required field, and no coercing
  null ↔ value to make an invalid output pass.

## Model output (C5b — hard rules)
- Model output is untrusted input. Parse as JSON, validate action enum,
  validate `target_node_id` against the current layout, reject on any
  mismatch — a rejected output executes nothing.
- The model-facing JSON schema and the internal `ActionSchema` are
  different contracts; translation happens in one place only (C5b's
  Action Bridge mapping, file 02). No layer parses raw model text except C5b.
- SDK names, artifact versions, and cloud model names must be verified
  against Firebase's current docs at build time and recorded in the unit
  spec — never copied blindly from an old brief (firebase-vertexai →
  firebase-ai rename is the standing example).
- Cloud routing requires App Check initialised; if App Check is not
  configured, Tier 2 fails closed with a logged reason, Tier 1 still works.

## Style
- One component per file, named exactly as specced:
  `OSActionAgentService.kt`, `UICompiler.kt`, `ActionRouter.kt`,
  `DataPurifier.kt`, `VoiceAutomationPipeline.kt`,
  `VoiceInputListener.kt`, `VertexAIRouter.kt`.
  (`VoiceCommandListener.kt` is superseded — do not create it.)
- Data classes for cross-layer contracts (`ActionSchema` is the canonical
  example) — no stringly-typed maps between layers.
