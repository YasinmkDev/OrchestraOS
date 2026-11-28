# Unit 1 Spec: C4 DataPurifier.kt
Goal: Pure-Kotlin PII masking boundary between UICompiler and the model router.
Implementation: security/DataPurifier.kt — mask() for credit cards (Luhn-checked), SSN, API keys/tokens (sk-, ghp_, AKIA, xox*, Bearer, key=value secrets), emails; purify() returns masked text + per-type counts + duration, over-budget flag at 16ms. No Android imports (JVM-testable).
Verify: JVM harness — valid card masked, non-Luhn number untouched, SSN/key/email masked, clean text unchanged, counts correct.
