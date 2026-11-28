package com.osactionagent.router

/**
 * Canonical model-output contract (context file 02, leadership-refined
 * 2026-11-27). This 5-field schema is the ONLY structure the model layer
 * may return and the ONLY structure action routing accepts:
 *
 * {
 *   "thought": "string",
 *   "action": "CLICK | INPUT | SCROLL",
 *   "target_node_id": "string | null",
 *   "direction": "FORWARD | BACKWARD | null",
 *   "text_data": "string | null"
 * }
 *
 * Validation matrix (strict, no lenient mode):
 * - CLICK:  target_node_id REQUIRED; direction and text_data must be null.
 * - INPUT:  target_node_id and text_data REQUIRED; direction must be null.
 * - SCROLL: direction REQUIRED; target_node_id optional
 *           (null = full screen, non-null = that container);
 *           text_data must be null.
 */

enum class ModelActionType { CLICK, INPUT, SCROLL }

enum class ScrollDirection { FORWARD, BACKWARD }

data class ModelAction(
    val thought: String,
    val action: ModelActionType,
    val targetNodeId: String?,
    val direction: ScrollDirection?,
    val textData: String?
) {
    /**
     * Returns the list of validation errors; an empty list means valid.
     * [knownNodeIds], when supplied, is the set of resource IDs present in
     * the current (masked) UI Markdown: a non-null target that is not in
     * the set is rejected, so a hallucinated node can never execute.
     */
    fun validate(knownNodeIds: Set<String>? = null): List<String> {
        val errors = mutableListOf<String>()
        when (action) {
            ModelActionType.CLICK -> {
                if (targetNodeId.isNullOrBlank()) {
                    errors += "CLICK requires a non-blank target_node_id"
                }
                if (direction != null) errors += "CLICK requires direction to be null"
                if (textData != null) errors += "CLICK requires text_data to be null"
            }
            ModelActionType.INPUT -> {
                if (targetNodeId.isNullOrBlank()) {
                    errors += "INPUT requires a non-blank target_node_id"
                }
                if (textData == null) errors += "INPUT requires text_data to be non-null"
                if (direction != null) errors += "INPUT requires direction to be null"
            }
            ModelActionType.SCROLL -> {
                if (direction == null) {
                    errors += "SCROLL requires direction (FORWARD or BACKWARD)"
                }
                if (textData != null) errors += "SCROLL requires text_data to be null"
                // targetNodeId is optional for SCROLL: null = full screen.
                if (targetNodeId != null && targetNodeId.isBlank()) {
                    errors += "SCROLL target_node_id must be null or non-blank"
                }
            }
        }
        if (knownNodeIds != null && targetNodeId != null && targetNodeId !in knownNodeIds) {
            errors += "target_node_id '$targetNodeId' is not present in the current UI layout"
        }
        return errors
    }

    fun isValid(knownNodeIds: Set<String>? = null): Boolean =
        validate(knownNodeIds).isEmpty()

    /**
     * Action Bridge: the single translation point from the model schema to
     * the internal C3 executor contract (file 02). Throws on an invalid
     * action — callers must validate first and execute nothing on failure.
     */
    fun toActionSchema(): ActionSchema {
        val errors = validate()
        require(errors.isEmpty()) { "Invalid ModelAction: ${errors.joinToString("; ")}" }
        return when (action) {
            ModelActionType.CLICK -> ActionSchema(
                executionType = "CLICK",
                targetId = targetNodeId,
                x = null,
                y = null,
                textData = null
            )
            ModelActionType.INPUT -> ActionSchema(
                executionType = "INPUT_TEXT",
                targetId = targetNodeId,
                x = null,
                y = null,
                textData = textData
            )
            ModelActionType.SCROLL -> ActionSchema(
                executionType = when (direction) {
                    ScrollDirection.FORWARD -> "SCROLL_FORWARD"
                    ScrollDirection.BACKWARD -> "SCROLL_BACKWARD"
                    null -> error("SCROLL without direction passed validation")
                },
                targetId = targetNodeId,
                x = null,
                y = null,
                textData = null
            )
        }
    }
}

/**
 * Internal executor contract for C3 ActionRouter (context file 02).
 * Defined once here so the Action Bridge and the executor share one type.
 */
data class ActionSchema(
    val executionType: String,
    val targetId: String?,
    val x: Int?,
    val y: Int?,
    val textData: String?
)
