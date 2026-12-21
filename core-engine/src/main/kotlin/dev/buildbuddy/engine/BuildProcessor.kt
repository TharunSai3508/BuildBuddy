package dev.buildbuddy.engine

import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.BuildRecord
import java.time.ZoneId

/** Everything one finished build changes. */
data class BuildProcessResult(
    /** The state to persist. */
    val state: BuddyState,
    val pet: PetOutcome,
    val unlocks: List<Unlock>,
)

/**
 * The whole after-build pipeline in one pure call: fold the record into the history, run the
 * pet rules, evaluate the achievements, and hand back the state to save.
 *
 * Keeping this here rather than in the Gradle plugin is what lets the IDE replay the same
 * logic in tests and lets the plugin stay a thin adapter.
 */
object BuildProcessor {

    fun process(before: BuddyState, record: BuildRecord, zone: ZoneId): BuildProcessResult {
        val history = HistoryUpdater.apply(before.history, record, zone)
        val pet = PetEngine.onBuild(before.pet, record, before.history)
        val unlocks = AchievementEngine.evaluate(before, record, history, zone)

        return BuildProcessResult(
            state = before.copy(
                pet = pet.state,
                history = history,
                unlocked = AchievementEngine.merge(before.unlocked, unlocks),
            ),
            pet = pet,
            unlocks = unlocks,
        )
    }
}
