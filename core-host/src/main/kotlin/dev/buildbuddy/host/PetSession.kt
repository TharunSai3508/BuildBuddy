package dev.buildbuddy.host

import dev.buildbuddy.engine.AchievementCatalogue
import dev.buildbuddy.engine.BuildEvents
import dev.buildbuddy.engine.PetEngine
import dev.buildbuddy.model.PetHost
import dev.buildbuddy.pet.behaviour.PetDirector

/**
 * Hands each [BuddySnapshot] to a [PetDirector]: the settings, the pet's stats, and the build
 * that landed since the last one. The "what happened" and "how to react" are decided in the core
 * ([BuildEvents], [PetDirector]); this only connects them.
 *
 * Shared by every host that shows the pet (the IDE overlay, the desktop companion), so they
 * react identically. Not thread-safe: call it from the host's UI thread only.
 */
class PetSession(
    val director: PetDirector,
    /** Which host this is: the pet shows only in the one `petLives` names. */
    private val host: PetHost = PetHost.IDE,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var last: BuddySnapshot? = null

    /** False when BuildBuddy is off or the pet lives in the other host. */
    var visible: Boolean = true
        private set

    fun apply(snapshot: BuddySnapshot) {
        val config = snapshot.config
        visible = config.enabled && config.petLives == host

        val pet = PetEngine.drift(snapshot.state.pet, clock())
        director.napDuringSlowBuilds = config.napDuringSlowBuilds
        if (snapshot.ui.isUnlocked(AchievementCatalogue.HOMEBODY_ID)) director.homebodyUnlocked = true
        director.sync(
            species = config.species,
            name = config.petName,
            stageIndex = pet.stage.index,
            failStreak = pet.failStreak,
            mood = pet.mood,
            reduceMotion = config.reducedMotion,
            napAfterSeconds = config.napAfterSeconds.toDouble(),
        )

        val before = last
        last = snapshot
        if (before != null) {
            BuildEvents.between(before.state, snapshot.state)?.let(director::onBuild)
        }
    }

    /** Running and overdue builds are a matter of time, not of file changes, so check each tick. */
    fun tick() {
        val snapshot = last ?: return
        val now = clock()
        director.builds(snapshot.hasRunningBuild(now), snapshot.hasOverdueBuild(now))
    }
}
