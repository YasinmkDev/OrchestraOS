# OrchestraOS

A background-driven Android OS automation agent (Kotlin, API 29+): it perceives
third-party app screens through the Accessibility framework, compiles them into
token-efficient Markdown, masks PII before anything reaches a model, routes
natural-language (voice or typed) commands through Firebase AI Logic with
App Check fail-closed security, and executes validated actions — clicks, text
input, scrolls — through a polling-guarded executor.

## Architecture
- C1 `core/OSActionAgentService.kt` — AccessibilityService engine (config in code)
- C2 `parser/UICompiler.kt` — view tree -> Markdown compiler
- C3 `executor/ActionRouter.kt` — polling executor (150 ms / 3,000 ms guard)
- C4 `security/DataPurifier.kt` — PII masking boundary (Luhn-checked cards, SSN, keys)
- C5 `voice/` — on-device-first speech input + cloud routing pipeline
  (`router/VertexAIRouter.kt`: gemini-3.5-flash on GenerativeBackend.agentPlatform(),
  firebase-ai, BoM 35.2.0; strict 5-field JSON action schema in `router/ModelAction*.kt`)

Development follows the 6-context-file technique — see `context/` (start with
`context/06_PROGRESS_TRACKER.md` for current status).

## Build notes
Requires JDK 17, Android SDK 34 and Gradle 8.14.3 (or run `gradle wrapper` once to generate the wrapper). Drop your Firebase `google-services.json`
into `app/` (the google-services plugin applies only when the file is present).
