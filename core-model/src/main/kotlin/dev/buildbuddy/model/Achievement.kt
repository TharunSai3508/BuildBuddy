package dev.buildbuddy.model

/**
 * One badge. The rule itself lives in core-engine; this is the part that is stored and shown.
 */
data class Achievement(
    val id: String,
    val title: String,
    val description: String,
    /** A single emoji, so every host can show it without shipping image assets. */
    val icon: String,
    /** Hidden achievements show as "???" in the gallery until unlocked. */
    val hidden: Boolean = false,
)

/** An achievement that has been earned, with when it happened. */
data class UnlockedAchievement(val id: String, val unlockedAt: Long)
