package dev.buildbuddy.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PetStageTest {

    @Test
    fun `stage thresholds match the plan`() {
        assertEquals(PetStage.NEWBORN, PetStage.forXp(0))
        assertEquals(PetStage.NEWBORN, PetStage.forXp(49))
        assertEquals(PetStage.BABY, PetStage.forXp(50))
        assertEquals(PetStage.JUNIOR, PetStage.forXp(300))
        assertEquals(PetStage.SENIOR, PetStage.forXp(1_500))
        assertEquals(PetStage.LEGEND, PetStage.forXp(5_000))
        assertEquals(PetStage.LEGEND, PetStage.forXp(50_000))
    }

    @Test
    fun `the dragon names its stages differently`() {
        assertEquals("Newborn", PetStage.NEWBORN.displayName(PetSpecies.CAT))
        assertEquals("Egg", PetStage.NEWBORN.displayName(PetSpecies.DRAGON))
        assertEquals("Hatchling", PetStage.BABY.displayName(PetSpecies.DRAGON))
        assertEquals("Legend", PetStage.LEGEND.displayName(PetSpecies.DRAGON))
    }

    @Test
    fun `growth runs from zero to one`() {
        assertEquals(0.0, PetStage.NEWBORN.growth)
        assertEquals(1.0, PetStage.LEGEND.growth)
    }

    @Test
    fun `dragon spine length grows with the stage`() {
        assertEquals(listOf(16, 16, 24, 32, 42), PetStage.DRAGON_SEGMENTS)
    }
}

class PetStateTest {

    private val now = 1_764_000_000_000L

    @Test
    fun `five failures in a row makes the pet sick`() {
        val state = PetState(failStreak = 5, lastBuildAt = now)
        assertEquals(PetCondition.SICK, state.condition(now))
        assertEquals(PetMood.SICK, state.mood(now))
    }

    @Test
    fun `a week without builds makes the pet lonely`() {
        val state = PetState(lastBuildAt = now - 8 * 24 * 60 * 60 * 1000)
        assertEquals(PetCondition.LONELY, state.condition(now))
    }

    @Test
    fun `a fresh pet is never lonely`() {
        assertEquals(PetCondition.NORMAL, PetState().condition(now))
    }

    @Test
    fun `mood buckets follow the thresholds`() {
        assertEquals(PetMood.HAPPY, PetState(mood = 80, lastBuildAt = now).mood(now))
        assertEquals(PetMood.CONTENT, PetState(mood = 60, lastBuildAt = now).mood(now))
        assertEquals(PetMood.SAD, PetState(mood = 30, lastBuildAt = now).mood(now))
        assertEquals(PetMood.SAD, PetState(mood = 90, failStreak = 1, lastBuildAt = now).mood(now))
    }

    @Test
    fun `the default name comes from the species`() {
        assertEquals("Mochi", PetState(species = PetSpecies.CAT).displayName)
        assertEquals("Fluff", PetState(species = PetSpecies.CAT, name = "Fluff").displayName)
    }

    @Test
    fun `progress to the next stage is a fraction`() {
        assertEquals(0.0, PetState(xp = 0).progressToNextStage())
        assertEquals(0.5, PetState(xp = 25).progressToNextStage())
        assertEquals(1.0, PetState(xp = 9_000).progressToNextStage())
    }
}

class ProjectStatsTest {

    @Test
    fun `median of an odd and an even sample`() {
        val odd = ProjectStats("k", "p", 0, 3, listOf(10, 50, 30))
        assertEquals(30L, odd.medianDurationMs())

        val even = ProjectStats("k", "p", 0, 4, listOf(10, 50, 30, 20))
        assertEquals(25L, even.medianDurationMs())
    }

    @Test
    fun `no history means no median`() {
        assertNull(ProjectStats("k", "p", 0, 0).medianDurationMs())
    }

    @Test
    fun `only the most recent durations are kept`() {
        var stats = ProjectStats("k", "p", 0, 0)
        repeat(ProjectStats.DURATION_SAMPLE + 20) { index ->
            stats = stats.withBuild(record(durationMs = index.toLong()))
        }
        assertEquals(ProjectStats.DURATION_SAMPLE, stats.recentDurationsMs.size)
        assertEquals(
            (ProjectStats.DURATION_SAMPLE + 19).toLong(),
            stats.recentDurationsMs.last(),
        )
    }

    private fun record(durationMs: Long) = BuildRecord(
        id = "x",
        startedAt = 0,
        finishedAt = durationMs,
        durationMs = durationMs,
        zone = "UTC",
        outcome = BuildOutcome.SUCCESS,
        projectKey = "k",
        projectName = "p",
    )
}

class WrappedPeriodTest {

    @Test
    fun `parses years and months`() {
        assertEquals(WrappedPeriod(2026, null), WrappedPeriod.parse("2026"))
        assertEquals(WrappedPeriod(2026, 4), WrappedPeriod.parse("2026-04"))
        assertEquals(WrappedPeriod(2026, 4), WrappedPeriod.parse(" 2026-4 "))
    }

    @Test
    fun `rejects nonsense`() {
        assertNull(WrappedPeriod.parse("last month"))
        assertNull(WrappedPeriod.parse("2026-13"))
        assertNull(WrappedPeriod.parse("2026-00"))
        assertNull(WrappedPeriod.parse(""))
    }

    @Test
    fun `keys and labels`() {
        assertEquals("2026", WrappedPeriod(2026, null).key)
        assertEquals("2026-04", WrappedPeriod(2026, 4).key)
        assertEquals("April 2026", WrappedPeriod(2026, 4).label)
        assertTrue(WrappedPeriod(2026, null).isYear)
        assertFalse(WrappedPeriod(2026, 4).isYear)
    }
}
