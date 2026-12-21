package dev.buildbuddy.engine

import dev.buildbuddy.model.Achievement
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.model.HistorySummary
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Everything a rule is allowed to look at.
 *
 * [history] already includes [record]; [before] is the state as it was when the build started,
 * which is how rules like Phoenix and Archaeologist see "what it was like before".
 */
data class AchievementContext(
    val record: BuildRecord,
    val before: BuddyState,
    val history: HistorySummary,
    val zone: ZoneId,
) {
    val local: ZonedDateTime by lazy { HistoryUpdater.localTime(record, zone) }
    val hour: Int get() = local.hour
    val dayOfWeek: DayOfWeek get() = local.dayOfWeek

    /** Task names without their project path, lowercased: `:app:assembleRelease` -> `assemblerelease`. */
    val requestedTaskNames: List<String> by lazy {
        record.requestedTasks.map { it.substringAfterLast(':').lowercase() }
    }
}

/** One badge plus the rule that unlocks it. */
class AchievementRule(
    val achievement: Achievement,
    private val test: (AchievementContext) -> Boolean,
) {
    val id: String get() = achievement.id
    fun isMet(context: AchievementContext): Boolean = test(context)
}

/**
 * The starter catalogue.
 *
 * The tone stays celebratory on purpose: there is no badge for failing a hundred times.
 * Adding one is a single entry here plus a unit test for the met and not-met case.
 */
object AchievementCatalogue {

    /** Unlocked by the host that draws the pet, not by a build. */
    const val HOMEBODY_ID = "homebody"

    val HOMEBODY = Achievement(
        id = HOMEBODY_ID,
        title = "Homebody",
        description = "Your pet went home for its first nap",
        icon = "🏠",
    )

    val rules: List<AchievementRule> = listOf(
        rule("hello-gradle", "Hello, Gradle", "Your first recorded build", "👋") {
            it.history.totalBuilds == 1
        },
        rule("night-owl", "Night Owl", "A build started between midnight and 4am", "🦉") {
            it.hour in 0..3
        },
        rule("early-bird", "Early Bird", "A build started between 5am and 7am", "🌅") {
            it.hour in 5..6
        },
        rule("phoenix", "Phoenix", "A green build after 5 failures in a row", "🔥") {
            it.record.succeeded && it.before.pet.failStreak >= 5
        },
        rule("speed-demon", "Speed Demon", "A green build in under 10 seconds", "⚡") {
            it.record.succeeded && it.record.didRealWork && it.record.durationMs < 10_000
        },
        rule("marathon", "Marathon", "A single build that ran over 10 minutes", "🏃") {
            it.record.durationMs > 10 * 60 * 1000
        },
        rule("century", "Century", "100 builds recorded", "💯") {
            it.history.totalBuilds >= 100
        },
        rule("thousand-builds", "Thousand Builds", "1,000 builds recorded", "🏆") {
            it.history.totalBuilds >= 1_000
        },
        rule("cache-whisperer", "Cache Whisperer", "90% of tasks came from the cache", "💾") {
            val total = it.record.totalTasks
            total >= 20 && it.record.tasksFromCache * 100 >= total * 90
        },
        rule("weekend-warrior", "Weekend Warrior", "10 builds on a Saturday or Sunday", "🏖️") {
            it.history.weekendBuilds >= 10
        },
        rule("clean-freak", "Clean Freak", "Ran clean 50 times", "🧼", hidden = true) {
            it.history.cleanTaskRuns >= 50
        },
        rule(
            "archaeologist", "Archaeologist",
            "Built a project that had not been built for a year", "🏺", hidden = true,
        ) {
            val last = it.before.history.statsFor(it.record.projectKey)?.lastBuiltAt ?: 0L
            last > 0 && it.record.startedAt - last >= 365L * 24 * 60 * 60 * 1000
        },
        rule(
            "friday-deployer", "Friday Deployer",
            "A release build on a Friday evening", "🚀", hidden = true,
        ) {
            it.dayOfWeek == DayOfWeek.FRIDAY && it.hour >= 17 &&
                it.requestedTaskNames.any { task ->
                    task == "assemblerelease" || task == "bundlerelease"
                }
        },
        rule("polyglot-day", "Polyglot Day", "5 different projects in one day", "🌍", hidden = true) {
            val day = it.local.toLocalDate().toEpochDay()
            (it.history.projectsByDay[day]?.size ?: 0) >= 5
        },
    )

    /** Every badge, including the one only the pet host can unlock. */
    val all: List<Achievement> = rules.map { it.achievement } + HOMEBODY

    fun byId(id: String): Achievement? = all.firstOrNull { it.id == id }

    private fun rule(
        id: String,
        title: String,
        description: String,
        icon: String,
        hidden: Boolean = false,
        test: (AchievementContext) -> Boolean,
    ) = AchievementRule(Achievement(id, title, description, icon, hidden), test)
}
