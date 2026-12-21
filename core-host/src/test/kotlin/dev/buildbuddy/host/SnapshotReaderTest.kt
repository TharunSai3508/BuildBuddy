package dev.buildbuddy.host

import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.LiveBuild
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetState
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.ConfigStore
import dev.buildbuddy.store.LiveStore
import dev.buildbuddy.store.StateStore
import dev.buildbuddy.store.UiStateStore
import dev.buildbuddy.model.UiState
import dev.buildbuddy.model.UnlockedAchievement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** Runs against a temp BUILDBUDDY_HOME only; the real ~/.buildbuddy is never touched. */
class SnapshotReaderTest {

    @TempDir
    lateinit var home: Path

    private val now = 1_800_000_000_000L
    private fun paths() = BuddyPaths.at(home)
    private fun reader() = SnapshotReader(paths()) { now }

    @Test
    fun `an empty home reads as defaults`() {
        val snapshot = reader().readIfChanged()
        assertNotNull(snapshot)
        assertEquals(BuddyState(), snapshot!!.state)
        assertEquals(emptyList<LiveBuild>(), snapshot.live)
        assertEquals(BuddyConfig.DEFAULT, snapshot.config)
        assertEquals(now, snapshot.readAtMs)
    }

    @Test
    fun `nothing changed means nothing to publish`() {
        val reader = reader()
        StateStore(paths()).write(BuddyState(pet = PetState(xp = 20)))
        assertNotNull(reader.readIfChanged())
        assertNull(reader.readIfChanged())
    }

    @Test
    fun `a forced read always returns a snapshot`() {
        val reader = reader()
        assertNotNull(reader.readIfChanged())
        assertNotNull(reader.readIfChanged(force = true))
    }

    @Test
    fun `a new state file is picked up`() {
        val reader = reader()
        reader.readIfChanged()
        StateStore(paths()).write(BuddyState(pet = PetState(xp = 70)))
        val snapshot = reader.readIfChanged()
        assertEquals(70, snapshot!!.state.pet.xp)
    }

    @Test
    fun `a running build in live json is picked up and its removal too`() {
        val reader = reader()
        reader.readIfChanged()
        val live = LiveStore(paths())
        live.add(LiveBuild("b1", "k", "app", now - 1_000, 60_000), now)
        val running = reader.readIfChanged()
        assertTrue(running!!.hasRunningBuild(now))

        live.remove("b1", now)
        val done = reader.readIfChanged()
        assertEquals(emptyList<LiveBuild>(), done!!.live)
    }

    @Test
    fun `a config change is picked up`() {
        val reader = reader()
        reader.readIfChanged()
        ConfigStore(paths()).write(BuddyConfig(species = PetSpecies.CAT))
        assertEquals(PetSpecies.CAT, reader.readIfChanged()!!.config.species)
    }

    @Test
    fun `a rewrite with the same size and timestamp is still detected by content`() {
        val reader = reader()
        StateStore(paths()).write(BuddyState(pet = PetState(xp = 11)))
        val stamp = Files.getLastModifiedTime(paths().stateFile)
        reader.readIfChanged()

        StateStore(paths()).write(BuddyState(pet = PetState(xp = 12)))
        Files.setLastModifiedTime(paths().stateFile, stamp)
        assertEquals(12, reader.readIfChanged()!!.state.pet.xp)
    }

    @Test
    fun `a homebody unlock in ui-state is picked up`() {
        val reader = reader()
        reader.readIfChanged()
        UiStateStore(paths()).write(UiState(unlocked = listOf(UnlockedAchievement("homebody", 5))))
        assertTrue(reader.readIfChanged()!!.ui.isUnlocked("homebody"))
    }

    @Test
    fun `a corrupt state file reads as defaults instead of throwing`() {
        Files.createDirectories(home)
        Files.writeString(paths().stateFile, "{ not json")
        assertEquals(BuddyState(), reader().readIfChanged()!!.state)
    }
}
