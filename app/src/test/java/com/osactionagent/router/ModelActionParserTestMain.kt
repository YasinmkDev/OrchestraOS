package com.osactionagent.router

/**
 * Plain-JVM verification harness for the 5-field action schema.
 * Run with kotlinc + java (see context/06_PROGRESS_TRACKER.md, 2026-11-27
 * entry). Exits non-zero on the first failed check.
 */
private var checks = 0

private fun expect(name: String, condition: Boolean) {
    checks++
    if (!condition) throw AssertionError("FAILED: $name")
    println("ok $checks - $name")
}

fun main() {
    val known = setOf("com.example:id/login_btn", "com.example:id/email_input", "com.example:id/feed_list")

    // ---- Valid outputs -------------------------------------------------
    val click = ModelActionParser.parse(
        """{"thought":"Login button is visible","action":"CLICK","target_node_id":"com.example:id/login_btn","direction":null,"text_data":null}""",
        known
    )
    expect("valid CLICK parses", click.isSuccess)
    expect("CLICK maps to CLICK with target", click.getOrThrow().toActionSchema().let {
        it.executionType == "CLICK" && it.targetId == "com.example:id/login_btn" && it.textData == null
    })

    val input = ModelActionParser.parse(
        """{"thought":"Type the email","action":"INPUT","target_node_id":"com.example:id/email_input","direction":null,"text_data":"user@example.com"}""",
        known
    )
    expect("valid INPUT parses", input.isSuccess)
    expect("INPUT maps to INPUT_TEXT with text", input.getOrThrow().toActionSchema().let {
        it.executionType == "INPUT_TEXT" && it.textData == "user@example.com"
    })

    val scrollScreen = ModelActionParser.parse(
        """{"thought":"More content below","action":"SCROLL","target_node_id":null,"direction":"FORWARD","text_data":null}""",
        known
    )
    expect("valid full-screen SCROLL parses", scrollScreen.isSuccess)
    expect("SCROLL FORWARD maps to SCROLL_FORWARD, null target", scrollScreen.getOrThrow().toActionSchema().let {
        it.executionType == "SCROLL_FORWARD" && it.targetId == null
    })

    val scrollBack = ModelActionParser.parse(
        """{"thought":"Go back up the feed","action":"SCROLL","target_node_id":"com.example:id/feed_list","direction":"BACKWARD","text_data":null}""",
        known
    )
    expect("SCROLL BACKWARD on container maps to SCROLL_BACKWARD", scrollBack.getOrThrow().toActionSchema().let {
        it.executionType == "SCROLL_BACKWARD" && it.targetId == "com.example:id/feed_list"
    })

    // ---- Validation matrix violations ----------------------------------
    expect("CLICK with direction rejected", ModelActionParser.parse(
        """{"thought":"x","action":"CLICK","target_node_id":"com.example:id/login_btn","direction":"FORWARD","text_data":null}""", known).isFailure)
    expect("CLICK with text_data rejected", ModelActionParser.parse(
        """{"thought":"x","action":"CLICK","target_node_id":"com.example:id/login_btn","direction":null,"text_data":"hi"}""", known).isFailure)
    expect("CLICK without target rejected", ModelActionParser.parse(
        """{"thought":"x","action":"CLICK","target_node_id":null,"direction":null,"text_data":null}""", known).isFailure)
    expect("INPUT without text_data rejected", ModelActionParser.parse(
        """{"thought":"x","action":"INPUT","target_node_id":"com.example:id/email_input","direction":null,"text_data":null}""", known).isFailure)
    expect("INPUT with direction rejected", ModelActionParser.parse(
        """{"thought":"x","action":"INPUT","target_node_id":"com.example:id/email_input","direction":"BACKWARD","text_data":"a"}""", known).isFailure)
    expect("SCROLL without direction rejected", ModelActionParser.parse(
        """{"thought":"x","action":"SCROLL","target_node_id":null,"direction":null,"text_data":null}""", known).isFailure)
    expect("SCROLL with text_data rejected", ModelActionParser.parse(
        """{"thought":"x","action":"SCROLL","target_node_id":null,"direction":"FORWARD","text_data":"a"}""", known).isFailure)

    // ---- Structural strictness ------------------------------------------
    expect("unknown action rejected", ModelActionParser.parse(
        """{"thought":"x","action":"TAP","target_node_id":null,"direction":null,"text_data":null}""", known).isFailure)
    expect("unknown direction rejected", ModelActionParser.parse(
        """{"thought":"x","action":"SCROLL","target_node_id":null,"direction":"UP","text_data":null}""", known).isFailure)
    expect("unknown field rejected", ModelActionParser.parse(
        """{"thought":"x","action":"CLICK","target_node_id":"com.example:id/login_btn","direction":null,"text_data":null,"confidence":0.9}""", known).isFailure)
    expect("missing field rejected", ModelActionParser.parse(
        """{"thought":"x","action":"CLICK","target_node_id":"com.example:id/login_btn","direction":null}""", known).isFailure)
    expect("null thought rejected", ModelActionParser.parse(
        """{"thought":null,"action":"CLICK","target_node_id":"com.example:id/login_btn","direction":null,"text_data":null}""", known).isFailure)
    expect("numeric value rejected", ModelActionParser.parse(
        """{"thought":"x","action":"CLICK","target_node_id":42,"direction":null,"text_data":null}""", known).isFailure)
    expect("trailing content rejected", ModelActionParser.parse(
        """{"thought":"x","action":"CLICK","target_node_id":"com.example:id/login_btn","direction":null,"text_data":null} extra""", known).isFailure)
    expect("hallucinated node rejected when layout known", ModelActionParser.parse(
        """{"thought":"x","action":"CLICK","target_node_id":"com.example:id/ghost","direction":null,"text_data":null}""", known).isFailure)
    expect("same node accepted when layout not supplied", ModelActionParser.parse(
        """{"thought":"x","action":"CLICK","target_node_id":"com.example:id/ghost","direction":null,"text_data":null}""").isSuccess)

    // ---- Round trip ------------------------------------------------------
    val original = ModelAction(
        thought = "Type \"hello\"\nline 2 — café",
        action = ModelActionType.INPUT,
        targetNodeId = "com.example:id/email_input",
        direction = null,
        textData = "a\tb\\c"
    )
    val json = ModelActionParser.toJson(original)
    expect("serialize emits exact snake_case names",
        json.contains("\"target_node_id\"") && json.contains("\"text_data\"") && json.contains("\"direction\":null"))
    val restored = ModelActionParser.parse(json, known)
    expect("round-trip preserves all fields incl. escapes/unicode", restored.isSuccess && restored.getOrThrow() == original)

    println("ALL $checks CHECKS PASSED")
}
