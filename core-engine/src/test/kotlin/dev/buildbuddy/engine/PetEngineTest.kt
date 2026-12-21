package dev.buildbuddy.engine

import dev.buildbuddy.model.HistorySummary
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetStage
import dev.buildbuddy.model.PetState
import dev.buildbuddy.model.ProjectStats
import dev.buildbuddy.model.TestRecords
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PetEngineTest {

    private val empty = HistorySummary()

    private fun historyWithMedian(medianMs: Long) = HistorySummary(
        projects = mapOf(
            "proj" to ProjectStats("proj", "demo", 0, 3, listOf(medianMs, medianMs, medianMs)),
        ),
    )

    @Test
    fun `a green build gives xp and mood`() {
        val outcome = PetEngine.onBuild(PetState(mood = 60), TestRecords.record(), empty)

        assertEquals(PetReaction.HOP, outcome.reaction)
        assertEquals(PetEngine.XP_SUCCESS, outcome.xpGained)
        assertEquals(10, outcome.state.xp)
        assertEquals(66, outcome.state.mood)
        assertEquals(0, outcome.state.failStreak)
    }

    @Test
    fun `beating your median for that project is worth extra xp`() {
        val record = TestRecords.record(durationMs = 20_000)
        val outcome = PetEngine.onBuild(PetState(), record, historyWithMedian(60_000))

        assertTrue(outcome.fasterThanUsual)
        assertEquals(PetEngine.XP_SUCCESS + PetEngine.XP_FASTER, outcome.xpGained)
        assertTrue(outcome.message.contains("faster than usual"))
    }

    @Test
    fun `a slower than usual build is just a normal success`() {
        val record = TestRecords.record(durationMs = 90_000)
        val outcome = PetEngine.onBuild(PetState(), record, historyWithMedian(60_000))

        assertFalse(outcome.fasterThanUsual)
        assertEquals(PetEngine.XP_SUCCESS, outcome.xpGained)
    }

    @Test
    fun `a no-op build cannot be faster than usual`() {
        val record = TestRecords.record(durationMs = 500, tasksExecuted = 0)
        val outcome = PetEngine.onBuild(PetState(), record, historyWithMedian(60_000))

        assertFalse(outcome.fasterThanUsual)
    }

    @Test
    fun `a red build costs mood and starts a streak`() {
        val outcome = PetEngine.onBuild(PetState(mood = 60), TestRecords.failed(), empty)

        assertEquals(PetReaction.TEARS, outcome.reaction)
        assertEquals(0, outcome.xpGained)
        assertEquals(51, outcome.state.mood)
        assertEquals(1, outcome.state.failStreak)
    }

    @Test
    fun `five reds in a row makes the pet sick`() {
        var state = PetState(mood = 80)
        repeat(5) { index ->
            state = PetEngine.onBuild(state, TestRecords.failed(id = "f$index"), empty).state
        }

        assertEquals(5, state.failStreak)
        val lastOutcome = PetEngine.onBuild(
            PetState(mood = 50, failStreak = 4),
            TestRecords.failed(),
            empty,
        )
        assertEquals(PetReaction.SICK, lastOutcome.reaction)
        assertTrue(lastOutcome.message.contains("don't feel so good"))
    }

    @Test
    fun `the first green build after a streak is a celebration`() {
        val outcome = PetEngine.onBuild(PetState(mood = 20, failStreak = 3), TestRecords.record(), empty)

        assertEquals(PetReaction.FIXED_IT, outcome.reaction)
        assertEquals(PetEngine.MOOD_SUCCESS + PetEngine.MOOD_FIXED_BONUS, outcome.moodDelta)
        assertEquals(0, outcome.state.failStreak)
        assertTrue(outcome.message.contains("fixed it"))
    }

    @Test
    fun `a fix after being sick says so`() {
        val outcome = PetEngine.onBuild(PetState(mood = 10, failStreak = 5), TestRecords.record(), empty)

        assertEquals(PetReaction.FIXED_IT, outcome.reaction)
        assertTrue(outcome.message.contains("feel better"))
    }

    @Test
    fun `the pet grows when it crosses a threshold`() {
        val outcome = PetEngine.onBuild(PetState(xp = 45), TestRecords.record(), empty)

        assertEquals(PetStage.BABY, outcome.grewTo)
        assertEquals(PetStage.BABY, outcome.state.stage)
        assertEquals(1, outcome.state.lastStageIndex)
    }

    @Test
    fun `growth is announced exactly once`() {
        val outcome = PetEngine.onBuild(PetState(xp = 60), TestRecords.record(), empty)
        assertNull(outcome.grewTo)
    }

    @Test
    fun `the dragon hatches on the build that leaves the egg stage`() {
        val outcome = PetEngine.onBuild(
            PetState(species = PetSpecies.DRAGON, xp = 45),
            TestRecords.record(),
            empty,
        )
        assertTrue(outcome.hatched)
    }

    @Test
    fun `a cat does not hatch`() {
        val outcome = PetEngine.onBuild(
            PetState(species = PetSpecies.CAT, xp = 45),
            TestRecords.record(),
            empty,
        )
        assertFalse(outcome.hatched)
    }

    @Test
    fun `the pet never loses a stage`() {
        val outcome = PetEngine.onBuild(PetState(xp = 5_000), TestRecords.failed(), empty)
        assertEquals(PetStage.LEGEND, outcome.state.stage)
    }

    @Test
    fun `mood never leaves the zero to hundred range`() {
        val floor = PetEngine.onBuild(PetState(mood = 2), TestRecords.failed(), empty)
        assertEquals(0, floor.state.mood)

        val ceiling = PetEngine.onBuild(PetState(mood = 99), TestRecords.record(), empty)
        assertEquals(100, ceiling.state.mood)
    }

    @Test
    fun `mood drifts back toward the baseline over days`() {
        val lastBuild = TestRecords.at(2026, 4, 1)
        val sad = PetState(mood = 20, lastBuildAt = lastBuild)
        val threeDaysLater = lastBuild + 3L * 24 * 60 * 60 * 1000

        val drifted = PetEngine.drift(sad, threeDaysLater)

        assertEquals(20 + 3 * PetEngine.MOOD_DRIFT_PER_DAY, drifted.mood)
    }

    @Test
    fun `drift never overshoots the baseline`() {
        val lastBuild = TestRecords.at(2026, 4, 1)
        val aMonthLater = lastBuild + 30L * 24 * 60 * 60 * 1000

        val sad = PetState(mood = 10, lastBuildAt = lastBuild)
        assertEquals(PetState.MOOD_BASELINE, PetEngine.drift(sad, aMonthLater).mood)

        val elated = PetState(mood = 100, lastBuildAt = lastBuild)
        assertEquals(PetState.MOOD_BASELINE, PetEngine.drift(elated, aMonthLater).mood)
    }

    @Test
    fun `drift does nothing without a previous build`() {
        val fresh = PetState(mood = 20)
        assertEquals(fresh, PetEngine.drift(fresh, 999_999))
    }
}
