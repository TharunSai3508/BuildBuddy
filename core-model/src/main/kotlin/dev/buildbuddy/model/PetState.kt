package dev.buildbuddy.model

/** The four pets. [id] is what `config.json` stores. */
enum class PetSpecies(val id: String, val defaultName: String) {
    CAT("cat", "Mochi"),
    DOG("dog", "Biscuit"),
    PANDA("panda", "Bao"),
    DRAGON("dragon", "Lei");

    companion object {
        fun fromId(id: String?): PetSpecies =
            values().firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DRAGON
    }
}

/**
 * Growth stages. The dragon names its stages differently (it starts as an egg), which is
 * why [displayName] takes a species.
 */
enum class PetStage(val index: Int, val minXp: Int) {
    NEWBORN(0, 0),
    BABY(1, 50),
    JUNIOR(2, 300),
    SENIOR(3, 1_500),
    LEGEND(4, 5_000);

    fun displayName(species: PetSpecies): String =
        if (species == PetSpecies.DRAGON) DRAGON_NAMES[index] else DEFAULT_NAMES[index]

    /** 0.0 at Newborn, 1.0 at Legend. Drives body scale and dragon length. */
    val growth: Double get() = index / 4.0

    companion object {
        private val DEFAULT_NAMES = listOf("Newborn", "Baby", "Junior", "Senior", "Legend")
        private val DRAGON_NAMES = listOf("Egg", "Hatchling", "Junior", "Senior", "Legend")

        /** Dragon spine length per stage, straight from the prototype. */
        val DRAGON_SEGMENTS = listOf(16, 16, 24, 32, 42)

        fun forXp(xp: Int): PetStage = values().last { xp >= it.minXp }

        fun fromIndex(index: Int): PetStage = values().getOrElse(index) { NEWBORN }
    }
}

/** Longer-lived conditions layered on top of mood. */
enum class PetCondition { NORMAL, SICK, LONELY }

/** Coarse mood buckets the renderer and console use. */
enum class PetMood { HAPPY, CONTENT, SAD, SICK, SLEEPY }

/**
 * The pet's persisted state. [mood] drifts back toward [MOOD_BASELINE] so a bad day is
 * forgotten; the pet never dies and never loses a stage.
 */
data class PetState(
    val species: PetSpecies = PetSpecies.DRAGON,
    val name: String? = null,
    val mood: Int = MOOD_BASELINE,
    val xp: Int = 0,
    val failStreak: Int = 0,
    val lastBuildAt: Long = 0L,
    /** The stage we last celebrated, so growth is announced exactly once. */
    val lastStageIndex: Int = 0,
) {
    val stage: PetStage get() = PetStage.forXp(xp)

    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: species.defaultName

    /** Loneliness is derived at read time rather than by a background job. */
    fun condition(now: Long): PetCondition = when {
        failStreak >= SICK_FAIL_STREAK -> PetCondition.SICK
        lastBuildAt > 0 && now - lastBuildAt >= LONELY_AFTER_MS -> PetCondition.LONELY
        else -> PetCondition.NORMAL
    }

    fun mood(now: Long): PetMood = when {
        condition(now) == PetCondition.SICK -> PetMood.SICK
        failStreak > 0 || mood < SAD_BELOW -> PetMood.SAD
        mood >= VERY_HAPPY_AT -> PetMood.HAPPY
        else -> PetMood.CONTENT
    }

    /** Fraction of the way to the next stage, 0..1. Full at Legend. */
    fun progressToNextStage(): Double {
        val next = PetStage.values().getOrNull(stage.index + 1) ?: return 1.0
        val span = (next.minXp - stage.minXp).toDouble()
        return ((xp - stage.minXp) / span).coerceIn(0.0, 1.0)
    }

    companion object {
        const val MOOD_BASELINE = 60
        const val VERY_HAPPY_AT = 75
        const val SAD_BELOW = 40
        const val SICK_FAIL_STREAK = 5
        const val LONELY_AFTER_MS = 7L * 24 * 60 * 60 * 1000
    }
}
