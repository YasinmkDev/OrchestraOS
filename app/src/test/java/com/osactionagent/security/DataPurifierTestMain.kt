package com.osactionagent.security

/** JVM verification harness for C4 DataPurifier (run via kotlinc, not JUnit). */
private var checks = 0
private fun expect(name: String, condition: Boolean) {
    checks++
    if (!condition) throw AssertionError("FAILED: $name")
    println("ok $checks - $name")
}

fun main() {
    // Luhn-valid test card (Visa test number) must mask, grouped + plain.
    val grouped = DataPurifier.purify("pay with 4242 4242 4242 4242 now")
    expect("grouped Luhn card masked", grouped.cardCount == 1 && grouped.maskedText.contains("[MASKED_CARD ****4242]"))
    val plain = DataPurifier.purify("card 4242424242424242 end")
    expect("plain Luhn card masked", plain.cardCount == 1 && !plain.maskedText.contains("4242424242424242"))

    // Non-Luhn 16-digit number (order id) must NOT be masked.
    val order = DataPurifier.purify("order 1234567812345678 confirmed")
    expect("non-Luhn number untouched", order.cardCount == 0 && order.maskedText.contains("1234567812345678"))

    val ssn = DataPurifier.purify("ssn 123-45-6789 here")
    expect("SSN masked", ssn.ssnCount == 1 && ssn.maskedText.contains("[MASKED_SSN]"))

    val key = DataPurifier.purify("use sk-abcdefghijklmnopqrstuvwxyz0123456789 please")
    expect("sk- API key masked", key.apiKeyCount >= 1 && !key.maskedText.contains("sk-abcdef"))

    val named = DataPurifier.purify("api_key = hunter2secretvalue")
    expect("named secret masked", named.maskedText.contains("[MASKED_SECRET]") && !named.maskedText.contains("hunter2"))

    val bearer = DataPurifier.purify("Authorization: Bearer abcdefghijklmnopqrstuvwxyz")
    expect("Bearer token masked", bearer.maskedText.contains("[MASKED_TOKEN]"))

    val email = DataPurifier.purify("mail me at user@example.com")
    expect("email masked", email.emailCount == 1 && email.maskedText.contains("[MASKED_EMAIL]"))

    val clean = DataPurifier.purify("[Button: Login/com.example:id/login_btn]")
    expect("clean layout unchanged", clean.totalMasked == 0 && clean.maskedText.contains("login_btn"))

    expect("Luhn unit checks", DataPurifier.passesLuhn("4242424242424242") && !DataPurifier.passesLuhn("4242424242424241"))
    println("ALL $checks CHECKS PASSED")
}
