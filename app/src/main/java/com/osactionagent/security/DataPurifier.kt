package com.osactionagent.security

/**
 * C4 — Data Integrity & PII Masking (context file 02).
 *
 * The defensive boundary between perception and the model layer: every
 * Markdown layout passes through [purify] before any router sees it.
 * Pure Kotlin (no Android imports) so the masking contract is JVM-testable.
 *
 * Masked categories:
 * - Credit cards: 13–19 digit sequences (plain or space/dash grouped)
 *   that pass the Luhn check — non-Luhn numbers are left alone so order
 *   numbers, IDs and amounts are not destroyed.
 * - US Social Security numbers: ###-##-####.
 * - API keys / tokens: sk-…, ghp_/gho_/…, AKIA… (AWS), xox[baprs]-…
 *   (Slack), Bearer tokens, and `key|secret|token|password = value` pairs.
 * - Email addresses.
 *
 * Timing: [purify] measures itself with System.nanoTime() and flags any
 * run over the 16 ms frame budget (file 02); the caller logs the warning
 * at [PERCEPTION] so this class stays free of Android logging.
 */
object DataPurifier {

    const val FRAME_BUDGET_MS: Double = 16.0

    private val SSN_REGEX = Regex("""\b\d{3}-\d{2}-\d{4}\b""")
    private val EMAIL_REGEX = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
    private val CARD_GROUPED_REGEX = Regex("""\b(?:\d{4}[ -]){3}\d{4}\b""")
    private val CARD_PLAIN_REGEX = Regex("""\b\d{13,19}\b""")
    private val OPENAI_KEY_REGEX = Regex("""\bsk-[A-Za-z0-9_-]{16,}\b""")
    private val GITHUB_TOKEN_REGEX = Regex("""\bgh[pousr]_[A-Za-z0-9]{20,}\b""")
    private val AWS_KEY_REGEX = Regex("""\bAKIA[0-9A-Z]{16}\b""")
    private val SLACK_TOKEN_REGEX = Regex("""\bxox[baprs]-[A-Za-z0-9-]{10,}\b""")
    private val BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]{10,}""")
    private val NAMED_SECRET_REGEX =
        Regex("""(?i)\b(api[_-]?key|secret|token|password|passwd)\b(\s*[:=]\s*)(\S+)""")

    data class PurifyResult(
        val maskedText: String,
        val cardCount: Int,
        val ssnCount: Int,
        val apiKeyCount: Int,
        val emailCount: Int,
        val durationMs: Double,
        val overBudget: Boolean
    ) {
        val totalMasked: Int get() = cardCount + ssnCount + apiKeyCount + emailCount
    }

    fun purify(rawMarkdown: String): PurifyResult {
        val startNs = System.nanoTime()
        var cards = 0
        var ssns = 0
        var keys = 0
        var emails = 0

        var text = rawMarkdown

        // Named secrets first (their values can resemble other patterns).
        text = NAMED_SECRET_REGEX.replace(text) { m ->
            keys++
            "${m.groupValues[1]}${m.groupValues[2]}[MASKED_SECRET]"
        }
        text = BEARER_REGEX.replace(text) { keys++; "Bearer [MASKED_TOKEN]" }
        text = OPENAI_KEY_REGEX.replace(text) { keys++; "[MASKED_API_KEY]" }
        text = GITHUB_TOKEN_REGEX.replace(text) { keys++; "[MASKED_API_KEY]" }
        text = AWS_KEY_REGEX.replace(text) { keys++; "[MASKED_API_KEY]" }
        text = SLACK_TOKEN_REGEX.replace(text) { keys++; "[MASKED_API_KEY]" }

        text = SSN_REGEX.replace(text) { ssns++; "[MASKED_SSN]" }
        text = EMAIL_REGEX.replace(text) { emails++; "[MASKED_EMAIL]" }

        // Cards: grouped format first, then plain digit runs; Luhn-gated.
        text = CARD_GROUPED_REGEX.replace(text) { m ->
            val digits = m.value.filter { it.isDigit() }
            if (passesLuhn(digits)) { cards++; "[MASKED_CARD ****${digits.takeLast(4)}]" } else m.value
        }
        text = CARD_PLAIN_REGEX.replace(text) { m ->
            if (passesLuhn(m.value)) { cards++; "[MASKED_CARD ****${m.value.takeLast(4)}]" } else m.value
        }

        val durationMs = (System.nanoTime() - startNs) / 1_000_000.0
        return PurifyResult(
            maskedText = text,
            cardCount = cards,
            ssnCount = ssns,
            apiKeyCount = keys,
            emailCount = emails,
            durationMs = durationMs,
            overBudget = durationMs > FRAME_BUDGET_MS
        )
    }

    /** Convenience: just the masked string. */
    fun mask(raw: String): String = purify(raw).maskedText

    internal fun passesLuhn(digits: String): Boolean {
        if (digits.length !in 13..19 || digits.any { !it.isDigit() }) return false
        var sum = 0
        var doubleDigit = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (doubleDigit) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            doubleDigit = !doubleDigit
        }
        return sum % 10 == 0
    }
}
