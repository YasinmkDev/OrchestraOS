# 01 — Project Overview

## Working title
OS Action Agent — a high-performance, background-driven Android automation agent,
in the class of Apple Intelligence / Ellixa-style assistants.

## One-paragraph overview
The user speaks or types a natural-language command. The agent perceives the
current screen of a third-party app through Android's Accessibility framework,
compiles that screen into a token-efficient Markdown layout, masks all PII
before anything leaves the perception layer, routes the (masked) layout +
intent to a model, receives a strict structured action, and executes it
physically (click, text input, scroll) with a polling/retry guard that
tolerates slow loads and animations. It runs as a persistent background
service with a minimal configuration UI, event-driven wake, and a hard
battery/memory budget.

## Who it is for
- Primary: the owner of the device, issuing commands for their own apps.
- This is a single-user, on-device agent — not a multi-tenant service,
  not a tool for operating other people's devices or accounts.

## Core user flow
1. User enables the Accessibility Service and grants overlay + microphone
   permissions from the configuration activity.
2. User triggers a command — tap the floating microphone overlay button
   (Component 5) or invoke the hotword/listening state.
3. `VoiceInputListener` (C5a) transcribes speech and emits the final
   clean text as the **root user intent** into the pipeline.
4. `OSActionAgentService` captures the active window tree on
   `TYPE_WINDOW_STATE_CHANGED` / `TYPE_WINDOW_CONTENT_CHANGED`.
5. `UICompiler` compiles the tree to clean Markdown; `DataPurifier` masks
   PII and enforces the 16 ms parse budget. **Masked Markdown only ever
   reaches the router — Tier 1 and Tier 2 alike.**
6. `VertexAIRouter` (C5b) evaluates intent + masked Markdown in two tiers:
   Tier 1 on-device (Gemini Nano via hybrid inference, single-step actions,
   offline) → Tier 2 cloud fallback (Flash-class model, App Check
   protected) for multi-step / multi-app orchestration. It returns one
   validated structured JSON action (see file 02 for the schema mapping).
7. Action Bridge hands the resolved `target_node_id` to `ActionRouter`
   (C3, the ActionExecutor), which polls for the target
   (150 ms / 3,000 ms max), then executes
   CLICK / INPUT_TEXT / SCROLL_FORWARD / SCROLL_BACKWARD.
8. Loop returns to perception until the intent is complete or fails safely.

## Goals
- Correct action on the intended element, even on dynamic/slow UIs.
- Low latency: perception parse ≤16 ms target, voice on-device where available.
- Low cost: ultra-clean Markdown — no layout bloat sent to the model.
- Privacy by construction: PII is masked *before* the model layer, always.
- Stability: no crashes from null/recycled nodes, race conditions, or
  third-party apps changing layout mid-action.

## Feature categories (components)
- C1 Core Accessibility Engine — `OSActionAgentService.kt`
- C2 View Tree Analyzer & Markdown Compiler — `UICompiler.kt`
- C3 Structured Action Router — `ActionRouter.kt`
- C4 Data Integrity & PII Masking — `DataPurifier.kt`
- C5 Low-Latency Hybrid Voice-to-Action Engine — `VoiceAutomationPipeline.kt`
  *(added 2026-11-27 as VoiceCommandListener; REVISED by user 2026-11-27
  into a pipeline of two files:)*
  - C5a `VoiceInputListener.kt` — on-device-first SpeechRecognizer input
  - C5b `VertexAIRouter.kt` — two-tier hybrid model router (Nano → cloud)

## In scope (V1)
- API 29–35, 100% Kotlin, Coroutines + StateFlow/SharedFlow.
- The 5 components above, one buildable unit at a time (see file 04).
- Minimal Jetpack Compose configuration activity + service overlay
  (floating mic button / listening state).
- Firebase AI Logic hybrid inference (Tier 1 on-device + Tier 2 cloud),
  protected by Firebase App Check for cloud calls. Requires a Firebase
  project set up by the user — a user-owned prerequisite, see file 06.
- Audit logging: `[PERCEPTION]` `[REASONING]` `[ACTION]`, including which
  tier served each command (`ON_DEVICE` / `IN_CLOUD`).

## Out of scope (V1)
- No raw reflection tricks, no hidden-API bypasses, no root exploits —
  public Android APIs only (Accessibility, SpeechRecognizer, Overlay).
- No bypassing another app's security, paywalls, CAPTCHAs, or anti-automation.
- No storing/transmitting raw unmasked screen text or voice audio off-device.
- No iOS, no backend server, no multi-user accounts.
- No new components beyond C1–C5 without a spec and user approval first.

## Success criteria (verifiable)
- Each component compiles with zero TODO/placeholder stubs.
- Perception → action loop completes a spoken command end-to-end on a
  third-party app in a manual device test, logged at all 3 audit tags.
- PII test strings (card, SSN, API-key patterns) never appear unmasked in
  the Markdown passed to the model layer.
- No node leaks: every traversed `AccessibilityNodeInfo` is recycled /
  lifecycle-tracked; service survives repeated window changes without OOM.
- A basic single-step command resolves on Tier 1 with network off on a
  Nano-capable device; the same command on a non-Nano device falls back
  to Tier 2 and still completes — routing source is logged both times.
- Any model output that is not valid structured JSON matching the schema
  in file 02 is rejected and executes **nothing**.
