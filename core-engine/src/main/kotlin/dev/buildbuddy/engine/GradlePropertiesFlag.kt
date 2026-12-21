package dev.buildbuddy.engine

/**
 * Flips one boolean in a `gradle.properties` text while leaving every other byte alone: the
 * file belongs to the developer, so comments, order and line endings must survive.
 */
object GradlePropertiesFlag {

    /** True when the last line for [key] says `true`, the way Gradle and `toBoolean()` read it. */
    fun isOn(text: String, key: String): Boolean =
        lines(text).mapNotNull { valueOf(it.trimEnd('\r', '\n'), key) }.lastOrNull()
            ?.equals("true", ignoreCase = true) == true

    /** On: one `key=true` line, in place of the first existing one or appended. Off: no line. */
    fun set(text: String, key: String, on: Boolean): String {
        val eol = if (text.contains("\r\n")) "\r\n" else "\n"
        val out = StringBuilder()
        var written = false
        for (line in lines(text)) {
            if (valueOf(line.trimEnd('\r', '\n'), key) == null) {
                out.append(line)
            } else if (on && !written) {
                val ending = line.substring(line.trimEnd('\r', '\n').length).ifEmpty { eol }
                out.append("$key=true").append(ending)
                written = true
            }
        }
        if (on && !written) {
            if (out.isNotEmpty() && !out.endsWith("\n")) out.append(eol)
            out.append("$key=true").append(eol)
        }
        return out.toString()
    }

    /** The lines of [text], each with its own line ending still attached. */
    private fun lines(text: String): List<String> =
        Regex("""[^\n]*\n|[^\n]+$""").findAll(text).map { it.value }.toList()

    /** The value if [line] sets [key], else null. Comments and other keys give null. */
    private fun valueOf(line: String, key: String): String? {
        val trimmed = line.trimStart()
        if (trimmed.startsWith("#") || trimmed.startsWith("!")) return null
        if (!trimmed.startsWith(key)) return null
        val rest = trimmed.substring(key.length)
        val separator = Regex("""^\s*[=:]\s*|^\s+""").find(rest) ?: return if (rest.isEmpty()) "" else null
        return rest.substring(separator.value.length).trim()
    }
}
