package com.osactionagent.router

/**
 * Serialize / deserialize for [ModelAction] using the exact snake_case
 * field names of the canonical 5-field schema:
 * thought, action, target_node_id, direction, text_data.
 *
 * Strict by design (context file 03):
 * - All 5 fields must be present on parse (a field's value may be null
 *   only where the schema allows null).
 * - Unknown fields, duplicate fields, wrong value types, unknown enum
 *   values, and trailing content are all rejected.
 * - A parsed action still has to pass [ModelAction.validate]; parse()
 *   returns failure instead of an invalid action.
 *
 * Dependency-free (no org.json / kotlinx requirement) so the contract is
 * identical on Android and in plain JVM tests. The schema is flat —
 * every value is a JSON string or null — so a small strict reader is
 * sufficient and exact.
 */
object ModelActionParser {

    private val FIELD_NAMES = setOf("thought", "action", "target_node_id", "direction", "text_data")

    // ------------------------------------------------------------------
    // Serialize
    // ------------------------------------------------------------------

    fun toJson(modelAction: ModelAction): String {
        val errors = modelAction.validate()
        require(errors.isEmpty()) { "Cannot serialize invalid ModelAction: ${errors.joinToString("; ")}" }
        return buildString {
            append('{')
            append("\"thought\":").append(encodeString(modelAction.thought))
            append(",\"action\":").append(encodeString(modelAction.action.name))
            append(",\"target_node_id\":").append(encodeNullable(modelAction.targetNodeId))
            append(",\"direction\":").append(encodeNullable(modelAction.direction?.name))
            append(",\"text_data\":").append(encodeNullable(modelAction.textData))
            append('}')
        }
    }

    private fun encodeNullable(value: String?): String =
        if (value == null) "null" else encodeString(value)

    private fun encodeString(value: String): String = buildString {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '' -> append("\\f")
                else -> {
                    if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
                }
            }
        }
        append('"')
    }

    // ------------------------------------------------------------------
    // Deserialize
    // ------------------------------------------------------------------

    fun parse(json: String, knownNodeIds: Set<String>? = null): Result<ModelAction> {
        val fields = try {
            FlatJsonReader(json).readObject()
        } catch (e: IllegalArgumentException) {
            return Result.failure(e)
        }

        val unknown = fields.keys - FIELD_NAMES
        if (unknown.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("Unknown field(s): ${unknown.joinToString(", ")}"))
        }
        val missing = FIELD_NAMES - fields.keys
        if (missing.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("Missing field(s): ${missing.joinToString(", ")}"))
        }

        val thought = fields["thought"]
            ?: return Result.failure(IllegalArgumentException("thought must be a string, not null"))
        val actionRaw = fields["action"]
            ?: return Result.failure(IllegalArgumentException("action must be a string, not null"))
        val action = try {
            ModelActionType.valueOf(actionRaw)
        } catch (e: IllegalArgumentException) {
            return Result.failure(IllegalArgumentException("Unknown action: '$actionRaw'"))
        }
        val directionRaw = fields["direction"]
        val direction = if (directionRaw == null) null else try {
            ScrollDirection.valueOf(directionRaw)
        } catch (e: IllegalArgumentException) {
            return Result.failure(IllegalArgumentException("Unknown direction: '$directionRaw'"))
        }

        val modelAction = ModelAction(
            thought = thought,
            action = action,
            targetNodeId = fields["target_node_id"],
            direction = direction,
            textData = fields["text_data"]
        )
        val errors = modelAction.validate(knownNodeIds)
        return if (errors.isEmpty()) {
            Result.success(modelAction)
        } else {
            Result.failure(IllegalArgumentException("Schema validation failed: ${errors.joinToString("; ")}"))
        }
    }

    /**
     * Strict reader for one flat JSON object whose values are strings or
     * null. Rejects numbers, booleans, nested objects/arrays, duplicate
     * keys, unescaped control characters, and trailing content.
     */
    private class FlatJsonReader(private val input: String) {
        private var pos = 0

        fun readObject(): Map<String, String?> {
            val result = LinkedHashMap<String, String?>()
            skipWhitespace()
            expect('{')
            skipWhitespace()
            if (peek() == '}') {
                pos++
                ensureFullyConsumed()
                return result
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                if (result.containsKey(key)) fail("Duplicate field: '$key'")
                skipWhitespace()
                expect(':')
                skipWhitespace()
                result[key] = readValue()
                skipWhitespace()
                when (next()) {
                    ',' -> continue
                    '}' -> break
                    else -> fail("Expected ',' or '}' at position ${pos - 1}")
                }
            }
            ensureFullyConsumed()
            return result
        }

        private fun readValue(): String? {
            if (input.startsWith("null", pos)) {
                pos += 4
                return null
            }
            if (peek() == '"') return readString()
            fail("Only string or null values are allowed in the action schema (position $pos)")
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (pos >= input.length) fail("Unterminated string")
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) fail("Unterminated escape")
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > input.length) fail("Truncated \\u escape")
                                val hex = input.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16) ?: fail("Invalid \\u escape: $hex")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> fail("Invalid escape: \\$esc")
                        }
                    }
                    else -> {
                        if (ch < ' ') fail("Unescaped control character in string")
                        sb.append(ch)
                    }
                }
            }
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos] in " \t\n\r") pos++
        }

        private fun peek(): Char {
            if (pos >= input.length) fail("Unexpected end of input")
            return input[pos]
        }

        private fun next(): Char {
            if (pos >= input.length) fail("Unexpected end of input")
            return input[pos++]
        }

        private fun expect(c: Char) {
            if (next() != c) fail("Expected '$c' at position ${pos - 1}")
        }

        private fun ensureFullyConsumed() {
            skipWhitespace()
            if (pos != input.length) fail("Trailing content after JSON object at position $pos")
        }

        private fun fail(message: String): Nothing =
            throw IllegalArgumentException(message)
    }
}
