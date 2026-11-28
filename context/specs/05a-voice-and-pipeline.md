# Unit 5a Spec: VoiceInputListener.kt + VoiceAutomationPipeline.kt
Goal: Spoken command -> final transcript -> Tier 2 router -> Action Bridge -> executor.
Implementation: voice/VoiceInputListener.kt (RecognitionListener, on-device recognizer API31+ when available, EXTRA_PREFER_OFFLINE, partials to UI flow only, final transcript only onward, destroy() lifecycle); voice/VoiceAutomationPipeline.kt (coordinator: listening StateFlow, on final transcript reads service's latest MASKED layout, VertexAIRouter -> ModelAction -> toActionSchema -> ActionRouter).
Known gap (honest): Tier 1 hybrid on-device Nano routing is NOT wired in this build — commands route via Tier 2 cloud. Recorded in tracker.
Verify: compiles against android.jar + Firebase stubs; speech behaviour device-only.
