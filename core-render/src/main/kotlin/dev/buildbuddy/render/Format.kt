package dev.buildbuddy.render

import kotlin.math.roundToLong

/** Shared number and duration wording, so the console and the card never disagree. */
object Format {

    /** `1h 24m`, `3m 12s`, `840ms`. */
    fun duration(ms: Long): String {
        if (ms < 1000) return "${ms}ms"
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m ${seconds}s"
            else -> "${seconds}s"
        }
    }

    /** `12.4 hours`, for the headline "time waited" number. */
    fun hours(ms: Long): String {
        val hours = ms / 3_600_000.0
        return when {
            hours >= 10 -> "${hours.roundToLong()} hours"
            hours >= 1 -> "%.1f hours".format(hours)
            else -> "${(ms / 60_000.0).roundToLong()} minutes"
        }
    }

    /**
     * The joke unit under the headline. Coffee at five minutes a cup is the plan's example;
     * the others keep it from going stale after the first read.
     */
    fun funUnit(ms: Long): String {
        val minutes = ms / 60_000.0
        return when {
            minutes >= 60 * 24 -> "= %.1f full days of your life".format(minutes / (60 * 24))
            minutes >= 600 -> "= ${(minutes / 95).roundToLong()} feature-length films"
            minutes >= 120 -> "= ${(minutes / 5).roundToLong()} cups of coffee at 5 min each"
            else -> "= ${(minutes / 3).roundToLong()} songs you could have listened to"
        }
    }

    /** `14:00` from an hour-of-day. */
    fun hourLabel(hour: Int): String = "%02d:00".format(hour)

    fun plural(count: Int, singular: String, plural: String = singular + "s"): String =
        if (count == 1) "$count $singular" else "$count $plural"

    /** Escapes text for HTML attribute and body contexts alike. */
    fun escapeHtml(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }
}
