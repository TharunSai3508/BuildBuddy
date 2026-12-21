package dev.buildbuddy.engine

import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.model.HistorySummary
import dev.buildbuddy.model.PetStage
import dev.buildbuddy.model.PetState
import kotlin.math.max
import kotlin.math.min

/** What the pet does when a build lands. Hosts animate these; the console prints them. */
enum class PetReaction {
    /** Normal green build: a hop and hearts. */
    HOP,

    /** First green build after a fail streak: bigger hop, fireworks. */
    FIXED_IT,

    /** Red build: tears and a rest pose. */
    TEARS,

    /** Five reds in a row: green tint and a slow walk. */
    SICK,
}

/**
 * The result of one build, as far as the pet is concerned. Pure data, so the console renderer
 * and both UI hosts can show the same thing without re-deriving anything.
 */
data class PetOutcome(
    val state: PetState,
    val reaction: PetReaction,
    val xpGained: Int,
    val moodDelta: Int,
    val fasterThanUsual: Boolean,
    /** Non-null exactly on the build that pushed the pet into a new stage. */
    val grewTo: PetStage? = null,
    /** Non-null when the dragon's egg hatched on this build. */
    val hatched: Boolean = false,
    /** What the speech bubble says. */
    val message: String,
)

/**
 * The pet's rules. A pure function of (state, record, history): no clock, no I/O, no randomness,
 * so every rule in the plan has a one-line test.
 *
 * The pet never dies and never loses a stage; mood drifts back toward the baseline over time so
 * a bad afternoon does not follow you into next week.
 */
object PetEngine {

    const val XP_SUCCESS = 10
    const val XP_FASTER = 5
    const val MOOD_SUCCESS = 6
    const val MOOD_FAILURE = -9
    const val MOOD_FIXED_BONUS = 14

    /** Mood points drifted back toward the baseline per day since the last build. */
    const val MOOD_DRIFT_PER_DAY = 8

    private const val MS_PER_DAY = 24.0 * 60 * 60 * 1000

    fun onBuild(state: PetState, record: BuildRecord, history: HistorySummary): PetOutcome {
        val drifted = drift(state, record.finishedAt)
        val previousStage = state.stage

        val median = history.statsFor(record.projectKey)?.medianDurationMs()
        val faster = record.succeeded &&
            record.didRealWork &&
            median != null &&
            median > 0 &&
            record.durationMs < median

        return if (record.succeeded) {
            val fixing = state.failStreak > 0
            val xp = XP_SUCCESS + if (faster) XP_FASTER else 0
            val mood = MOOD_SUCCESS + if (fixing) MOOD_FIXED_BONUS else 0
            val next = drifted.copy(
                xp = drifted.xp + xp,
                mood = clampMood(drifted.mood + mood),
                failStreak = 0,
                lastBuildAt = record.finishedAt,
            )
            val grew = growthFrom(previousStage, next)
            val hatched = previousStage == PetStage.NEWBORN &&
                grew != null &&
                next.species == dev.buildbuddy.model.PetSpecies.DRAGON
            PetOutcome(
                state = next.copy(lastStageIndex = next.stage.index),
                reaction = if (fixing) PetReaction.FIXED_IT else PetReaction.HOP,
                xpGained = xp,
                moodDelta = mood,
                fasterThanUsual = faster,
                grewTo = grew,
                hatched = hatched,
                message = successMessage(next, fixing, faster, state.failStreak),
            )
        } else {
            val streak = state.failStreak + 1
            val next = drifted.copy(
                mood = clampMood(drifted.mood + MOOD_FAILURE),
                failStreak = streak,
                lastBuildAt = record.finishedAt,
            )
            PetOutcome(
                state = next,
                reaction = if (streak >= PetState.SICK_FAIL_STREAK) PetReaction.SICK else PetReaction.TEARS,
                xpGained = 0,
                moodDelta = MOOD_FAILURE,
                fasterThanUsual = false,
                message = failureMessage(next, streak),
            )
        }
    }

    /**
     * Pulls mood back toward the baseline for the time that has passed. Called as part of
     * [onBuild], and separately by hosts that want to show a current mood between builds.
     */
    fun drift(state: PetState, now: Long): PetState {
        if (state.lastBuildAt <= 0 || now <= state.lastBuildAt) return state
        val days = (now - state.lastBuildAt) / MS_PER_DAY
        val pull = (days * MOOD_DRIFT_PER_DAY).toInt()
        if (pull <= 0) return state
        val mood = when {
            state.mood < PetState.MOOD_BASELINE -> min(PetState.MOOD_BASELINE, state.mood + pull)
            state.mood > PetState.MOOD_BASELINE -> max(PetState.MOOD_BASELINE, state.mood - pull)
            else -> state.mood
        }
        return state.copy(mood = mood)
    }

    /** The stage the pet just reached, or null when it did not grow on this build. */
    private fun growthFrom(previous: PetStage, next: PetState): PetStage? =
        next.stage.takeIf { it.index > previous.index }

    private fun clampMood(value: Int) = value.coerceIn(0, 100)

    private fun successMessage(
        state: PetState,
        fixing: Boolean,
        faster: Boolean,
        previousStreak: Int,
    ): String = when {
        fixing && previousStreak >= PetState.SICK_FAIL_STREAK -> "You fixed it! I feel better already."
        fixing -> "You fixed it!"
        faster -> "+${XP_SUCCESS + XP_FASTER} xp, faster than usual!"
        else -> "+$XP_SUCCESS xp"
    }

    private fun failureMessage(state: PetState, streak: Int): String = when {
        streak >= PetState.SICK_FAIL_STREAK -> "I don't feel so good..."
        streak > 1 -> "Oh no, again... ($streak in a row)"
        else -> "That one didn't work."
    }
}
