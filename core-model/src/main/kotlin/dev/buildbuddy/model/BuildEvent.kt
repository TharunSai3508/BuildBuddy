package dev.buildbuddy.model

/**
 * What changed for the pet between two reads of `state.json`: the build (or builds) that landed
 * in between, as a UI host sees it.
 *
 * The Gradle plugin decides the outcome and saves only the resulting state, so a host that wants
 * to react works backwards from the difference. core-engine's `BuildEvents` does that; the pet
 * hosts only read this.
 */
data class BuildEvent(
    /** How many builds finished since the last read; usually one. */
    val builds: Int,
    /** The latest build failed. */
    val failed: Boolean,
    val failStreak: Int,
    val previousFailStreak: Int,
    val xpGained: Int,
    val fasterThanUsual: Boolean,
    /** Non-null when the pet reached a new stage. */
    val grewTo: PetStage? = null,
    /** The dragon's egg hatched. */
    val hatched: Boolean = false,
    /** Achievements unlocked by these builds, newest last. */
    val unlocked: List<Achievement> = emptyList(),
) {
    /** A green build after one or more red ones. */
    val fixed: Boolean get() = !failed && previousFailStreak > 0

    val sick: Boolean get() = failStreak >= PetState.SICK_FAIL_STREAK

    /** The prototype's `lastGain`: "+15 xp, faster than usual" or "+10 xp". */
    val gainText: String
        get() = "+$xpGained xp" + if (fasterThanUsual) ", faster than usual" else ""
}
