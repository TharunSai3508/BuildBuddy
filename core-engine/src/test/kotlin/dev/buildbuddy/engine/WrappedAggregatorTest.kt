package dev.buildbuddy.engine

import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.model.TestRecords
import dev.buildbuddy.model.WrappedPeriod
import dev.buildbuddy.model.WrappedReport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WrappedAggregatorTest {

    private val zone = TestRecords.ZONE
    private val april = WrappedPeriod(2026, 4)

    /** A believable month: twelve builds, two of them red. */
    private fun month(): List<BuildRecord> = buildList {
        repeat(10) { index ->
            add(
                TestRecords.record(
                    id = "ok-$index",
                    startedAt = TestRecords.at(2026, 4, 1 + index, hour = 14),
                    durationMs = 30_000L + index * 1_000,
                )
            )
        }
        add(TestRecords.failed(id = "bad-1", startedAt = TestRecords.at(2026, 4, 12, hour = 14)))
        add(TestRecords.failed(id = "bad-2", startedAt = TestRecords.at(2026, 4, 13, hour = 14)))
    }

    @Test
    fun `too few builds gives the friendly card instead of thin stats`() {
        val report = WrappedAggregator.aggregate(
            listOf(TestRecords.record(), TestRecords.record(id = "b")),
            april,
            zone,
        )

        assertFalse(report.enoughData)
        assertEquals(2, report.totalBuilds)
        assertNull(report.longestBuild)
        assertNull(report.personality)
    }

    @Test
    fun `nine builds is still not enough, ten is`() {
        val nine = (1..9).map { TestRecords.record(id = "r$it") }
        assertFalse(WrappedAggregator.aggregate(nine, april, zone).enoughData)

        val ten = (1..WrappedReport.MIN_BUILDS).map { TestRecords.record(id = "r$it") }
        assertTrue(WrappedAggregator.aggregate(ten, april, zone).enoughData)
    }

    @Test
    fun `counts and total time`() {
        val report = WrappedAggregator.aggregate(month(), april, zone)

        assertEquals(12, report.totalBuilds)
        assertEquals(10, report.successes)
        assertEquals(2, report.failures)
        assertEquals(83, report.successRate)
        assertEquals(month().sumOf { it.durationMs }, report.totalWaitMs)
    }

    @Test
    fun `the longest build is reported with its weekday and time`() {
        val records = month() + TestRecords.record(
            id = "epic",
            startedAt = TestRecords.at(2026, 4, 20, hour = 23, minute = 30),
            durationMs = 20 * 60_000,
        )

        val longest = WrappedAggregator.aggregate(records, april, zone).longestBuild
        assertNotNull(longest)
        assertEquals(20 * 60_000L, longest!!.durationMs)
        assertEquals("Monday", longest.weekday)
        assertEquals("23:30", longest.timeOfDay)
    }

    @Test
    fun `the fastest build ignores no-op builds`() {
        val records = month() + TestRecords.record(
            id = "noop",
            startedAt = TestRecords.at(2026, 4, 21),
            durationMs = 400,
            tasksExecuted = 0,
        )

        val fastest = WrappedAggregator.aggregate(records, april, zone).fastestBuild
        assertEquals(30_000L, fastest?.durationMs)
    }

    @Test
    fun `favourite hour and weekday are the modes`() {
        val report = WrappedAggregator.aggregate(month(), april, zone)
        assertEquals(14, report.favouriteHour)
        assertNotNull(report.favouriteWeekday)
    }

    @Test
    fun `the most failed task is the mode of failures`() {
        val report = WrappedAggregator.aggregate(month(), april, zone)
        assertEquals(":app:compileDebugKotlin", report.mostFailedTask?.name)
        assertEquals(2, report.mostFailedTask?.count)
    }

    @Test
    fun `the best green streak is the longest unbroken run`() {
        val report = WrappedAggregator.aggregate(month(), april, zone)
        assertEquals(10, report.bestGreenStreak)
    }

    @Test
    fun `cache rate is tasks from cache over all tasks`() {
        val report = WrappedAggregator.aggregate(month(), april, zone)
        assertEquals(month().sumOf { it.tasksFromCache }, report.tasksFromCache)
        assertEquals(25, report.cacheRate)
    }

    @Test
    fun `top projects are ranked by time spent`() {
        val records = month() +
            TestRecords.record(
                id = "other",
                startedAt = TestRecords.at(2026, 4, 15),
                durationMs = 10 * 60_000,
                projectKey = "other",
                projectName = "the-big-one",
            )

        val top = WrappedAggregator.aggregate(records, april, zone).topProjects
        assertEquals("the-big-one", top.first().name)
        assertTrue(top.size <= 3)
    }

    @Test
    fun `builds outside the period are ignored`() {
        val records = month() + TestRecords.record(
            id = "march",
            startedAt = TestRecords.at(2026, 3, 31, hour = 23),
        )

        assertEquals(12, WrappedAggregator.aggregate(records, april, zone).totalBuilds)
        assertEquals(13, WrappedAggregator.aggregate(records, WrappedPeriod(2026, null), zone).totalBuilds)
    }

    @Test
    fun `the night owl personality needs a third of builds at night`() {
        val nightly = (1..12).map {
            TestRecords.record(id = "n$it", startedAt = TestRecords.at(2026, 4, it, hour = 23))
        }
        assertEquals("The Night Owl", WrappedAggregator.aggregate(nightly, april, zone).personality?.title)
    }

    @Test
    fun `the speedrunner personality needs a fast median`() {
        val quick = (1..12).map {
            TestRecords.record(id = "q$it", startedAt = TestRecords.at(2026, 4, it, hour = 14), durationMs = 8_000)
        }
        assertEquals("The Speedrunner", WrappedAggregator.aggregate(quick, april, zone).personality?.title)
    }

    @Test
    fun `the optimist retries straight after a failure`() {
        val records = buildList {
            repeat(6) { index ->
                val day = 1 + index
                add(TestRecords.failed(id = "f$index", startedAt = TestRecords.at(2026, 4, day, hour = 14)))
                add(
                    TestRecords.record(
                        id = "r$index",
                        // Within a minute of the failure finishing.
                        startedAt = TestRecords.at(2026, 4, day, hour = 14) + 15_000 + 30_000,
                        durationMs = 40_000,
                    )
                )
            }
        }
        assertEquals("The Optimist", WrappedAggregator.aggregate(records, april, zone).personality?.title)
    }

    @Test
    fun `a calm month gets the steady hand`() {
        val steady = (1..12).map {
            TestRecords.record(id = "s$it", startedAt = TestRecords.at(2026, 4, it, hour = 14), durationMs = 40_000)
        }
        assertEquals("The Steady Hand", WrappedAggregator.aggregate(steady, april, zone).personality?.title)
    }
}
