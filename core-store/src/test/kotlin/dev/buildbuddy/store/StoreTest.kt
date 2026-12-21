package dev.buildbuddy.store

import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.BuildOutcome
import dev.buildbuddy.model.HistorySummary
import dev.buildbuddy.model.LiveBuild
import dev.buildbuddy.model.PetHost
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetState
import dev.buildbuddy.model.ProjectStats
import dev.buildbuddy.model.TestRecords
import dev.buildbuddy.model.UiState
import dev.buildbuddy.model.UnlockedAchievement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class BuildLogStoreTest {

    @Test
    fun `a record survives a round trip`(@TempDir home: Path) {
        val store = BuildLogStore(BuddyPaths.at(home))
        val record = TestRecords.record()

        store.append(record)

        val read = store.readAll()
        assertEquals(1, read.size)
        assertEquals(record, read.single())
    }

    @Test
    fun `corrupt lines are skipped, not fatal`(@TempDir home: Path) {
        val paths = BuddyPaths.at(home)
        val store = BuildLogStore(paths)
        store.append(TestRecords.record(id = "good-1"))

        val log = paths.buildLogFor(TestRecords.at(2026, 4, 1), TestRecords.ZONE)
        AtomicFiles.appendLine(log, "{half written")
        AtomicFiles.appendLine(log, "")
        AtomicFiles.appendLine(log, """{"no":"id"}""")
        store.append(TestRecords.record(id = "good-2"))

        val read = store.readAll()
        assertEquals(listOf("good-1", "good-2"), read.map { it.id })
        assertEquals(2, store.corruptLineCount())
    }

    @Test
    fun `unknown fields are ignored so old plugins read new logs`(@TempDir home: Path) {
        val paths = BuddyPaths.at(home)
        val log = paths.buildLog(2026)
        AtomicFiles.appendLine(
            log,
            """{"v":99,"id":"future","startedAt":1,"finishedAt":2,"durationMs":1,"zone":"UTC",""" +
                """"outcome":"SUCCESS","projectKey":"k","projectName":"n","somethingNew":{"a":1}}""",
        )

        val read = BuildLogStore(paths).readAll()
        assertEquals("future", read.single().id)
        assertEquals(99, read.single().v)
    }

    @Test
    fun `a new file per year keeps logs small`(@TempDir home: Path) {
        val paths = BuddyPaths.at(home)
        val store = BuildLogStore(paths)
        store.append(TestRecords.record(id = "a", startedAt = TestRecords.at(2025, 6, 1)))
        store.append(TestRecords.record(id = "b", startedAt = TestRecords.at(2026, 6, 1)))

        assertTrue(Files.exists(paths.buildLog(2025)))
        assertTrue(Files.exists(paths.buildLog(2026)))
        assertEquals(listOf("a"), store.readYear(2025).map { it.id })
        assertEquals(listOf("b"), store.readYear(2026).map { it.id })
    }

    @Test
    fun `concurrent appends from two threads lose nothing`(@TempDir home: Path) {
        val store = BuildLogStore(BuddyPaths.at(home))
        val threads = 4
        val perThread = 25
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)

        repeat(threads) { thread ->
            pool.submit {
                start.await()
                repeat(perThread) { index ->
                    store.append(TestRecords.record(id = "t$thread-$index"))
                }
            }
        }
        start.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS), "appends did not finish")

        val read = store.readAll()
        assertEquals(threads * perThread, read.size)
        assertEquals(threads * perThread, read.map { it.id }.toSet().size)
        assertEquals(0, store.corruptLineCount())
    }
}

class StateStoreTest {

    @Test
    fun `state survives a round trip`(@TempDir home: Path) {
        val store = StateStore(BuddyPaths.at(home))
        val state = BuddyState(
            pet = PetState(
                species = PetSpecies.PANDA,
                name = "Bao",
                mood = 71,
                xp = 420,
                failStreak = 2,
                lastBuildAt = 1_700_000_000_000,
                lastStageIndex = 2,
            ),
            unlocked = listOf(UnlockedAchievement("phoenix", 123)),
            history = HistorySummary(
                totalBuilds = 9,
                totalFailures = 2,
                cleanTaskRuns = 3,
                weekendBuilds = 1,
                bestGreenStreak = 4,
                currentGreenStreak = 1,
                projectsByDay = mapOf(20_000L to setOf("a", "b")),
                projects = mapOf(
                    "a" to ProjectStats("a", "alpha", 5, 3, listOf(100, 200, 300)),
                ),
            ),
        )

        store.write(state)
        assertEquals(state, store.read())
    }

    @Test
    fun `a missing or corrupt file reads as defaults`(@TempDir home: Path) {
        val paths = BuddyPaths.at(home)
        val store = StateStore(paths)
        assertEquals(BuddyState(), store.read())

        Files.createDirectories(home)
        Files.write(paths.stateFile, "{ truncated".toByteArray())
        assertEquals(BuddyState(), store.read())
    }

    @Test
    fun `update is read-modify-write`(@TempDir home: Path) {
        val store = StateStore(BuddyPaths.at(home))
        store.write(BuddyState(pet = PetState(xp = 10)))

        val next = store.update { it.copy(pet = it.pet.copy(xp = it.pet.xp + 5)) }

        assertEquals(15, next.pet.xp)
        assertEquals(15, store.read().pet.xp)
    }

    @Test
    fun `concurrent updates do not lose increments`(@TempDir home: Path) {
        val store = StateStore(BuddyPaths.at(home))
        store.write(BuddyState())
        val pool = Executors.newFixedThreadPool(4)
        val start = CountDownLatch(1)

        repeat(4) {
            pool.submit {
                start.await()
                repeat(25) {
                    store.update { state -> state.copy(pet = state.pet.copy(xp = state.pet.xp + 1)) }
                }
            }
        }
        start.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS))

        assertEquals(100, store.read().pet.xp)
    }
}

class ConfigStoreTest {

    @Test
    fun `config survives a round trip`(@TempDir home: Path) {
        val store = ConfigStore(BuddyPaths.at(home))
        val config = BuddyConfig(
            enabled = false,
            species = PetSpecies.CAT,
            petName = "Mochi",
            napAfterSeconds = 45,
            napDuringSlowBuilds = false,
            petLives = PetHost.DESKTOP,
            reducedMotion = true,
            consoleOutput = false,
            achievements = false,
            wrappedNudge = false,
        )

        store.write(config)
        assertEquals(config, store.read())
    }

    @Test
    fun `the file shape matches the plan`(@TempDir home: Path) {
        val paths = BuddyPaths.at(home)
        ConfigStore(paths).write(BuddyConfig.DEFAULT)

        val json = JsonParser.parse(Files.readString(paths.configFile))
        assertEquals("dragon", json.obj("pet")?.str("type"))
        assertEquals("ide", json.str("petLives"))
        assertEquals(300, json.int("napAfterSeconds"))
        assertEquals(true, json.bool("napDuringSlowBuilds", false))
    }

    @Test
    fun `defaults are only written when nothing is there`(@TempDir home: Path) {
        val store = ConfigStore(BuddyPaths.at(home))
        store.write(BuddyConfig.DEFAULT.copy(petName = "Keep me"))

        assertEquals("Keep me", store.writeDefaultsIfMissing().petName)
    }

    @Test
    fun `a missing config reads as defaults`(@TempDir home: Path) {
        assertEquals(BuddyConfig.DEFAULT, ConfigStore(BuddyPaths.at(home)).read())
    }
}

class LiveStoreTest {

    private val now = 1_764_000_000_000L

    @Test
    fun `an entry is added and removed`(@TempDir home: Path) {
        val store = LiveStore(BuddyPaths.at(home))
        val build = LiveBuild("b1", "key", "demo", now, 60_000)

        store.add(build, now)
        assertEquals(listOf(build), store.read(now))

        store.remove("b1", now)
        assertTrue(store.read(now).isEmpty())
    }

    @Test
    fun `stale entries are dropped`(@TempDir home: Path) {
        val store = LiveStore(BuddyPaths.at(home))
        val old = LiveBuild("old", "key", "demo", now - 7 * 60 * 60 * 1000, 60_000)
        store.add(old, old.startedAt)

        assertTrue(store.read(now).isEmpty())
    }

    @Test
    fun `an overdue build is visible to the pet`() {
        val build = LiveBuild("b", "k", "demo", now - 90_000, 60_000)
        assertTrue(build.isOverdue(now))
        assertTrue(!build.isStale(now))
    }

    @Test
    fun `adding the same id twice replaces it`(@TempDir home: Path) {
        val store = LiveStore(BuddyPaths.at(home))
        store.add(LiveBuild("b", "k", "one", now, 1_000), now)
        store.add(LiveBuild("b", "k", "two", now, 2_000), now)

        assertEquals("two", store.read(now).single().projectName)
    }
}

class UiStateStoreTest {

    @Test
    fun `ui state survives a round trip`(@TempDir home: Path) {
        val store = UiStateStore(BuddyPaths.at(home))
        val state = UiState(
            petX = 12.5,
            petY = -3.25,
            atHome = true,
            unlocked = listOf(UnlockedAchievement("homebody", 99)),
        )

        store.write(state)
        assertEquals(state, store.read())
    }
}

class BuddyPathsTest {

    @Test
    fun `BUILDBUDDY_HOME wins over the user home`(@TempDir temp: Path) {
        val paths = BuddyPaths.detect(
            env = { if (it == BuddyPaths.ENV_HOME) temp.toString() else null },
            userHome = "/should/not/be/used",
        )
        assertEquals(temp.toAbsolutePath().normalize(), paths.home)
    }

    @Test
    fun `without the override it is a dot folder in the user home`() {
        val paths = BuddyPaths.detect(env = { null }, userHome = "/home/dev")
        assertTrue(paths.home.endsWith(".buildbuddy"))
    }

    @Test
    fun `the project key hides the path but stays stable`(@TempDir temp: Path) {
        val first = BuddyPaths.projectKey(temp)
        val second = BuddyPaths.projectKey(temp)
        assertEquals(first, second)
        assertEquals(16, first.length)
        assertTrue(!first.contains(temp.fileName.toString()))
    }

    @Test
    fun `different projects get different keys`(@TempDir temp: Path) {
        val a = BuddyPaths.projectKey(temp.resolve("alpha"))
        val b = BuddyPaths.projectKey(temp.resolve("beta"))
        assertTrue(a != b)
    }

    @Test
    fun `log files are discovered by name`(@TempDir home: Path) {
        val paths = BuddyPaths.at(home)
        Files.createDirectories(home)
        Files.write(paths.buildLog(2025), ByteArray(0))
        Files.write(paths.buildLog(2026), ByteArray(0))
        Files.write(home.resolve("notes.txt"), ByteArray(0))

        val logs = paths.allBuildLogs()
        assertEquals(2, logs.size)
        assertNotNull(logs.firstOrNull { it.fileName.toString() == "builds-2025.jsonl" })
    }
}

class AtomicFilesTest {

    @Test
    fun `a write never leaves a partial file behind`(@TempDir dir: Path) {
        val target = dir.resolve("state.json")
        AtomicFiles.write(target, "first")
        AtomicFiles.write(target, "second")

        assertEquals("second", Files.readString(target))
        val leftovers = Files.list(dir).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".tmp") }.count()
        }
        assertEquals(0, leftovers)
    }
}
