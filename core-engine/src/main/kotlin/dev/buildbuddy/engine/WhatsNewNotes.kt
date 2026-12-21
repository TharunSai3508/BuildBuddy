package dev.buildbuddy.engine

/**
 * Decides what goes into an app's "What's new" dialog.
 *
 * The curated `whatsnew.md` is preferred: commit subjects end up inside a shipped APK and can
 * carry ticket ids or internal names. Commits are the fallback, and only `feat:` and `fix:` ones.
 */
object WhatsNewNotes {

    enum class Source { CURATED, COMMITS, NONE }

    data class Notes(val items: List<String>, val source: Source, val reason: String = "")

    /** Commits beyond this are dropped; a dialog with twenty lines is not read. */
    const val MAX_COMMITS = 8

    /** Longer notes are cut, with an ellipsis, so one runaway line cannot swamp the dialog. */
    const val MAX_LENGTH = 200

    const val NOTES_FILE = "whatsnew.md"

    private val BULLET = Regex("""^(?:[-*+]|\d+[.)])(?:\s+|$)""")
    private val CONVENTIONAL = Regex("""^(feat|fix)(\([^)]*\))?!?:\s*(.*)$""", RegexOption.IGNORE_CASE)

    /**
     * [curated] is the text of `whatsnew.md`, or null when there is none. [commits] are commit
     * subjects newest first, as `git log` prints them, or null when git gave nothing.
     */
    fun collect(curated: String?, commits: List<String>?): Notes {
        val fromFile = curated?.let(::parseCurated).orEmpty()
        if (fromFile.isNotEmpty()) return Notes(fromFile, Source.CURATED)

        val fromCommits = commits?.let(::parseCommits).orEmpty()
        if (fromCommits.isNotEmpty()) return Notes(fromCommits, Source.COMMITS)

        return Notes(
            emptyList(),
            Source.NONE,
            "no $NOTES_FILE with notes in the app module, and no feat: or fix: commits since the last tag",
        )
    }

    private fun parseCurated(text: String): List<String> = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("<!--") }
        .map { it.replaceFirst(BULLET, "").trim() }
        .filter { it.isNotEmpty() }
        .map(::clip)
        .distinct()
        .toList()

    private fun parseCommits(subjects: List<String>): List<String> = subjects.asSequence()
        .mapNotNull { CONVENTIONAL.matchEntire(it.trim())?.groupValues?.get(3)?.trim() }
        .filter { it.isNotEmpty() }
        .map { clip(it.replaceFirstChar { c -> c.uppercaseChar() }) }
        .distinct()
        .take(MAX_COMMITS)
        .toList()

    private fun clip(text: String): String =
        if (text.length <= MAX_LENGTH) text else text.take(MAX_LENGTH - 1) + "…"
}
