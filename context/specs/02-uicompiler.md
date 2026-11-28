# Unit 2 Spec: C2 UICompiler.kt
Goal: AccessibilityNodeInfo tree -> token-efficient Markdown per file 02.
Implementation: parser/UICompiler.kt — recursive, null-safe, skips invisible + silent structural nodes, [Input:]/[Button:]/[Scrollable:]/[Toggle:] rendering with bounds for interactive nodes, children recycled in finally, root never recycled (caller owns it).
Verify: compiles against android.jar; on-device verification pending (AccessibilityNodeInfo cannot run on JVM).
