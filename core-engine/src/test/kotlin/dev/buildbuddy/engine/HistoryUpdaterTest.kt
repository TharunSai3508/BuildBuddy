package dev.buildbuddy.engine

import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.HistorySummary
import dev.buildbuddy.model.TestRecords
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HistoryUpdaterTest {

    private val zone = TestRecords.ZONE

    @Test
    fun `counts builds, failures and green streaks`() {
        var history = HistorySummary()
        history = HistoryUpdater.apply(history, TestRecords.record(id = "a"), zone)
        history = HistoryUpdater.apply(history, TestRecords.record(id = "b"), zone)
        history = HistoryUpdater.apply(history, TestRecords.failed(id = "c"), zone)
        history = HistoryUpdater.apply(history, TestRecords.record(id = "d"), zone)

        assertEquals(4, history.totalBuilds)
        assertEquals(1, history.totalFailures)
        assertEquals(2, history.bestGreenStreak)
        assertEquals(1, history.currentGreenStreak)
    }

    @Test
    fun `clean runs are counted whatever their project path`() {
        var history = HistorySummary()
        history = HistoryUpdater.apply(
            history,
            TestRecords.record(requestedTasks = listOf("clean", "build")),
            zone,
        )
        history = HistoryUpdater.apply(
            history,
            TestRecords.record(requestedTasks = listOf(":app:clean")),
            zone,
        )
        history = HistoryUpdater.apply(
            history,
            TestRecords.record(requestedTasks = listOf(":app:cleanTest")),
            zone,
        )

        assertEquals(2, history.cleanTaskRuns)
    }

    @Test
    fun `weekend builds are counted in the build's own zone`() {
        // 4 and 5 April 2026 are Saturday and Sunday.
        var history = HistorySummary()
        history = HistoryUpdater.apply(history, TestRecords.record(startedAt = TestRecords.at(2026, 4, 4)), zone)
        history = HistoryUpdater.apply(history, TestRecords.record(startedAt = TestRecords.at(2026, 4, 5)), zone)
        history = HistoryUpdater.apply(history, TestRecords.record(startedAt = TestRecords.at(2026, 4, 6)), zone)

        assertEquals(2, history.weekendBuilds)
    }

    @Test
    fun `per-project stats track the median`() {
        var history = HistorySummary()
        listOf(10_000L, 30_000L, 20_000L).forEachIndexed { index, duration ->
            history = HistoryUpdater.apply(
                history,
                TestRecords.record(id = "r$index", durationMs = duration),
                zone,
            )
        }

        val stats = history.statsFor("proj")
        assertEquals(3, stats?.buildCount)
        assertEquals(20_000L, stats?.medianDurationMs())
    }

    @Test
    fun `only a week of day buckets is kept`() {
        var history = HistorySummary()
        repeat(20) { index ->
            history = HistoryUpdater.apply(
                history,
                TestRecords.record(id = "r$index", startedAt = TestRecords.at(2026, 4, 1 + index)),
                zone,
            )
        }

        assertEquals(HistorySummary.DAYS_KEPT, history.projectsByDay.size)
    }

    @Test
    fun `the whole pipeline updates state, pet and badges together`() {
        val result = BuildProcessor.process(BuddyState(), TestRecords.record(), zone)

        assertEquals(1, result.state.history.totalBuilds)
        assertEquals(PetEngine.XP_SUCCESS, result.state.pet.xp)
        assertTrue(result.state.isUnlocked("hello-gradle"))
        assertTrue(result.unlocks.any { it.achievement.id == "hello-gradle" })
    }
}
