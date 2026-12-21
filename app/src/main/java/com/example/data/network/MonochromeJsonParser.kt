package com.example.data.network

/**
 * Minimal, strict RFC 8259 JSON parser used by [MonochromeRepository] so JSON
 * decoding behaves identically on Android API 24+ and plain JVM unit tests
 * without extra dependencies or unmocked org.json stubs.
 */
internal class MonochromeJsonParser private constructor(private val src: String) {
    private var pos = 0

    private fun parseValue(): Any? {
        skipWhitespace()
        if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
        return when (val ch = src[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> throw IllegalArgumentException("Unexpected token '$ch' at index $pos")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        expect('{')
        skipWhitespace()
        val map = LinkedHashMap<String, Any?>()
        if (peek() == '}') {
            pos++
            return map
        }
        while (true) {
            skipWhitespace()
            val key = parseString()
            skipWhitespace()
            expect(':')
            val value = parseValue()
            map[key] = value
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        expect('[')
        skipWhitespace()
        val list = ArrayList<Any?>()
        if (peek() == ']') {
            pos++
            return list
        }
        while (true) {
            list.add(parseValue())
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return list
                }
                else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= src.length) throw IllegalArgumentException("Unterminated escape sequence")
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                            val hex = src.substring(pos, pos + 4)
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                    }
                }
                else -> sb.append(ch)
            }
        }
        throw IllegalArgumentException("Unterminated JSON string")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (peek() == '-') pos++
        while (pos < src.length && src[pos].isDigit()) pos++
        var isFloat = false
        if (pos < src.length && src[pos] == '.') {
            isFloat = true
            pos++
            while (pos < src.length && src[pos].isDigit()) pos++
        }
        if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
            while (pos < src.length && src[pos].isDigit()) pos++
        }
        val token = src.substring(start, pos)
        return if (isFloat) {
            token.toDouble()
        } else {
            token.toLongOrNull() ?: token.toDouble()
        }
    }

    private fun parseLiteral(expected: String, result: Any?): Any? {
        if (src.startsWith(expected, pos)) {
            pos += expected.length
            return result
        }
        throw IllegalArgumentException("Expected '$expected' at index $pos")
    }

    private fun skipWhitespace() {
        while (pos < src.length && (src[pos] == ' ' || src[pos] == '\n' || src[pos] == '\r' || src[pos] == '\t')) {
            pos++
        }
    }

    private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'

    private fun expect(ch: Char) {
        if (pos >= src.length || src[pos] != ch) {
            throw IllegalArgumentException("Expected '$ch' at index $pos")
        }
        pos++
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun parseObjectOrNull(raw: String): Map<String, Any?>? {
            if (raw.isBlank()) return null
            return runCatching {
                val parser = MonochromeJsonParser(raw)
                val value = parser.parseValue()
                value as? Map<String, Any?>
            }.getOrNull()
        }
    }
}

@Suppress("UNCHECKED_CAST")
internal fun Map<String, Any?>.obj(key: String): Map<String, Any?>? = this[key] as? Map<String, Any?>

@Suppress("UNCHECKED_CAST")
internal fun Map<String, Any?>.arr(key: String): List<Any?>? = this[key] as? List<Any?>

internal fun Map<String, Any?>.str(key: String): String = when (val v = this[key]) {
    is String -> v
    is Number -> if (v is Double && v % 1.0 == 0.0) v.toLong().toString() else v.toString()
    is Boolean -> v.toString()
    else -> ""
}

internal fun Map<String, Any?>.longVal(key: String): Long = when (val v = this[key]) {
    is Number -> v.toLong()
    is String -> v.toLongOrNull() ?: 0L
    else -> 0L
}

internal fun Map<String, Any?>.intVal(key: String): Int = longVal(key).toInt()

internal fun Map<String, Any?>.boolVal(key: String, default: Boolean = true): Boolean = when (val v = this[key]) {
    is Boolean -> v
    is String -> v.toBooleanStrictOrNull() ?: default
    else -> default
}
