package dev.buildbuddy.store

/**
 * A tiny JSON tree plus encoder and decoder.
 *
 * The Gradle plugin jar is injected into every build on the machine, so it must not put a
 * JSON library on anyone's build classpath. Our schemas are small and mostly flat, so a
 * hand-rolled codec is the cheaper trade.
 */
sealed class JsonValue {
    data object JsonNull : JsonValue()
    data class JsonBool(val value: Boolean) : JsonValue()
    data class JsonNumber(val value: Double) : JsonValue()
    data class JsonString(val value: String) : JsonValue()
    data class JsonArray(val items: List<JsonValue>) : JsonValue()
    data class JsonObject(val fields: Map<String, JsonValue>) : JsonValue()

    val asObject: JsonObject? get() = this as? JsonObject
    val asArray: JsonArray? get() = this as? JsonArray

    fun string(): String? = (this as? JsonString)?.value
    fun double(): Double? = (this as? JsonNumber)?.value
    fun long(): Long? = (this as? JsonNumber)?.value?.toLong()
    fun int(): Int? = (this as? JsonNumber)?.value?.toInt()
    fun bool(): Boolean? = (this as? JsonBool)?.value

    /** Field access that tolerates anything: missing keys and wrong types give null. */
    operator fun get(key: String): JsonValue? = asObject?.fields?.get(key)?.takeIf { it != JsonNull }

    fun str(key: String, fallback: String? = null): String? = get(key)?.string() ?: fallback
    fun num(key: String, fallback: Long = 0): Long = get(key)?.long() ?: fallback
    fun int(key: String, fallback: Int = 0): Int = get(key)?.int() ?: fallback
    fun bool(key: String, fallback: Boolean): Boolean = get(key)?.bool() ?: fallback
    fun array(key: String): List<JsonValue> = get(key)?.asArray?.items ?: emptyList()
    fun strings(key: String): List<String> = array(key).mapNotNull { it.string() }
    fun obj(key: String): JsonValue? = get(key)?.takeIf { it is JsonObject }
}

/** Thrown only by [JsonParser]; every caller in this project treats it as "skip this line". */
class JsonParseException(message: String) : RuntimeException(message)

/**
 * A strict but forgiving-enough recursive descent parser. Unknown fields are simply kept in
 * the tree, which is how older plugins stay able to read newer files.
 */
object JsonParser {
    fun parse(text: String): JsonValue {
        val p = Cursor(text)
        p.skipWhitespace()
        val value = p.readValue()
        p.skipWhitespace()
        if (!p.atEnd()) throw JsonParseException("trailing content at ${p.pos}")
        return value
    }

    /** Parses, returning null instead of throwing. Used for corrupt-line tolerance. */
    fun parseOrNull(text: String): JsonValue? = try {
        parse(text)
    } catch (_: JsonParseException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    private class Cursor(private val s: String) {
        var pos = 0

        fun atEnd() = pos >= s.length

        fun skipWhitespace() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        fun readValue(): JsonValue {
            if (atEnd()) throw JsonParseException("unexpected end of input")
            return when (val c = s[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> JsonValue.JsonString(readString())
                't' -> readLiteral("true", JsonValue.JsonBool(true))
                'f' -> readLiteral("false", JsonValue.JsonBool(false))
                'n' -> readLiteral("null", JsonValue.JsonNull)
                else -> if (c == '-' || c.isDigit()) readNumber()
                else throw JsonParseException("unexpected '$c' at $pos")
            }
        }

        private fun readLiteral(literal: String, value: JsonValue): JsonValue {
            if (!s.startsWith(literal, pos)) throw JsonParseException("bad literal at $pos")
            pos += literal.length
            return value
        }

        private fun readObject(): JsonValue {
            expect('{')
            val fields = LinkedHashMap<String, JsonValue>()
            skipWhitespace()
            if (peek() == '}') { pos++; return JsonValue.JsonObject(fields) }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                fields[key] = readValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> { pos++; return JsonValue.JsonObject(fields) }
                    else -> throw JsonParseException("expected , or } at $pos")
                }
            }
        }

        private fun readArray(): JsonValue {
            expect('[')
            val items = ArrayList<JsonValue>()
            skipWhitespace()
            if (peek() == ']') { pos++; return JsonValue.JsonArray(items) }
            while (true) {
                skipWhitespace()
                items += readValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> { pos++; return JsonValue.JsonArray(items) }
                    else -> throw JsonParseException("expected , or ] at $pos")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) throw JsonParseException("unterminated string")
                when (val c = s[pos++]) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (atEnd()) throw JsonParseException("unterminated escape")
                        when (val e = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > s.length) throw JsonParseException("short \\u escape")
                                val hex = s.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toIntOrNull(16)?.toChar()
                                    ?: throw JsonParseException("bad \\u escape"))
                            }
                            else -> throw JsonParseException("bad escape \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun readNumber(): JsonValue {
            val start = pos
            if (peek() == '-') pos++
            while (pos < s.length && (s[pos].isDigit() || s[pos] in ".eE+-")) pos++
            val text = s.substring(start, pos)
            val value = text.toDoubleOrNull() ?: throw JsonParseException("bad number '$text'")
            return JsonValue.JsonNumber(value)
        }

        private fun peek(): Char =
            if (atEnd()) throw JsonParseException("unexpected end of input") else s[pos]

        private fun expect(c: Char) {
            if (atEnd() || s[pos] != c) throw JsonParseException("expected '$c' at $pos")
            pos++
        }
    }
}

/**
 * Builds JSON text. Nulls are omitted rather than written, which keeps files small and makes
 * "field absent" and "field null" the same thing for every reader.
 */
class JsonWriter(private val pretty: Boolean = false) {
    private val sb = StringBuilder()
    private var depth = 0

    fun obj(block: ObjectScope.() -> Unit): String {
        writeObject(block)
        return sb.toString()
    }

    private fun writeObject(block: ObjectScope.() -> Unit) {
        sb.append('{')
        depth++
        val scope = ObjectScope()
        scope.block()
        depth--
        if (scope.any) newlineIndent()
        sb.append('}')
    }

    private fun newlineIndent() {
        if (!pretty) return
        sb.append('\n')
        repeat(depth) { sb.append("  ") }
    }

    inner class ObjectScope {
        internal var any = false

        private fun key(name: String) {
            if (any) sb.append(',')
            any = true
            newlineIndent()
            sb.append(quote(name)).append(':')
            if (pretty) sb.append(' ')
        }

        fun put(name: String, value: String?) {
            if (value == null) return
            key(name); sb.append(quote(value))
        }

        fun put(name: String, value: Long?) {
            if (value == null) return
            key(name); sb.append(value.toString())
        }

        fun put(name: String, value: Int?) {
            if (value == null) return
            key(name); sb.append(value.toString())
        }

        fun put(name: String, value: Double?) {
            if (value == null) return
            key(name)
            // Keep it parseable: no NaN or Infinity in the file.
            sb.append(if (value.isFinite()) trimDouble(value) else "0")
        }

        fun put(name: String, value: Boolean?) {
            if (value == null) return
            key(name); sb.append(if (value) "true" else "false")
        }

        fun putStrings(name: String, values: List<String>?) {
            if (values == null) return
            key(name)
            sb.append('[')
            values.forEachIndexed { i, v ->
                if (i > 0) sb.append(',')
                sb.append(quote(v))
            }
            sb.append(']')
        }

        fun putObject(name: String, block: (ObjectScope.() -> Unit)?) {
            if (block == null) return
            key(name)
            writeObject(block)
        }

        /** An array of objects, e.g. the unlocked achievements. */
        fun <T> putObjects(name: String, items: List<T>?, block: ObjectScope.(T) -> Unit) {
            if (items == null) return
            key(name)
            sb.append('[')
            items.forEachIndexed { i, item ->
                if (i > 0) sb.append(',')
                writeObject { block(item) }
            }
            sb.append(']')
        }
    }

    companion object {
        fun quote(text: String): String {
            val sb = StringBuilder(text.length + 2)
            sb.append('"')
            for (c in text) {
                when {
                    c == '"' -> sb.append("\\\"")
                    c == '\\' -> sb.append("\\\\")
                    c == '\n' -> sb.append("\\n")
                    c == '\r' -> sb.append("\\r")
                    c == '\t' -> sb.append("\\t")
                    c == '\b' -> sb.append("\\b")
                    c == '\u000C' -> sb.append("\\f")
                    c < ' ' || c == ' ' || c == ' ' ->
                        sb.append("\\u").append("%04x".format(c.code))
                    else -> sb.append(c)
                }
            }
            sb.append('"')
            return sb.toString()
        }

        /** Writes whole doubles without a trailing `.0`, which keeps logs tidy. */
        fun trimDouble(value: Double): String =
            if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    }
}
