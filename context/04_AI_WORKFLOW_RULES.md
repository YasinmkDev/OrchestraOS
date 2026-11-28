# 04 — AI Workflow Rules (6-Context-File Agentic Development)

Source technique: the six-file context system — context files = agent memory,
specs = agent scope, one unit at a time, verification before trusting,
progress tracker updated after every unit.

## The six files (this folder)
1. `01_PROJECT_OVERVIEW.md`
2. `02_ARCHITECTURE.md`
3. `03_CODE_STANDARDS.md`
4. `04_AI_WORKFLOW_RULES.md` (this file)
5. `05_UI_CONTEXT.md`
6. `06_PROGRESS_TRACKER.md`

## Session rules — mandatory
1. **Re-read all six files** at the start of every session and before
   every unit of work. Do not rely on chat memory when a file disagrees —
   the files are the source of truth; flag the disagreement to the user.
2. **One small unit at a time.** A unit = one component, or one clearly
   bounded part of one component. Never build two components in one unit.
3. **Spec before code.** Each unit gets a spec in `context/specs/`
   (`NN-<name>.md`: Goal / Design / Implementation / Dependencies /
   Verify-when-done checklist) before implementation starts.
4. **No code beyond the current unit's spec.** No opportunistic refactors,
   no extra features, no touching unrelated files.
5. **Verify before trusting.** A unit is done only when its spec checklist
   passes: compiles, no TODO stubs, null/recycle rules followed (file 03),
   audit tags present, and — where a device is needed — the manual test
   result is recorded honestly (built ≠ proven on device).
6. **Update file 06 after every unit** — status, what was verified, what's
   next, blockers. Progress is memory.
7. **Human is architect.** The user owns product, architecture, scope, and
   final decisions. If a user instruction conflicts with files 01–03,
   stop, name the conflict, and ask — do not silently override the files.
8. **Changes to context files** are made explicitly and noted in file 06
   (e.g. "C5 VoiceCommandListener added by user 2026-11-27, files 01/02/05/06
   updated") — never edited silently mid-unit.

## Build order (units)
- Unit 0: Context foundation (these 6 files) — DONE 2026-11-27.
- Unit 1: C4 `DataPurifier` (pure functions, testable without a device).
- Unit 2: C2 `UICompiler`.
- Unit 3: C1 `OSActionAgentService`.
- Unit 4: C3 `ActionRouter`.
- Unit 5: C5 `VoiceAutomationPipeline` (5a `VoiceInputListener`,
  5b `VertexAIRouter` — sub-units built one at a time, 5a before 5b).
- Unit 6: Pipeline wiring (Action Bridge → C3) + Compose config activity.
- Order may be changed only by the user, recorded in file 06.

## Definition of done (project level)
- All units verified, file 06 shows every component complete, and the
  end-to-end spoken-command test in file 01's success criteria passes.
