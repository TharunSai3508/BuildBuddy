package dev.buildbuddy.engine

import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.BuildEvent
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetStage
import kotlin.math.max

/**
 * Works out what happened between two `state.json`s, so a pet host can react to a build it
 * only saw as a file change.
 *
 * The build count is the signal, not `lastBuildAt`: it moves exactly once per recorded build, and
 * a state that goes backwards (deleted, reset) is not mistaken for a build.
 */
object BuildEvents {

    fun between(before: BuddyState, after: BuddyState): BuildEvent? {
        val builds = after.history.totalBuilds - before.history.totalBuilds
        if (builds <= 0) return null

        val failed = after.pet.failStreak > 0
        val xp = max(0, after.pet.xp - before.pet.xp)
        // Only a single build can be read back as "faster": two green builds give 20 or 25 xp,
        // and 25 could be either one of them.
        val faster = !failed && builds == 1 && xp == PetEngine.XP_SUCCESS + PetEngine.XP_FASTER
        val grew = after.pet.stage.takeIf { it.index > before.pet.stage.index }
        val hatched = grew != null &&
            before.pet.stage == PetStage.NEWBORN &&
            after.pet.species == PetSpecies.DRAGON

        val known = before.unlocked.mapTo(HashSet()) { it.id }
        val unlocked = after.unlocked
            .filter { it.id !in known }
            .sortedBy { it.unlockedAt }
            .mapNotNull { AchievementCatalogue.byId(it.id) }

        return BuildEvent(
            builds = builds,
            failed = failed,
            failStreak = after.pet.failStreak,
            previousFailStreak = before.pet.failStreak,
            xpGained = xp,
            fasterThanUsual = faster,
            grewTo = grew,
            hatched = hatched,
            unlocked = unlocked,
        )
    }
}
