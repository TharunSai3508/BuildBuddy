package dev.buildbuddy.engine

import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.model.HistorySummary
import dev.buildbuddy.model.PetState
import dev.buildbuddy.model.ProjectStats
import dev.buildbuddy.model.TestRecords
import dev.buildbuddy.model.UnlockedAchievement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Every achievement gets its unlock case and its not-unlock case. The catalogue is the feature,
 * so a rule that quietly stops firing has to break a test.
 */
class AchievementEngineTest {

    private val zone = TestRecords.ZONE

    private fun unlocks(
        record: BuildRecord,
        before: BuddyState = BuddyState(),
        history: HistorySummary = HistoryUpdater.apply(before.history, record, zone),
    ): Set<String> = AchievementEngine.evaluate(before, record, history, zone)
        .map { it.achievement.id }
        .toSet()

    @Test
    fun `hello gradle fires on the very first build and never again`() {
        assertTrue("hello-gradle" in unlocks(TestRecords.record()))

        val seasoned = BuddyState(history = HistorySummary(totalBuilds = 40))
        assertFalse("hello-gradle" in unlocks(TestRecords.record(), seasoned))
    }

    @Test
    fun `night owl wants the small hours`() {
        assertTrue("night-owl" in unlocks(TestRecords.record(startedAt = TestRecords.at(2026, 4, 1, 2))))
        assertFalse("night-owl" in unlocks(TestRecords.record(startedAt = TestRecords.at(2026, 4, 1, 9))))
        assertFalse("night-owl" in unlocks(TestRecords.record(startedAt = TestRecords.at(2026, 4, 1, 4))))
    }

    @Test
    fun `early bird wants five to seven`() {
        assertTrue("early-bird" in unlocks(TestRecords.record(startedAt = TestRecords.at(2026, 4, 1, 5))))
        assertTrue("early-bird" in unlocks(TestRecords.record(startedAt = TestRecords.at(2026, 4, 1, 6, 59))))
        assertFalse("early-bird" in unlocks(TestRecords.record(startedAt = TestRecords.at(2026, 4, 1, 7))))
        assertFalse("early-bird" in unlocks(TestRecords.record(startedAt = TestRecords.at(2026, 4, 1, 4))))
    }

    @Test
    fun `phoenix needs five reds then a green`() {
        val afterFive = BuddyState(pet = PetState(failStreak = 5))
        assertTrue("phoenix" in unlocks(TestRecords.record(), afterFive))

        val afterFour = BuddyState(pet = PetState(failStreak = 4))
        assertFalse("phoenix" in unlocks(TestRecords.record(), afterFour))
        assertFalse("phoenix" in unlocks(TestRecords.failed(), afterFive))
    }

    @Test
    fun `speed demon needs a fast build that actually did something`() {
        assertTrue("speed-demon" in unlocks(TestRecords.record(durationMs = 9_000)))
        assertFalse("speed-demon" in unlocks(TestRecords.record(durationMs = 11_000)))
        assertFalse(
            "speed-demon" in unlocks(TestRecords.record(durationMs = 900, tasksExecuted = 0))
        )
        assertFalse("speed-demon" in unlocks(TestRecords.failed(durationMs = 900)))
    }

    @Test
    fun `marathon needs more than ten minutes`() {
        assertTrue("marathon" in unlocks(TestRecords.record(durationMs = 11 * 60_000)))
        assertFalse("marathon" in unlocks(TestRecords.record(durationMs = 9 * 60_000)))
    }

    @Test
    fun `century and thousand count total builds`() {
        val at99 = BuddyState(history = HistorySummary(totalBuilds = 99))
        assertTrue("century" in unlocks(TestRecords.record(), at99))

        val at98 = BuddyState(history = HistorySummary(totalBuilds = 97))
        assertFalse("century" in unlocks(TestRecords.record(), at98))

        val at999 = BuddyState(history = HistorySummary(totalBuilds = 999))
        assertTrue("thousand-builds" in unlocks(TestRecords.record(), at999))
    }

    @Test
    fun `cache whisperer needs ninety percent of at least twenty tasks`() {
        val cached = TestRecords.record(tasksExecuted = 1, tasksUpToDate = 1, tasksFromCache = 38)
        assertTrue("cache-whisperer" in unlocks(cached))

        val tooFew = TestRecords.record(tasksExecuted = 0, tasksUpToDate = 0, tasksFromCache = 10)
        assertFalse("cache-whisperer" in unlocks(tooFew))

        val notEnoughCache = TestRecords.record(tasksExecuted = 10, tasksUpToDate = 0, tasksFromCache = 30)
        assertFalse("cache-whisperer" in unlocks(notEnoughCache))
    }

    @Test
    fun `weekend warrior counts ten weekend builds`() {
        val nine = BuddyState(history = HistorySummary(weekendBuilds = 9))
        // 4 April 2026 is a Saturday.
        val saturday = TestRecords.record(startedAt = TestRecords.at(2026, 4, 4))
        assertTrue("weekend-warrior" in unlocks(saturday, nine))

        val eight = BuddyState(history = HistorySummary(weekendBuilds = 7))
        assertFalse("weekend-warrior" in unlocks(saturday, eight))
    }

    @Test
    fun `clean freak counts clean runs`() {
        val at49 = BuddyState(history = HistorySummary(cleanTaskRuns = 49))
        val withClean = TestRecords.record(requestedTasks = listOf("clean", ":app:assembleDebug"))
        assertTrue("clean-freak" in unlocks(withClean, at49))

        assertFalse("clean-freak" in unlocks(TestRecords.record(), at49))
    }

    @Test
    fun `archaeologist needs a project untouched for a year`() {
        val longAgo = TestRecords.at(2025, 1, 1)
        val before = BuddyState(
            history = HistorySummary(
                projects = mapOf("proj" to ProjectStats("proj", "demo", longAgo, 5)),
            ),
        )
        val now = TestRecords.record(startedAt = TestRecords.at(2026, 6, 1))
        assertTrue("archaeologist" in unlocks(now, before))

        val recent = BuddyState(
            history = HistorySummary(
                projects = mapOf("proj" to ProjectStats("proj", "demo", TestRecords.at(2026, 5, 1), 5)),
            ),
        )
        assertFalse("archaeologist" in unlocks(now, recent))
    }

    @Test
    fun `archaeologist never fires on a brand new project`() {
        assertFalse("archaeologist" in unlocks(TestRecords.record()))
    }

    @Test
    fun `friday deployer wants a release build on a friday evening`() {
        // 3 April 2026 is a Friday.
        val friday = TestRecords.record(
            startedAt = TestRecords.at(2026, 4, 3, 18),
            requestedTasks = listOf(":app:bundleRelease"),
        )
        assertTrue("friday-deployer" in unlocks(friday))

        val fridayMorning = TestRecords.record(
            startedAt = TestRecords.at(2026, 4, 3, 9),
            requestedTasks = listOf(":app:assembleRelease"),
        )
        assertFalse("friday-deployer" in unlocks(fridayMorning))

        val fridayDebug = TestRecords.record(
            startedAt = TestRecords.at(2026, 4, 3, 18),
            requestedTasks = listOf(":app:assembleDebug"),
        )
        assertFalse("friday-deployer" in unlocks(fridayDebug))
    }

    @Test
    fun `polyglot day wants five projects in one day`() {
        val day = TestRecords.at(2026, 4, 2, 11)
        val epochDay = TestRecords.record(startedAt = day)
            .let { HistoryUpdater.localTime(it, zone).toLocalDate().toEpochDay() }
        val before = BuddyState(
            history = HistorySummary(
                projectsByDay = mapOf(epochDay to setOf("a", "b", "c", "d")),
            ),
        )
        val fifth = TestRecords.record(startedAt = day, projectKey = "e")
        assertTrue("polyglot-day" in unlocks(fifth, before))

        val fourth = TestRecords.record(startedAt = day, projectKey = "d")
        assertFalse("polyglot-day" in unlocks(fourth, before))
    }

    @Test
    fun `an achievement is never handed out twice`() {
        val before = BuddyState(unlocked = listOf(UnlockedAchievement("hello-gradle", 1)))
        assertFalse("hello-gradle" in unlocks(TestRecords.record(), before))
    }

    @Test
    fun `merge keeps the first unlock time`() {
        val existing = listOf(UnlockedAchievement("phoenix", 100))
        val merged = AchievementEngine.merge(
            existing,
            listOf(Unlock(AchievementCatalogue.byId("phoenix")!!, 500)),
        )
        assertEquals(1, merged.size)
        assertEquals(100, merged.single().unlockedAt)
    }

    @Test
    fun `the catalogue is complete and has unique ids`() {
        assertEquals(14, AchievementCatalogue.rules.size)
        assertEquals(15, AchievementCatalogue.all.size)
        assertEquals(
            AchievementCatalogue.all.size,
            AchievementCatalogue.all.map { it.id }.toSet().size,
        )
        assertTrue(AchievementCatalogue.all.all { it.icon.isNotBlank() })
        assertTrue(AchievementCatalogue.all.all { it.description.isNotBlank() })
    }

    @Test
    fun `homebody is in the catalogue but is never unlocked by a build`() {
        assertFalse(AchievementCatalogue.rules.any { it.id == AchievementCatalogue.HOMEBODY_ID })
        assertEquals(AchievementCatalogue.HOMEBODY, AchievementCatalogue.byId("homebody"))
    }

    @Test
    fun `four achievements are hidden until earned`() {
        assertEquals(4, AchievementCatalogue.all.count { it.hidden })
    }
}
