package dev.buildbuddy.model

/** A month or a whole year. */
data class WrappedPeriod(val year: Int, val month: Int?) {
    val isYear: Boolean get() = month == null

    /** `2026-04` or `2026`; also the Wrapped HTML file name. */
    val key: String get() = if (month == null) "$year" else "%04d-%02d".format(year, month)

    val label: String get() = if (month == null) "$year" else "${MONTHS[month - 1]} $year"

    companion object {
        private val MONTHS = listOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December",
        )

        /** Parses `2026` or `2026-04`; returns null when the text is not a period. */
        fun parse(text: String): WrappedPeriod? {
            val trimmed = text.trim()
            Regex("^(\\d{4})$").find(trimmed)?.let {
                return WrappedPeriod(it.groupValues[1].toInt(), null)
            }
            Regex("^(\\d{4})-(\\d{1,2})$").find(trimmed)?.let {
                val month = it.groupValues[2].toInt()
                if (month !in 1..12) return null
                return WrappedPeriod(it.groupValues[1].toInt(), month)
            }
            return null
        }
    }
}

data class NamedCount(val name: String, val count: Int)
data class NamedDuration(val name: String, val durationMs: Long)

/** One notable build, used for "longest" and "fastest". */
data class BuildHighlight(
    val durationMs: Long,
    val at: Long,
    val weekday: String,
    val timeOfDay: String,
    val projectName: String,
    val tasks: String,
)

/** The title at the bottom of the card. */
data class BuildPersonality(val title: String, val blurb: String)

/**
 * The finished Wrapped story. Produced by a pure aggregator, rendered by core-render.
 * [enoughData] is false when there were too few builds to say anything interesting.
 */
data class WrappedReport(
    val period: WrappedPeriod,
    val zone: String,
    val totalBuilds: Int,
    val successes: Int,
    val failures: Int,
    val totalWaitMs: Long,
    val enoughData: Boolean,
    val longestBuild: BuildHighlight? = null,
    val fastestBuild: BuildHighlight? = null,
    val favouriteHour: Int? = null,
    val favouriteWeekday: String? = null,
    val mostFailedTask: NamedCount? = null,
    val bestGreenStreak: Int = 0,
    val tasksFromCache: Int = 0,
    val tasksTotal: Int = 0,
    val topProjects: List<NamedDuration> = emptyList(),
    val personality: BuildPersonality? = null,
) {
    val successRate: Int
        get() = if (totalBuilds == 0) 0 else Math.round(successes * 100.0 / totalBuilds).toInt()

    val cacheRate: Int
        get() = if (tasksTotal == 0) 0 else Math.round(tasksFromCache * 100.0 / tasksTotal).toInt()

    companion object {
        /** Below this many builds we show a friendly "not enough builds yet" card. */
        const val MIN_BUILDS = 10
    }
}
