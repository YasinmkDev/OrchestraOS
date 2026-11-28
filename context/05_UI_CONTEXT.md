# 05 — UI Context

## UI philosophy
This is a background agent, not an app experience. UI exists only to:
(a) configure and grant permissions, (b) trigger listening, (c) show state.
Minimal, legible, honest — the user must always be able to tell whether
the agent is idle, listening, perceiving, or acting.

## Surfaces

### 1. Configuration activity (Jetpack Compose)
- Single minimal screen. Contents, in order:
  - Service status: Accessibility Service enabled / not enabled, with a
    button that opens Android Accessibility settings (never fake-enable).
  - Permissions status list: Overlay, Microphone — granted / missing, each
    with its real system request flow.
  - Voice: on-device recognition available / unavailable (result of C5a's
    availability check, shown truthfully).
  - AI routing: Tier 1 on-device available / unavailable (Nano/AICore
    check), Tier 2 cloud configured / not configured (Firebase + App
    Check state, shown truthfully — never fake-configured).
  - Listening trigger settings: floating mic button on/off; hotword
    listening state on/off (only shown as available if C5 supports it on
    this device).
- States required: populated, loading/checking, permission-missing,
  error (with plain-language reason + retry where a retry exists).

### 2. Service overlay (XML-based, drawn by the service)
- **Floating microphone button** (C5 trigger):
  - Persistent, draggable, small — does not cover target-app controls
    more than necessary; snaps to screen edge.
  - Tap → listening state. Long-press → open configuration activity.
- **Listening state indicator:**
  - Button visually changes (colour/pulse) while `SpeechRecognizer` is
    listening; partial transcript may show in a small transient overlay
    caption — final transcript is confirmed visually before/while the
    command runs, so a mis-hearing is visible to the user.
  - Listening auto-ends on final result, error, or timeout — indicator
    must always return to idle; a stuck "listening" UI is a bug.
- **Action feedback:** brief, non-blocking indication when an action is
  dispatched (e.g. overlay flash / status text) using `[ACTION]` events —
  never a modal that blocks the target app.
- **Routing feedback:** after a command resolves, a small transient label
  shows where it was resolved — "On device" or "Cloud" — from the
  response's `inferenceSource`. The user must never be led to believe a
  cloud-routed command stayed on-device.

## Rules
- Overlay never requests focus permanently; target app stays interactive
  except for the moment of the mic button / caption.
- No dark patterns: no fake "enabled" states, no hiding that the agent
  is listening or acting.
- All overlay text is plain language, no internal class/file names shown
  to the user.
- Colours/styling: single accent for listening state, neutral otherwise;
  exact palette is set in the Unit 6 spec — do not invent a brand system
  before that spec is approved.

## Accessibility of our own UI
- Mic button has a content description and a touch target ≥48dp.
- Status is never conveyed by colour alone (icon/text change too).
